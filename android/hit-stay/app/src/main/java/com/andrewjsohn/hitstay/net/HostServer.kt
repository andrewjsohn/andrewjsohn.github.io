package com.andrewjsohn.hitstay.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.BindException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs the table on the host phone: accepts players over TCP, applies their moves to the
 * [HostController] one at a time, and pushes each device its own redacted [Snapshot] after every
 * change. The host's own screen reads [hostView].
 */
class HostServer(
    private val controller: HostController,
    port: Int = DEFAULT_PORT,
    bindAddress: String? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val server: ServerSocket = bind(port, bindAddress)
    private val connections = ConcurrentHashMap.newKeySet<Connection>()

    /** Connections that haven't introduced themselves yet, oldest first. */
    private val unseated = ConcurrentLinkedQueue<Connection>()

    /** The live connection for each seat (a reconnect replaces the old one). */
    private val bySeat = ConcurrentHashMap<Int, Connection>()

    private val _hostView = MutableStateFlow(controller.snapshotFor(HOST_SEAT))
    val hostView: StateFlow<Snapshot> = _hostView.asStateFlow()

    val port: Int get() = server.localPort

    @Volatile
    private var closed = false

    @Volatile
    private var goodbye = ServerMsg.Closed("The host closed the table.").encode()

    fun start() {
        scope.launch {
            while (isActive && !closed) {
                val socket = try {
                    server.accept()
                } catch (e: IOException) {
                    break
                }
                // Each connection holds a thread while it waits. Too many strangers at once: drop the
                // oldest, so a phone that's joining or coming back can always get in.
                while (unseated.size >= MAX_UNSEATED) unseated.poll()?.close() ?: break
                serve(socket)
            }
        }
    }

    /** Runs [block] on the controller (serialised) and broadcasts if it reports a change. */
    suspend fun <T> mutate(block: HostController.() -> T): T = mutex.withLock {
        val result = controller.block()
        broadcastLocked()
        result
    }

    fun close(reason: String = "The host closed the table.") {
        if (closed) return
        goodbye = ServerMsg.Closed(reason).encode()
        closed = true
        runCatching { server.close() }
        // Queue the goodbye without blocking on a slow or vanished phone, then give it a moment to go out.
        val msg = goodbye
        connections.forEach { it.closeAfter(msg) }
        scope.launch {
            delay(CLOSE_GRACE_MS)
            connections.forEach { it.close() }
            scope.cancel()
        }
    }

    private fun broadcastLocked() {
        _hostView.value = controller.snapshotFor(HOST_SEAT)
        for ((seat, conn) in bySeat) {
            conn.send(ServerMsg.State(controller.snapshotFor(seat)).encode())
        }
    }

    private fun serve(socket: Socket) {
        val conn = Connection(socket)
        connections += conn
        unseated += conn
        val seatedYet = AtomicBoolean(false)
        conn.writer = scope.launch { conn.writeLoop() }
        // A device must introduce itself promptly (a deadline, not just an idle timeout).
        scope.launch {
            delay(HELLO_TIMEOUT_MS.toLong())
            if (!seatedYet.get()) conn.close()
        }
        scope.launch {
            var seat: Int? = null
            try {
                socket.soTimeout = HELLO_TIMEOUT_MS
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                while (!closed) {
                    val line = reader.readLineBounded(MAX_LINE) ?: break
                    when (val msg = decodeClient(line)) {
                        is ClientMsg.Hello -> {
                            if (seat != null) continue
                            if (msg.protocol != PROTOCOL_VERSION) {
                                conn.sendNow(ServerMsg.Rejected("This table runs a different version of Hit, Stay. Update both phones.").encode())
                                break
                            }
                            // Seating and taking over the seat's connection happen together, so a stale
                            // connection's disconnect can never undo a newer join.
                            val r = mutex.withLock {
                                controller.join(msg.clientId, msg.name).also { r ->
                                    if (r is JoinResult.Seated) {
                                        seat = r.seatId
                                        seatedYet.set(true)
                                        unseated -= conn
                                        bySeat.put(r.seatId, conn)?.takeIf { it !== conn }
                                            ?.closeAfter(ServerMsg.Closed("This seat was joined from another phone.", title = "Joined elsewhere").encode())
                                        broadcastLocked()
                                    }
                                }
                            }
                            if (r is JoinResult.Refused) {
                                conn.sendNow(ServerMsg.Rejected(r.reason).encode())
                                break
                            }
                            socket.soTimeout = READ_TIMEOUT_MS
                        }
                        is ClientMsg.Act -> seat?.let { s -> mutate { act(s, msg.action, msg.round, msg.seq) } }
                        ClientMsg.Ping -> if (seat != null) conn.send(ServerMsg.Pong.encode())
                        ClientMsg.Bye -> break
                        null -> Unit // ignore malformed lines
                    }
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
            } catch (_: kotlinx.serialization.SerializationException) {
            } finally {
                // When the table is closing, let the goodbye go out before the socket closes.
                if (closed) conn.closeAfter(goodbye) else conn.close()
                connections -= conn
                unseated -= conn
                val s = seat
                // Only a seat's current connection may mark it gone (a reconnect may have replaced it).
                if (s != null && !closed) {
                    try {
                        mutex.withLock {
                            if (bySeat.remove(s, conn)) {
                                controller.disconnected(s)
                                broadcastLocked()
                            }
                        }
                    } catch (_: kotlinx.coroutines.CancellationException) {
                        // The table closed meanwhile.
                    }
                }
            }
        }
    }

    private inner class Connection(val socket: Socket) {
        private val outbox = Channel<String>(capacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        private val out = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
        var writer: Job? = null

        fun send(line: String) {
            outbox.trySend(line)
        }

        /** Sends [line] after anything already queued, then closes (or closes anyway after a grace period). */
        fun closeAfter(line: String) {
            outbox.trySend(line)
            outbox.close()
            scope.launch {
                delay(CLOSE_GRACE_MS)
                runCatching { socket.close() }
            }
        }

        /** Writes immediately (used just before closing). */
        fun sendNow(line: String) {
            runCatching {
                synchronized(out) {
                    out.write(line)
                    out.write("\n")
                    out.flush()
                }
            }
        }

        suspend fun writeLoop() {
            try {
                for (line in outbox) {
                    synchronized(out) {
                        out.write(line)
                        out.write("\n")
                        out.flush()
                    }
                }
            } catch (_: IOException) {
            } finally {
                // The outbox is closed once the connection is done: everything queued has gone out.
                runCatching { socket.close() }
            }
        }

        fun close() {
            outbox.close()
            runCatching { socket.close() }
        }
    }

    companion object {
        const val READ_TIMEOUT_MS = 20_000
        const val HELLO_TIMEOUT_MS = 5_000
        private const val CLOSE_GRACE_MS = 1_500L
        private const val MAX_LINE = 4 * 1024
        private const val MAX_UNSEATED = 8

        private fun bind(port: Int, address: String?): ServerSocket {
            fun open(p: Int): ServerSocket {
                val s = ServerSocket()
                try {
                    s.reuseAddress = true
                    s.bind(if (address != null) InetSocketAddress(address, p) else InetSocketAddress(p))
                } catch (e: IOException) {
                    s.close()
                    throw e
                }
                return s
            }
            return try {
                open(port)
            } catch (e: BindException) {
                open(0) // the usual port is busy: take any free one (it shows in the join code)
            }
        }
    }
}

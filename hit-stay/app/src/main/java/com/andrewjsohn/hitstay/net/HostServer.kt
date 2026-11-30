package com.andrewjsohn.hitstay.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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

    /** The live connection for each seat (a reconnect replaces the old one). */
    private val bySeat = ConcurrentHashMap<Int, Connection>()

    private val _hostView = MutableStateFlow(controller.snapshotFor(HOST_SEAT))
    val hostView: StateFlow<Snapshot> = _hostView.asStateFlow()

    val port: Int get() = server.localPort

    @Volatile
    private var closed = false

    fun start() {
        scope.launch {
            while (isActive && !closed) {
                val socket = try {
                    server.accept()
                } catch (e: IOException) {
                    break
                }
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
        closed = true
        val msg = ServerMsg.Closed(reason).encode()
        connections.forEach { it.sendNow(msg) }
        connections.forEach { it.close() }
        runCatching { server.close() }
        scope.cancel()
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
        conn.writer = scope.launch { conn.writeLoop() }
        scope.launch {
            var seat: Int? = null
            try {
                socket.soTimeout = READ_TIMEOUT_MS
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                while (!closed) {
                    val line = reader.readLine() ?: break
                    if (line.length > MAX_LINE) break
                    when (val msg = decodeClient(line)) {
                        is ClientMsg.Hello -> {
                            if (seat != null) continue
                            if (msg.protocol != PROTOCOL_VERSION) {
                                conn.sendNow(ServerMsg.Rejected("This table runs a different version of Hit, Stay. Update both phones.").encode())
                                break
                            }
                            when (val r = mutex.withLock { controller.join(msg.clientId, msg.name) }) {
                                is JoinResult.Refused -> {
                                    conn.sendNow(ServerMsg.Rejected(r.reason).encode())
                                    break
                                }
                                is JoinResult.Seated -> {
                                    seat = r.seatId
                                    bySeat.put(r.seatId, conn)?.takeIf { it !== conn }?.close()
                                    mutex.withLock { broadcastLocked() }
                                }
                            }
                        }
                        is ClientMsg.Act -> seat?.let { s -> mutate { act(s, msg.action, msg.round, msg.seq) } }
                        ClientMsg.Ping -> conn.send(ServerMsg.Pong.encode())
                        ClientMsg.Bye -> break
                        null -> Unit // ignore malformed lines
                    }
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
            } finally {
                conn.close()
                connections -= conn
                val s = seat
                // Only a seat's current connection may mark it gone (a reconnect may have replaced it).
                if (s != null && bySeat.remove(s, conn) && !closed) {
                    mutate { disconnected(s) }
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
                close()
            }
        }

        fun close() {
            outbox.close()
            runCatching { socket.close() }
        }
    }

    companion object {
        const val READ_TIMEOUT_MS = 20_000
        private const val MAX_LINE = 256 * 1024

        private fun bind(port: Int, address: String?): ServerSocket {
            fun open(p: Int) = ServerSocket().apply {
                reuseAddress = true
                bind(if (address != null) InetSocketAddress(address, p) else InetSocketAddress(p))
            }
            return try {
                open(port)
            } catch (e: BindException) {
                open(0) // the usual port is busy: take any free one (it shows in the join code)
            }
        }
    }
}

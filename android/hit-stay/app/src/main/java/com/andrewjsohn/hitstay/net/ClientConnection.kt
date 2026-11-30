package com.andrewjsohn.hitstay.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

sealed interface LinkState {
    /** First connection attempt. */
    data object Connecting : LinkState

    /** Connected and seated. */
    data object Online : LinkState

    /** Lost the connection mid-game; retrying with the same identity. */
    data class Reconnecting(val attempt: Int) : LinkState

    /** The host refused us (full table, game started, version mismatch). */
    data class Refused(val reason: String) : LinkState

    /** Could not reach the host, lost it for good, or the host closed the table. */
    data class Ended(val title: String, val reason: String) : LinkState
}

/**
 * A player's connection to a host. Keeps the same [clientId] across reconnects so a dropped phone
 * gets its seat back, and exposes the latest [snapshot] from the host.
 */
class ClientConnection(
    private val host: String,
    private val port: Int,
    private val clientId: String,
    private val name: String,
    /** Makes each attempt's socket; on a phone it binds to the network the host is on. */
    private val socketFactory: () -> Socket = { Socket() },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _link = MutableStateFlow<LinkState>(LinkState.Connecting)
    val link: StateFlow<LinkState> = _link.asStateFlow()

    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    @Volatile private var socket: Socket? = null
    @Volatile private var out: BufferedWriter? = null
    @Volatile private var stopped = false

    fun start() {
        scope.launch {
            var everConnected = false
            var attempt = 0
            while (isActive && !stopped) {
                try {
                    val s = socketFactory()
                    s.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                    s.soTimeout = HostServer.READ_TIMEOUT_MS
                    s.tcpNoDelay = true
                    socket = s
                    val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    out = w
                    write(ClientMsg.Hello(clientId, name))
                    val pinger = launch {
                        while (isActive) {
                            delay(PING_EVERY_MS)
                            write(ClientMsg.Ping)
                        }
                    }
                    try {
                        val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                        while (!stopped) {
                            val line = reader.readLineBounded(MAX_LINE) ?: break
                            when (val msg = decodeServer(line)) {
                                is ServerMsg.State -> {
                                    everConnected = true
                                    attempt = 0
                                    _snapshot.value = msg.snapshot
                                    _link.value = LinkState.Online
                                }
                                is ServerMsg.Rejected -> {
                                    _link.value = LinkState.Refused(msg.reason)
                                    stopped = true
                                }
                                is ServerMsg.Closed -> {
                                    _link.value = LinkState.Ended(msg.title, msg.reason)
                                    stopped = true
                                }
                                ServerMsg.Pong, null -> Unit
                            }
                        }
                    } finally {
                        pinger.cancel()
                        runCatching { s.close() }
                    }
                } catch (_: IOException) {
                }
                if (stopped) break
                attempt++
                if (!everConnected && attempt >= FIRST_CONNECT_ATTEMPTS) {
                    _link.value = LinkState.Ended("Couldn't connect", "Couldn't reach the table. Check that both phones are on the same Wi-Fi and the code is right.")
                    break
                }
                if (everConnected) {
                    _link.value = LinkState.Reconnecting(attempt)
                    if (attempt > MAX_RECONNECT_ATTEMPTS) {
                        _link.value = LinkState.Ended("Connection lost", "Lost the connection to the table. If it's still running, you can join again.")
                        break
                    }
                }
                delay(minOf(500L * attempt, 3000L))
            }
        }
    }

    /** Outgoing moves, written in order by a single sender. */
    private val outbox = Channel<ClientMsg>(capacity = Channel.UNLIMITED)

    init {
        scope.launch { for (msg in outbox) write(msg) }
    }

    /** Sends a move stamped with the round and the host's move count that the screen showed. */
    fun act(action: NetAction, round: Int, seq: Int) {
        outbox.trySend(ClientMsg.Act(action, round, seq))
    }

    fun leave() {
        stopped = true
        scope.launch {
            write(ClientMsg.Bye)
            runCatching { socket?.close() }
            scope.cancel()
        }
    }

    private fun write(msg: ClientMsg) {
        val w = out ?: return
        try {
            synchronized(w) {
                w.write(msg.encode())
                w.write("\n")
                w.flush()
            }
        } catch (_: IOException) {
            runCatching { socket?.close() }
        }
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 4000
        const val PING_EVERY_MS = 5000L
        const val FIRST_CONNECT_ATTEMPTS = 3
        const val MAX_RECONNECT_ATTEMPTS = 120 // about six minutes at 3 s
        /** A full game's history fits comfortably; anything longer is not from a real host. */
        private const val MAX_LINE = 4 * 1024 * 1024
    }
}

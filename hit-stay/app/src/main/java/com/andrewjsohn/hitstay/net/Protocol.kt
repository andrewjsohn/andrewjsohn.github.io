package com.andrewjsohn.hitstay.net

import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.HitStaySettings
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Wire protocol for multi-device play on a local network: one phone hosts the table (and plays),
 * the others connect over TCP. Messages are single-line JSON objects, one per line.
 *
 * The host is the only authority: clients send intentions, the host applies them to the engine and
 * sends every device a snapshot redacted for that player (see [redactedFor]).
 */
const val PROTOCOL_VERSION = 1
const val DEFAULT_PORT = 47447
const val SERVICE_TYPE = "_hitstay._tcp."
const val HOST_SEAT = 1

val WireJson = Json {
    classDiscriminator = "t"
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
sealed interface ClientMsg {
    @Serializable @SerialName("hello")
    data class Hello(val clientId: String, val name: String, val protocol: Int = PROTOCOL_VERSION) : ClientMsg

    /**
     * An action, stamped with the round and event count the player's screen showed. The host
     * ignores it if the game has moved on (a stale screen or a double tap can never act twice).
     */
    @Serializable @SerialName("act")
    data class Act(val action: NetAction, val round: Int, val seq: Int) : ClientMsg

    @Serializable @SerialName("ping")
    data object Ping : ClientMsg

    @Serializable @SerialName("bye")
    data object Bye : ClientMsg
}

@Serializable
sealed interface NetAction {
    @Serializable @SerialName("reveal")
    data class Reveal(val index: Int) : NetAction

    @Serializable @SerialName("fold")
    data object Fold : NetAction

    @Serializable @SerialName("call")
    data object Call : NetAction

    @Serializable @SerialName("raise")
    data class Raise(val to: Int) : NetAction

    @Serializable @SerialName("hit")
    data object Hit : NetAction

    @Serializable @SerialName("stay")
    data object Stay : NetAction
}

@Serializable
sealed interface ServerMsg {
    @Serializable @SerialName("snapshot")
    data class State(val snapshot: Snapshot) : ServerMsg

    @Serializable @SerialName("rejected")
    data class Rejected(val reason: String) : ServerMsg

    @Serializable @SerialName("closed")
    data class Closed(val reason: String, val title: String = "Table closed") : ServerMsg

    @Serializable @SerialName("pong")
    data object Pong : ServerMsg
}

/** Where the table is in its life cycle; the host drives every transition except the players' own moves. */
@Serializable
enum class Stage {
    /** Players are joining. */
    LOBBY,

    /** Between rounds: the host rolls the limit die. */
    INTRO,

    /** The die is rolled: the host deals. */
    ROLLED,

    /** Everyone picks the card to show, each on their own phone. */
    CHOOSING,

    /** Betting and hit/stay. */
    TABLE,

    /** A round's outcome: the host starts the next round. */
    RESULT,

    /** Final standings. */
    OVER,
}

@Serializable
data class NetPlayer(val id: Int, val name: String, val connected: Boolean, val isHost: Boolean)

@Serializable
data class TableInfo(
    val hostName: String,
    val players: List<NetPlayer>,
    val settings: HitStaySettings,
    val randomFirst: Boolean,
)

/** Everything one device needs to draw the table, already redacted for [you]. */
@Serializable
data class Snapshot(
    val you: Int,
    val stage: Stage,
    val table: TableInfo,
    val game: GameState? = null,
    /** While choosing: who has picked a card (but not which). */
    val chosen: List<Int> = emptyList(),
    /**
     * The host's count of moves in this round. Moves are stamped with it (the redacted event list
     * can be shorter, since other players' choices are hidden while choosing).
     */
    val seq: Int = 0,
) {
    fun player(id: Int): NetPlayer? = table.players.firstOrNull { it.id == id }
}

fun ClientMsg.encode(): String = WireJson.encodeToString(ClientMsg.serializer(), this)
fun ServerMsg.encode(): String = WireJson.encodeToString(ServerMsg.serializer(), this)
fun decodeClient(line: String): ClientMsg? = runCatching { WireJson.decodeFromString(ClientMsg.serializer(), line) }.getOrNull()
fun decodeServer(line: String): ServerMsg? = runCatching { WireJson.decodeFromString(ServerMsg.serializer(), line) }.getOrNull()

/**
 * Reads one line of at most [max] characters, or null at the end of the stream. A longer line
 * throws instead of being buffered, so a misbehaving device can't exhaust the other's memory.
 */
fun java.io.Reader.readLineBounded(max: Int): String? {
    val sb = StringBuilder()
    while (true) {
        val c = read()
        if (c == -1) return if (sb.isEmpty()) null else sb.toString()
        if (c == '\n'.code) return if (sb.endsWith('\r')) sb.substring(0, sb.length - 1) else sb.toString()
        if (sb.length >= max) throw java.io.IOException("Line longer than $max characters")
        sb.append(c.toChar())
    }
}

/** "192.168.1.23" or "192.168.1.23:51000" (the port only when it isn't the default). */
fun joinCode(address: String, port: Int): String = if (port == DEFAULT_PORT) address else "$address:$port"

/** Parses a join code typed by a player; returns host and port, or null. */
fun parseJoinCode(code: String): Pair<String, Int>? {
    val t = code.trim()
    if (t.isEmpty()) return null
    val parts = t.split(":")
    val host = parts[0].trim()
    val port = if (parts.size > 1) parts[1].trim().toIntOrNull() ?: return null else DEFAULT_PORT
    val ipv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
    val m = ipv4.matchEntire(host) ?: return null
    if (m.groupValues.drop(1).any { it.toInt() > 255 }) return null
    if (port !in 1..65535 || parts.size > 2) return null
    return host to port
}

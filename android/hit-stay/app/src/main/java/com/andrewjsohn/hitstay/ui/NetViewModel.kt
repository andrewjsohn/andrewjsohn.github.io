package com.andrewjsohn.hitstay.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.andrewjsohn.hitstay.data.SetupRepository
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.net.ClientConnection
import com.andrewjsohn.hitstay.net.FoundTable
import com.andrewjsohn.hitstay.net.HOST_SEAT
import com.andrewjsohn.hitstay.net.HostController
import com.andrewjsohn.hitstay.net.HostServer
import com.andrewjsohn.hitstay.net.LinkState
import com.andrewjsohn.hitstay.net.NetAction
import com.andrewjsohn.hitstay.net.Snapshot
import com.andrewjsohn.hitstay.net.Stage
import com.andrewjsohn.hitstay.net.TableDiscovery
import com.andrewjsohn.hitstay.net.joinCode
import com.andrewjsohn.hitstay.net.localIpv4
import com.andrewjsohn.hitstay.net.localSocketFor
import com.andrewjsohn.hitstay.net.parseJoinCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable

enum class NetRole { NONE, HOST, CLIENT }

/**
 * Multi-device play over the local network. As HOST this phone runs the table (a [HostServer]) and
 * also plays seat 1; as CLIENT it joins someone else's table. Either way the screen draws the
 * latest [snapshot], which only ever contains what this player may see.
 */
class NetViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SetupRepository(app)
    private val discovery = TableDiscovery(app)

    private val _name = MutableStateFlow("")
    val name: StateFlow<String> = _name.asStateFlow()

    private val _role = MutableStateFlow(NetRole.NONE)
    val role: StateFlow<NetRole> = _role.asStateFlow()

    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    private val _link = MutableStateFlow<LinkState?>(null)
    val link: StateFlow<LinkState?> = _link.asStateFlow()

    private val _joinCode = MutableStateFlow<String?>(null)
    val joinCode: StateFlow<String?> = _joinCode.asStateFlow()

    private val _found = MutableStateFlow<List<FoundTable>>(emptyList())
    val found: StateFlow<List<FoundTable>> = _found.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var server: HostServer? = null
    private var client: ClientConnection? = null
    private var advert: Closeable? = null
    private var browsing: Closeable? = null
    private var pipe: Job? = null
    private var clientId: String? = null

    /**
     * Buttons sit where the previous screen's buttons were: ignore taps briefly after each stage
     * change and, at the table, after every move (your turn can arrive under your finger, and a
     * double tap must not act twice when the turn stays with you).
     */
    private var inputOpenAt = 0L
    private var lastScreen: Triple<Stage, Int?, Int>? = null

    init {
        viewModelScope.launch {
            _name.value = repo.netName()
            clientId = repo.clientId()
        }
    }

    fun setName(n: String) {
        _name.value = n.take(16)
        viewModelScope.launch { repo.saveNetName(_name.value.trim()) }
    }

    // ---- hosting ----

    fun host() {
        if (_role.value != NetRole.NONE) return
        val myName = _name.value.trim().ifBlank { "Host" }
        _role.value = NetRole.HOST
        viewModelScope.launch {
            // Sockets must not be opened on the main thread.
            val app = getApplication<Application>()
            val opened = withContext(Dispatchers.IO) {
                runCatching { HostServer(HostController(myName)).also { it.start() } to localIpv4(app) }
            }
            val (s, ip) = opened.getOrElse { e ->
                _error.value = "Couldn't open a table on this phone (${e.message})."
                _role.value = NetRole.NONE
                return@launch
            }
            if (_role.value != NetRole.HOST) { // left while opening
                withContext(Dispatchers.IO) { s.close() }
                return@launch
            }
            server = s
            _joinCode.value = ip?.let { joinCode(it, s.port) }
            advert = discovery.advertise("$myName's table", s.port)
            pipe = launch {
                launch { s.hostView.collect { publish(it) } }
                // Wi-Fi or the hotspot may be switched on (or change) after the table opens.
                while (isActive) {
                    delay(JOIN_CODE_REFRESH_MS)
                    val now = withContext(Dispatchers.IO) { localIpv4(app) }
                    _joinCode.value = now?.let { joinCode(it, s.port) }
                }
            }
        }
    }

    fun updateSettings(settings: HitStaySettings, randomFirst: Boolean) = hostCall { updateSettings(settings, randomFirst) }
    fun shuffleSeats() = hostCall { shuffleSeats() }
    fun startGame() = hostCall { startGame() }
    fun roll() = hostCall { roll() }
    fun deal() = hostCall { deal() }
    fun nextRound() = hostCall { nextRound() }
    fun playAgain() = hostCall { playAgain() }

    /** Keeps the game moving when the player it waits on has dropped out, as seen on [from]. */
    fun actForAbsent(from: Snapshot, seat: Int) {
        val r = from.game?.round ?: return
        hostCall { actForAbsent(seat, r.number, from.seq) }
    }

    private fun hostCall(block: HostController.() -> Unit) {
        val s = server ?: return
        if (locked()) return
        viewModelScope.launch { s.mutate(block) }
    }

    private fun locked() = SystemClock.uptimeMillis() < inputOpenAt

    // ---- joining ----

    fun startBrowsing() {
        if (browsing != null) return
        browsing = discovery.discover { list -> _found.value = list.sortedBy { it.name } }
    }

    fun stopBrowsing() {
        browsing?.close()
        browsing = null
        _found.value = emptyList()
    }

    fun join(table: FoundTable) = join(table.host, table.port)

    /** Joins by typed code; returns false if the code is not valid. */
    fun joinByCode(code: String): Boolean {
        val (host, port) = parseJoinCode(code) ?: return false
        join(host, port)
        return true
    }

    private fun join(host: String, port: Int) {
        if (_role.value != NetRole.NONE) return
        val id = clientId ?: return
        stopBrowsing()
        val app = getApplication<Application>()
        val conn = ClientConnection(host, port, id, _name.value.trim().ifBlank { "Player" }) { localSocketFor(app, host) }
        client = conn
        _role.value = NetRole.CLIENT
        _link.value = LinkState.Connecting
        conn.start()
        pipe = viewModelScope.launch {
            launch { conn.link.collect { _link.value = it } }
            conn.snapshot.collect { it?.let(::publish) }
        }
    }

    // ---- moves (both roles) ----

    /** Plays [action] from the screen that showed [from]; the host ignores it if the game moved on. */
    fun act(from: Snapshot, action: NetAction) {
        val r = from.game?.round ?: return
        if (locked()) return
        server?.let { s ->
            viewModelScope.launch { s.mutate { act(HOST_SEAT, action, r.number, from.seq) } }
            return
        }
        client?.act(action, r.number, from.seq)
    }

    /** "Leave/Close table" on the final standings, which sits where the previous button was. */
    fun leaveFinished() {
        if (!locked()) leave()
    }

    /** Leaves the table (the host closes it for everyone). */
    fun leave() {
        pipe?.cancel()
        pipe = null
        advert?.close()
        advert = null
        server?.let { s -> CoroutineScope(Dispatchers.IO).launch { s.close() } }
        server = null
        client?.leave()
        client = null
        stopBrowsing()
        _snapshot.value = null
        _link.value = null
        _joinCode.value = null
        _error.value = null
        lastScreen = null
        _role.value = NetRole.NONE
    }

    fun clearError() {
        _error.value = null
    }

    private fun publish(s: Snapshot) {
        // While choosing, other players' choices change the move count: only the stage and your own
        // choice (which swaps your screen) count then.
        val step = when {
            s.stage == Stage.TABLE -> s.seq
            s.stage == Stage.CHOOSING && s.you in s.chosen -> -2
            else -> -1
        }
        val screen = Triple(s.stage, s.game?.round?.number, step)
        if (screen != lastScreen) {
            lastScreen = screen
            inputOpenAt = SystemClock.uptimeMillis() + INPUT_LOCK_MILLIS
        }
        _snapshot.value = s
    }

    override fun onCleared() {
        leave()
    }

    companion object {
        const val INPUT_LOCK_MILLIS = 450L
        private const val JOIN_CODE_REFRESH_MS = 3_000L
    }
}

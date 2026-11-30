package com.andrewjsohn.hitstay.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.MAX_PLAYERS
import com.andrewjsohn.hitstay.game.MIN_PLAYERS
import com.andrewjsohn.hitstay.net.FoundTable
import com.andrewjsohn.hitstay.net.LinkState
import com.andrewjsohn.hitstay.net.NetAction
import com.andrewjsohn.hitstay.net.Snapshot
import com.andrewjsohn.hitstay.net.Stage
import com.andrewjsohn.hitstay.ui.NetRole
import com.andrewjsohn.hitstay.ui.NetViewModel
import com.andrewjsohn.hitstay.ui.components.CardBack
import com.andrewjsohn.hitstay.ui.components.Eyebrow
import com.andrewjsohn.hitstay.ui.components.NumberCard
import com.andrewjsohn.hitstay.ui.components.Panel
import com.andrewjsohn.hitstay.ui.components.PlayerAvatar
import com.andrewjsohn.hitstay.ui.components.PrimaryButton
import com.andrewjsohn.hitstay.ui.components.SecondaryButton
import com.andrewjsohn.hitstay.ui.components.Tag
import com.andrewjsohn.hitstay.ui.theme.Cinzel
import com.andrewjsohn.hitstay.ui.theme.Palette
import kotlinx.coroutines.delay

/** Everything for playing on several phones; [onExit] returns to the main menu. */
@Composable
fun NetApp(vm: NetViewModel, onExit: () -> Unit) {
    val role by vm.role.collectAsStateWithLifecycle()
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val link by vm.link.collectAsStateWithLifecycle()
    val name by vm.name.collectAsStateWithLifecycle()
    val joinCode by vm.joinCode.collectAsStateWithLifecycle()
    val found by vm.found.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var joining by rememberSaveable { mutableStateOf(false) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }

    // Ask before leaving a game in progress, or before a host sends waiting players away.
    val stage = snapshot?.stage
    val othersSeated = (snapshot?.table?.players?.size ?: 0) > 1
    val askFirst = (stage != null && stage != Stage.LOBBY && stage != Stage.OVER) || (role == NetRole.HOST && othersSeated && stage != Stage.OVER)
    val leaveTable = { if (askFirst) confirmLeave = true else vm.leave() }
    BackHandler {
        when {
            link is LinkState.Ended || link is LinkState.Refused -> vm.leave()
            role == NetRole.NONE && joining -> joining = false
            role == NetRole.NONE -> onExit()
            else -> leaveTable()
        }
    }

    val s = snapshot
    val ended = link as? LinkState.Ended
    val refused = link as? LinkState.Refused
    when {
        ended != null || refused != null -> NetMessageScreen(
            title = refused?.let { "Couldn't join" } ?: ended!!.title,
            body = refused?.reason ?: ended!!.reason,
            onBack = { vm.leave() },
        )
        role == NetRole.NONE && !joining -> NetHomeScreen(
            name = name,
            onName = vm::setName,
            onHost = vm::host,
            onJoin = { joining = true },
            onBack = onExit,
            error = error,
            onDismissError = vm::clearError,
        )
        role == NetRole.NONE -> JoinScreen(
            found = found,
            onStart = vm::startBrowsing,
            onStop = vm::stopBrowsing,
            onJoin = { vm.join(it) },
            onCode = { vm.joinByCode(it) },
            onBack = { joining = false },
        )
        s == null -> NetMessageScreen(
            title = if (role == NetRole.HOST) "Opening your table…" else "Joining the table…",
            body = if (role == NetRole.HOST) "" else "Connecting over Wi-Fi.",
            onBack = { vm.leave() },
            busy = true,
        )
        s.stage == Stage.LOBBY -> LobbyScreen(
            s,
            isHost = role == NetRole.HOST,
            joinCode = joinCode,
            onSettings = vm::updateSettings,
            onShuffle = vm::shuffleSeats,
            onStart = vm::startGame,
            onBack = leaveTable,
        )
        else -> NetGame(s, isHost = role == NetRole.HOST, vm = vm)
    }

    if (link is LinkState.Reconnecting) ReconnectBanner()

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            containerColor = Palette.SurfaceHigh,
            title = { Text(if (role == NetRole.HOST) "Close the table?" else "Leave the table?", style = MaterialTheme.typography.headlineSmall, color = Palette.Text) },
            text = {
                Text(
                    when {
                        role != NetRole.HOST -> "You can rejoin from this phone while the game is on."
                        stage == Stage.LOBBY -> "Everyone who joined is sent back."
                        else -> "The game ends for everyone."
                    },
                    color = Palette.TextDim,
                )
            },
            confirmButton = { TextButton(onClick = { confirmLeave = false; vm.leave() }) { Text(if (role == NetRole.HOST) "Close" else "Leave", color = Palette.Ember) } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep playing", color = Palette.Gold) } },
        )
    }
}

// ---------------------------------------------------------------- menus

@Composable
internal fun NetHomeScreen(
    name: String,
    onName: (String) -> Unit,
    onHost: () -> Unit,
    onJoin: () -> Unit,
    onBack: () -> Unit,
    error: String?,
    onDismissError: () -> Unit,
) {
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TopBar("Several phones", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Everyone plays on their own phone. Connect all phones to the same Wi-Fi, or to one phone's hotspot. No internet or accounts needed.",
                style = MaterialTheme.typography.bodyLarge,
                color = Palette.TextDim,
            )
            Spacer(Modifier.height(22.dp))
            Eyebrow("Your name")
            Spacer(Modifier.height(10.dp))
            TextBox(name, onName, placeholder = "Name shown at the table", tag = "net_name")
            Spacer(Modifier.height(22.dp))
            OptionCard(
                title = "Host a table",
                body = "This phone runs the game, and you play too. Others join you.",
                enabled = name.isNotBlank(),
                onClick = onHost,
                tag = "host",
            ) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    com.andrewjsohn.hitstay.ui.components.LimitDie(null, size = 44.dp, label = "★")
                }
            }
            Spacer(Modifier.height(12.dp))
            OptionCard(
                title = "Join a table",
                body = "Find a table on this Wi-Fi, or type its join code.",
                enabled = name.isNotBlank(),
                onClick = onJoin,
                tag = "join",
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                    CardBack(Modifier.width(26.dp))
                    NumberCard(7, Modifier.width(26.dp))
                }
            }
            if (name.isBlank()) {
                Text("Enter your name to continue.", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint, modifier = Modifier.padding(top = 10.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (error != null) {
        AlertDialog(
            onDismissRequest = onDismissError,
            containerColor = Palette.SurfaceHigh,
            title = { Text("Something went wrong", style = MaterialTheme.typography.headlineSmall, color = Palette.Text) },
            text = { Text(error, color = Palette.TextDim) },
            confirmButton = { TextButton(onClick = onDismissError) { Text("OK", color = Palette.Gold) } },
        )
    }
}

@Composable
internal fun JoinScreen(
    found: List<FoundTable>,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onJoin: (FoundTable) -> Unit,
    onCode: (String) -> Boolean,
    onBack: () -> Unit,
) {
    // Look for tables only while this screen is visible (discovery holds a Wi-Fi multicast lock).
    LifecycleStartEffect(Unit) {
        onStart()
        onStopOrDispose { onStop() }
    }
    var code by rememberSaveable { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TopBar("Join a table", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Tables on this network", Modifier.weight(1f))
                PulseDot()
            }
            Spacer(Modifier.height(10.dp))
            if (found.isEmpty()) {
                Panel(Modifier.fillMaxWidth()) {
                    Text(
                        "Looking for tables… Make sure the host has opened a table and that you're on the same Wi-Fi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.TextDim,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            found.forEach { t ->
                val shape = RoundedCornerShape(16.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.04f))
                        .border(1.dp, Palette.Gold.copy(alpha = 0.45f), shape)
                        .clickable(role = Role.Button) { onJoin(t) }
                        .padding(16.dp)
                        .testTag("table_${t.host}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    com.andrewjsohn.hitstay.ui.components.LimitDie(null, size = 34.dp, label = "★")
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(com.andrewjsohn.hitstay.net.joinCode(t.host, t.port), style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
                    }
                    Text("JOIN", style = MaterialTheme.typography.labelLarge, color = Palette.Gold)
                }
            }
            Spacer(Modifier.height(22.dp))
            Eyebrow("Or enter the join code", color = Palette.TextDim)
            Spacer(Modifier.height(10.dp))
            TextBox(
                code,
                { code = it.filter { c -> c.isDigit() || c == '.' || c == ':' }.take(21); bad = false },
                placeholder = "e.g. 192.168.1.23",
                keyboardType = KeyboardType.Uri,
                tag = "join_code",
                onDone = { if (!onCode(code)) bad = true },
            )
            if (bad) Text("That doesn't look like a join code. It's shown on the host's phone.", style = MaterialTheme.typography.bodySmall, color = Palette.Ember, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            SecondaryButton("Join with code", { if (!onCode(code)) bad = true }, Modifier.fillMaxWidth().testTag("join_with_code"), enabled = code.isNotBlank())
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun LobbyScreen(
    s: Snapshot,
    isHost: Boolean,
    joinCode: String?,
    onSettings: (HitStaySettings, Boolean) -> Unit,
    onShuffle: () -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
) {
    val t = s.table
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar(if (isHost) "Your table" else "${t.hostName}'s table", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            if (isHost) {
                Panel(Modifier.fillMaxWidth(), borderColor = Palette.Gold.copy(alpha = 0.5f), background = Palette.Gold.copy(alpha = 0.06f)) {
                    Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Eyebrow("Join code")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            joinCode ?: "No Wi-Fi",
                            fontFamily = Cinzel,
                            fontWeight = FontWeight.Black,
                            fontSize = 30.sp,
                            color = if (joinCode != null) Palette.GoldBright else Palette.Ember,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("code"),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (joinCode != null) "On the other phones: Play on several phones → Join a table. Your table appears automatically; if not, type this code."
                            else "Connect to Wi-Fi or turn on this phone's hotspot so others can join.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.TextDim,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                Text("You're in. ${t.hostName} will start the game when everyone has joined.", style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
            }
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Players · ${t.players.size} of $MAX_PLAYERS", Modifier.weight(1f))
                if (isHost && t.players.size > 1) {
                    Text("Shuffle seats", style = MaterialTheme.typography.labelLarge, color = Palette.Gold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onShuffle).padding(6.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    t.players.forEachIndexed { i, p ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Palette.TextFaint, modifier = Modifier.width(22.dp))
                            PlayerAvatar(p.name, i, size = 32.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(p.name + if (p.id == s.you) " (you)" else "", style = MaterialTheme.typography.titleMedium, color = Palette.Text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (p.isHost) Tag("Host", Palette.Gold)
                        }
                    }
                    if (t.players.size < MIN_PLAYERS) {
                        Text("Waiting for players to join…", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Eyebrow("Table rules", color = Palette.TextDim)
            Spacer(Modifier.height(8.dp))
            if (isHost) {
                HostSettings(t.settings, t.randomFirst, onSettings)
            } else {
                Text(
                    "${t.settings.startChips} starting chips · base bet +1 every ${t.settings.raiseBaseEvery} rounds" + if (t.randomFirst) " · random first player" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.TextDim,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        Box(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp)) {
            if (isHost) {
                PrimaryButton(
                    if (t.players.size < MIN_PLAYERS) "Waiting for players" else "Start game · ${t.players.size} players",
                    onStart,
                    Modifier.fillMaxWidth().testTag("start_game"),
                    enabled = t.players.size >= MIN_PLAYERS,
                )
            } else {
                WaitingNote("Waiting for ${t.hostName} to start")
            }
        }
    }
}

@Composable
private fun HostSettings(settings: HitStaySettings, randomFirst: Boolean, onChange: (HitStaySettings, Boolean) -> Unit) {
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Starting chips", style = MaterialTheme.typography.titleSmall, color = Palette.Text)
            Spacer(Modifier.height(8.dp))
            Choice(HitStaySettings.START_CHIP_OPTIONS, settings.startChips) { onChange(settings.copy(startChips = it), randomFirst) }
            Spacer(Modifier.height(14.dp))
            Text("Base bet +1 every … rounds", style = MaterialTheme.typography.titleSmall, color = Palette.Text)
            Spacer(Modifier.height(8.dp))
            Choice(HitStaySettings.RAISE_EVERY_OPTIONS, settings.raiseBaseEvery) { onChange(settings.copy(raiseBaseEvery = it), randomFirst) }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Draw for first player", style = MaterialTheme.typography.titleSmall, color = Palette.Text)
                    Text("Off: seat 1 starts.", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
                }
                Switch(
                    checked = randomFirst,
                    onCheckedChange = { onChange(settings, it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Palette.Ink, checkedTrackColor = Palette.Gold, checkedBorderColor = Palette.Gold, uncheckedThumbColor = Palette.TextDim, uncheckedTrackColor = Color.White.copy(alpha = 0.06f), uncheckedBorderColor = Palette.Stroke),
                )
            }
        }
    }
}

@Composable
private fun Choice(options: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val sel = o == selected
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.weight(1f).height(40.dp).clip(shape)
                    .background(if (sel) Palette.Gold else Color.White.copy(alpha = 0.04f))
                    .border(1.dp, if (sel) Palette.GoldBright else Palette.StrokeSoft, shape)
                    .clickable(role = Role.RadioButton) { onSelect(o) },
                contentAlignment = Alignment.Center,
            ) {
                Text("$o", style = MaterialTheme.typography.labelLarge, color = if (sel) Palette.Ink else Palette.TextDim)
            }
        }
    }
}

// ---------------------------------------------------------------- in game

@Composable
private fun NetGame(s: Snapshot, isHost: Boolean, vm: NetViewModel) {
    // Your hidden cards are on screen while choosing and at the table: keep them out of
    // screenshots, screen recordings and the recent-apps thumbnail.
    val activity = LocalActivity.current
    val secure = s.stage == Stage.CHOOSING || s.stage == Stage.TABLE
    DisposableEffect(activity, secure) {
        val w = activity?.window
        if (secure) w?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (secure) w?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val g = s.game ?: return
    val host = s.table.hostName
    val absent = s.table.players.filter { !it.connected }.map { it.id }.toSet()
    when (s.stage) {
        Stage.INTRO -> RoundIntroScreen(g, rolled = false, onRoll = vm::roll, onDeal = {}, waitingText = if (isHost) null else "Waiting for $host to roll the die")
        Stage.ROLLED -> RoundIntroScreen(g, rolled = true, onRoll = {}, onDeal = vm::deal, waitingText = if (isHost) null else "Waiting for $host to deal")
        Stage.CHOOSING -> {
            val r = g.round!!
            val mine = r.seats[s.you]
            if (mine != null && mine.hand.revealIndex == null) {
                ChooseScreen(g, s.you, onChoose = { vm.act(s, NetAction.Reveal(it)) })
            } else {
                ChoosingWaitScreen(s, isHost, absent, onActForAbsent = { vm.actForAbsent(s, it) })
            }
        }
        Stage.TABLE -> {
            val number = g.round!!.number
            var revealing by remember(number) { mutableStateOf(true) }
            LaunchedEffect(number) {
                delay(2600)
                revealing = false
            }
            TableScreen(
                g,
                if (revealing) TableMode.REVEALING else TableMode.PLAY,
                TableActions(
                    onFold = { vm.act(s, NetAction.Fold) },
                    onCall = { vm.act(s, NetAction.Call) },
                    onRaise = { _, to -> vm.act(s, NetAction.Raise(to)) },
                    onHit = { vm.act(s, NetAction.Hit) },
                    onStay = { vm.act(s, NetAction.Stay) },
                ),
                net = NetTable(s.you, absent, isHost, onActForAbsent = { vm.actForAbsent(s, it) }),
            )
        }
        Stage.RESULT -> ResultScreen(g, onContinue = vm::nextRound, waitingText = if (isHost) null else "Waiting for $host")
        Stage.OVER -> GameOverScreen(
            g,
            onPlayAgain = vm::playAgain,
            onHome = vm::leaveFinished,
            waitingText = if (isHost) null else "Waiting for $host to start a rematch",
            homeLabel = if (isHost) "Close table" else "Leave table",
        )
        Stage.LOBBY -> Unit
    }
}

/** After choosing (or when out of the game): who's still deciding, with your card shown. */
@Composable
internal fun ChoosingWaitScreen(s: Snapshot, isHost: Boolean, absent: Set<Int>, onActForAbsent: (Int) -> Unit) {
    val g = s.game!!
    val r = g.round!!
    val mine = r.seats[s.you]
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(14.dp))
        Eyebrow("Round ${r.number} · limit ${r.limit}")
        Spacer(Modifier.height(4.dp))
        Text("Waiting for everyone to choose", style = MaterialTheme.typography.headlineSmall, color = Palette.Text)
        Spacer(Modifier.height(18.dp))
        if (mine != null) {
            // Only the card you chose is shown; the hidden ones stay behind hold-to-peek, as at the table.
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            mine.hand.dealt.forEachIndexed { i, v ->
                                if (i == mine.hand.revealIndex) {
                                    Box(Modifier.width(44.dp).border(2.dp, Palette.Gold, RoundedCornerShape(6.dp))) { NumberCard(v, Modifier.fillMaxWidth()) }
                                } else {
                                    CardBack(Modifier.width(44.dp))
                                }
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Text("Your face-up card. The others stay secret.", style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                    }
                    Spacer(Modifier.height(12.dp))
                    PeekArea(mine, r.limit, preview = false, buzz = {})
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Panel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 6.dp)) {
                r.order.forEach { id ->
                    val p = g.player(id)
                    val done = id in s.chosen
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlayerAvatar(p.name, g.players.indexOf(p), size = 28.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(p.name + if (id == s.you) " (you)" else "", style = MaterialTheme.typography.titleSmall, color = Palette.Text, modifier = Modifier.weight(1f))
                        when {
                            done -> Tag("Chosen", Palette.Mint)
                            id in absent && isHost -> Text(
                                "PICK FOR THEM",
                                style = MaterialTheme.typography.labelMedium,
                                color = Palette.Ember,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onActForAbsent(id) }.padding(8.dp),
                            )
                            id in absent -> Tag("Offline", Palette.Ember)
                            else -> PulseDot()
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- bits

@Composable
internal fun NetMessageScreen(title: String, body: String, onBack: () -> Unit, busy: Boolean = false) {
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (busy) PulseDot(size = 14) else com.andrewjsohn.hitstay.ui.components.LimitDie(null, size = 64.dp, label = "!")
            Spacer(Modifier.height(20.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Palette.Text, textAlign = TextAlign.Center)
            if (body.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(body, style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim, textAlign = TextAlign.Center)
            }
        }
        SecondaryButton(if (busy) "Cancel" else "Back", onBack, Modifier.fillMaxWidth())
    }
}

@Composable
private fun ReconnectBanner() {
    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier
                .padding(top = 8.dp)
                .clip(CircleShape)
                .background(Palette.Crimson)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PulseDot(color = Color.White)
            Spacer(Modifier.width(8.dp))
            Text("Reconnecting to the table…", style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
    }
}

@Composable
private fun PulseDot(size: Int = 8, color: Color = Palette.Gold) {
    val a = rememberInfiniteTransition(label = "dot").animateFloat(0.3f, 1f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(size.dp).drawBehind { drawCircle(color.copy(alpha = a.value)) })
}

@Composable
private fun OptionCard(title: String, body: String, enabled: Boolean, onClick: () -> Unit, tag: String, icon: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = if (enabled) 0.05f else 0.02f))
            .border(1.5.dp, if (enabled) Palette.Gold.copy(alpha = 0.6f) else Palette.StrokeSoft, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(18.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = if (enabled) Palette.Text else Palette.TextFaint)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
    }
}

@Composable
private fun TextBox(
    value: String,
    onValue: (String) -> Unit,
    placeholder: String,
    tag: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    onDone: (() -> Unit)? = null,
) {
    BasicTextField(
        value = value,
        onValueChange = onValue,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = Palette.Text),
        cursorBrush = SolidColor(Palette.Gold),
        keyboardOptions = KeyboardOptions(
            capitalization = if (keyboardType == KeyboardType.Text) KeyboardCapitalization.Words else KeyboardCapitalization.None,
            keyboardType = keyboardType,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        modifier = Modifier.fillMaxWidth().testTag(tag),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Palette.StrokeSoft, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.titleMedium, color = Palette.TextFaint)
                inner()
            }
        },
    )
}

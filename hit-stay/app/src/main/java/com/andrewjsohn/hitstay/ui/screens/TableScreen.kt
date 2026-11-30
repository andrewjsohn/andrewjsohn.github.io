package com.andrewjsohn.hitstay.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.Phase
import com.andrewjsohn.hitstay.game.Round
import com.andrewjsohn.hitstay.game.SeatState
import com.andrewjsohn.hitstay.ui.components.CardBack
import com.andrewjsohn.hitstay.ui.components.ChipIcon
import com.andrewjsohn.hitstay.ui.components.Eyebrow
import com.andrewjsohn.hitstay.ui.components.FirstMarker
import com.andrewjsohn.hitstay.ui.components.FlipCard
import com.andrewjsohn.hitstay.ui.components.LimitDie
import com.andrewjsohn.hitstay.ui.components.NumberCard
import com.andrewjsohn.hitstay.ui.components.Panel
import com.andrewjsohn.hitstay.ui.components.PlayerAvatar
import com.andrewjsohn.hitstay.ui.components.PrimaryButton
import com.andrewjsohn.hitstay.ui.components.SecondaryButton
import com.andrewjsohn.hitstay.ui.components.Tag
import com.andrewjsohn.hitstay.ui.components.cardLabel
import com.andrewjsohn.hitstay.ui.eventText
import com.andrewjsohn.hitstay.ui.phaseTitle
import com.andrewjsohn.hitstay.ui.theme.Cinzel
import com.andrewjsohn.hitstay.ui.theme.Palette
import kotlinx.coroutines.delay

class TableActions(
    val onStart: () -> Unit = {},
    /** The next player confirms they have the phone (only then do their peek and buttons appear). */
    val onTakeTurn: (Int) -> Unit = {},
    val onFold: (Int) -> Unit = {},
    val onCall: (Int) -> Unit = {},
    val onRaise: (Int, Int) -> Unit = { _, _ -> },
    val onHit: (Int) -> Unit = {},
    val onStay: (Int) -> Unit = {},
)

enum class TableMode {
    /** Everyone's chosen card flips face-up before the first round of betting. */
    REVEALING,

    /** The turn has passed: hand the phone over before the next player's peek and buttons appear. */
    HANDOFF,

    /** The acting player has the phone. */
    PLAY,
}

/** Multi-device play: who is looking at this phone, and who has dropped off the network. */
class NetTable(
    val viewer: Int,
    val absent: Set<Int> = emptySet(),
    val isHost: Boolean = false,
    val onActForAbsent: (Int) -> Unit = {},
)

/** Approximate heights of the two seat layouts, used to pick one that fits. */
private val FULL_ROW = 122.dp
private val COMPACT_ROW = 66.dp

/** The shared table. [peekPreview] shows the actor's private hand (screenshots only). */
@Composable
fun TableScreen(
    game: GameState,
    mode: TableMode,
    actions: TableActions,
    peekPreview: Boolean = false,
    net: NetTable? = null,
) {
    val r = game.round ?: return
    val listState = rememberLazyListState()
    val seats = r.order
    // Keep the actor in view, with the seat before them (usually whoever just bet) when there is room.
    LaunchedEffect(r.toAct, r.phase) {
        val i = seats.indexOf(r.toAct)
        if (i < 0) return@LaunchedEffect
        val info = listState.layoutInfo
        val viewport = info.viewportEndOffset - info.viewportStartOffset
        val rowH = info.visibleItemsInfo.maxOfOrNull { it.size } ?: 0
        val target = if (i > 0 && rowH > 0 && 2 * rowH + info.mainAxisItemSpacing <= viewport) i - 1 else i
        listState.animateScrollToItem(target)
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TableHeader(r, mode)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Switch to one-line seats when the full layout would not fit everyone on screen.
            val compact = maxHeight < FULL_ROW * seats.size
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
            ) {
                items(seats, key = { it }) { id ->
                    SeatRow(
                        game, r, r.seat(id), mode = mode, compact = compact,
                        you = net?.viewer == id, offline = net != null && id in net.absent,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp)) {
            when {
                net != null && mode == TableMode.REVEALING -> NetRevealPanel(game, r)
                net != null && r.toAct != net.viewer -> NetWaitingPanel(game, r, net, peekPreview)
                mode == TableMode.REVEALING -> RevealPanel(game, r, actions.onStart)
                mode == TableMode.HANDOFF -> HandoffPanel(game, r, actions)
                else -> ActionPanel(game, r, actions, peekPreview)
            }
        }
    }
}

@Composable
private fun TableHeader(r: Round, mode: TableMode) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Eyebrow("Round ${r.number} · base bet ${r.baseBet}")
            Spacer(Modifier.height(4.dp))
            AnimatedContent(
                targetState = if (mode == TableMode.REVEALING) "Cards revealed" else phaseTitle(r.phase),
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "phase",
            ) { t ->
                Text(t, style = MaterialTheme.typography.headlineSmall, color = Palette.Text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChipIcon(size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Text("Pot ", style = MaterialTheme.typography.titleSmall, color = Palette.TextDim)
                Text("${r.pot}", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Palette.GoldBright, modifier = Modifier.testTag("pot"))
                val actor = r.toAct
                if (actor != null && mode == TableMode.PLAY && (r.phase == Phase.BET1 || r.phase == Phase.BET2)) {
                    // In the same unit as the bet amounts: the most anyone may bet this betting round.
                    Spacer(Modifier.width(12.dp))
                    Text("Max bet ", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                    Text("${r.maxRaiseTo(actor)}", style = MaterialTheme.typography.labelMedium, color = Palette.Text)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LimitDie(r.limit, size = 60.dp)
            Text("LIMIT", style = MaterialTheme.typography.labelSmall, color = Palette.Gold)
        }
    }
}

@Composable
private fun SeatRow(
    game: GameState,
    r: Round,
    seat: SeatState,
    mode: TableMode,
    compact: Boolean,
    modifier: Modifier = Modifier,
    you: Boolean = false,
    offline: Boolean = false,
) {
    val p = game.player(seat.id)
    val label = if (you) "${p.name} (you)" else p.name
    val idx = game.players.indexOf(p)
    val revealing = mode == TableMode.REVEALING
    val acting = !revealing && r.toAct == seat.id
    val shape = RoundedCornerShape(if (compact) 14.dp else 18.dp)
    // On the reveal screen the chosen cards start face-down and flip together.
    var flipped by remember(r.number, revealing) { mutableStateOf(!revealing) }
    LaunchedEffect(r.number, revealing) {
        if (revealing) {
            delay(350L + r.order.indexOf(seat.id) * 160L)
            flipped = true
        }
    }
    val showing = if (flipped || seat.hand.revealIndex == null) cardLabel(seat.hand.visible.sum()) else "–"
    val container = Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(if (acting) Palette.Gold.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.035f))
        .border(if (acting) 1.5.dp else 1.dp, if (acting) Palette.Gold.copy(alpha = 0.8f) else Palette.StrokeSoft, shape)
        .graphicsLayer { alpha = if (seat.folded) 0.55f else 1f }
        .testTag("seat_${seat.id}")

    if (compact) {
        Row(modifier.then(container).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SeatAvatar(p.name, idx, first = seat.id == r.first, size = 30.dp)
            Spacer(Modifier.width(8.dp))
            // Name and cards share the row, so a long hand never squeezes the name away.
            Column(Modifier.weight(0.9f)) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (offline) "offline · ${seat.chipsLeft} left" else "${seat.chipsLeft} left", style = MaterialTheme.typography.bodySmall, color = if (offline) Palette.Ember else Palette.TextDim, maxLines = 1)
            }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.weight(1.1f)) { HandStrip(seat, flipped, cardWidth = 24.dp, gap = 3.dp) }
            Spacer(Modifier.width(8.dp))
            // Fixed width so every row's cards line up, whatever badge it shows.
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(84.dp)) {
                StatusBadge(r, seat, acting, single = true)
                Text(showing, fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Palette.Text)
            }
        }
        return
    }

    Column(modifier.then(container).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SeatAvatar(p.name, idx, first = seat.id == r.first, size = 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChipIcon(size = 12.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("${seat.chipsLeft} left", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    if (offline) {
                        Spacer(Modifier.width(8.dp))
                        Text("OFFLINE", style = MaterialTheme.typography.labelSmall, color = Palette.Ember)
                    }
                }
            }
            StatusBadge(r, seat, acting)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            HandStrip(seat, flipped, cardWidth = 34.dp, gap = 5.dp, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("SHOWING", style = MaterialTheme.typography.labelSmall, color = Palette.TextFaint)
                Text(showing, fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Palette.Text)
            }
        }
    }
}

@Composable
private fun SeatAvatar(name: String, index: Int, first: Boolean, size: Dp) {
    // The marker is offset, not padded, so every seat's text lines up.
    Box(Modifier.size(size)) {
        PlayerAvatar(name, index, size = size)
        if (first) FirstMarker(Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp), size = 16.dp)
    }
}

/** Status tag plus this round's bet. [single] shows only the most important one (compact rows). */
@Composable
private fun StatusBadge(r: Round, seat: SeatState, acting: Boolean, single: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        var tagged = true
        when {
            seat.folded -> Tag("Folded", Palette.TextFaint)
            seat.allIn -> Tag("All in", Palette.Ember, filled = true)
            r.phase == Phase.HITS && seat.stayed -> Tag("Stayed", Palette.Mint)
            acting -> Tag("To act", Palette.Gold, filled = true)
            else -> tagged = false
        }
        if (single && tagged) return@Row
        if (!seat.folded && (r.phase == Phase.BET1 || r.phase == Phase.BET2) && seat.street > 0) {
            Spacer(Modifier.width(6.dp))
            BetPill(seat.street)
        }
    }
}

/**
 * Two face-down cards plus the face-up one, then every hit. Scrolls from the end, so the newest
 * card is always visible however many hits there are.
 */
@Composable
private fun HandStrip(seat: SeatState, flipped: Boolean, cardWidth: Dp, gap: Dp, modifier: Modifier = Modifier) {
    val hand = seat.hand
    Row(
        modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        hand.dealt.forEachIndexed { i, v ->
            Box(Modifier.width(cardWidth)) {
                if (i == hand.revealIndex) {
                    FlipCard(
                        faceUp = flipped,
                        front = { NumberCard(v, Modifier.fillMaxWidth()) },
                        back = { CardBack(Modifier.fillMaxWidth()) },
                    )
                } else {
                    CardBack(Modifier.fillMaxWidth())
                }
            }
        }
        if (hand.hits.isNotEmpty()) {
            Box(Modifier.padding(horizontal = 2.dp).width(1.dp).height(cardWidth * 1.2f).background(Palette.StrokeSoft))
        }
        hand.hits.forEach { v -> NumberCard(v, Modifier.width(cardWidth)) }
    }
}

@Composable
private fun BetPill(amount: Int) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(Palette.Gold.copy(alpha = 0.14f))
            .border(1.dp, Palette.Gold.copy(alpha = 0.5f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChipIcon(size = 12.dp)
        Spacer(Modifier.width(4.dp))
        Text("$amount", style = MaterialTheme.typography.labelLarge, color = Palette.GoldBright)
    }
}

@Composable
private fun RevealPanel(game: GameState, r: Round, onStart: () -> Unit) {
    val firstActor = r.toAct?.let { game.player(it).name }
    Column {
        Text(
            when {
                r.phase == Phase.HITS -> "Someone is all in from the base bet, so there's no betting this round. Hits start with ${firstActor ?: "the first player"}."
                firstActor != null -> "Everyone's face-up card is on the table. $firstActor opens the betting."
                else -> "Everyone's face-up card is on the table."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.TextDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        PrimaryButton(if (r.phase == Phase.HITS) "Start hits" else "Start betting", onStart, Modifier.fillMaxWidth().testTag("start_betting"))
    }
}

/**
 * Between turns. The next player's peek and buttons only appear once they confirm they hold the
 * phone, so the previous player can't peek at their cards. The row where the action buttons were
 * is left inert, so a repeated tap there does nothing.
 */
@Composable
private fun HandoffPanel(game: GameState, r: Round, actions: TableActions) {
    val id = r.toAct ?: return
    val p = game.player(id)
    Panel(Modifier.fillMaxWidth(), borderColor = Palette.Gold.copy(alpha = 0.45f), background = Palette.SurfaceHigh.copy(alpha = 0.9f)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerAvatar(p.name, game.players.indexOf(p), size = 28.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Pass the phone to ${p.name}", style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        r.events.lastOrNull()?.let { eventText(game, it) } ?: phaseTitle(r.phase),
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton("I'm ${p.name}", { actions.onTakeTurn(id) }, Modifier.fillMaxWidth().testTag("take_turn"))
            Spacer(Modifier.height(10.dp))
            // Inert space the size of the action controls, so a repeated tap where they were lands on nothing.
            val betting = r.phase == Phase.BET1 || r.phase == Phase.BET2
            Box(Modifier.fillMaxWidth().heightIn(min = if (betting) 114.dp else 56.dp), contentAlignment = Alignment.Center) {
                Text("Only ${p.name} should see the next screen.", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Controls for whoever's turn it is. */
@Composable
private fun ActionPanel(game: GameState, r: Round, actions: TableActions, peekPreview: Boolean) {
    val id = r.toAct ?: return
    val p = game.player(id)
    val seat = r.seat(id)
    val haptics = LocalHapticFeedback.current
    val buzz = { if (game.settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    Panel(Modifier.fillMaxWidth(), borderColor = Palette.Gold.copy(alpha = 0.45f), background = Palette.SurfaceHigh.copy(alpha = 0.9f)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerAvatar(p.name, game.players.indexOf(p), size = 28.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${p.name}'s turn", style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        r.events.lastOrNull()?.let { eventText(game, it) } ?: phaseTitle(r.phase),
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // Keyed by player so a held peek never carries over to anyone else.
            key(id) { PeekArea(seat, r.limit, preview = peekPreview, buzz = buzz) }
            Spacer(Modifier.height(10.dp))
            when (r.phase) {
                Phase.HITS -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Stay", { buzz(); actions.onStay(id) }, Modifier.weight(1f).height(56.dp).testTag("stay"))
                    PrimaryButton("Hit", { buzz(); actions.onHit(id) }, Modifier.weight(1f).height(56.dp).testTag("hit"))
                }
                else -> key(id, r.phase, r.high, r.cap) { BettingControls(r, id, actions, buzz) }
            }
        }
    }
}

/** Press and hold to see your own hidden cards; they disappear as soon as you let go. */
@Composable
internal fun PeekArea(seat: SeatState, limit: Int, preview: Boolean, buzz: () -> Unit) {
    var holding by remember { mutableStateOf(preview) }
    // TalkBack users can't press and hold: a double-tap shows the cards for a few seconds instead.
    var announced by remember { mutableIntStateOf(0) }
    LaunchedEffect(announced) {
        if (announced > 0) {
            delay(5000)
            holding = false
        }
    }
    val shape = RoundedCornerShape(14.dp)
    val total = seat.hand.total
    val over = total > limit
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(shape)
            .background(if (holding) Palette.Ink.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.04f))
            .border(1.dp, if (holding) Palette.Gold.copy(alpha = 0.6f) else Palette.StrokeSoft, shape)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    holding = true
                    buzz()
                    tryAwaitRelease()
                    holding = false
                })
            }
            .semantics {
                role = Role.Button
                contentDescription = if (holding) {
                    "Your cards: " + seat.hand.cards.joinToString { if (it < 0) "minus ${-it}" else "$it" } + ". Total $total, limit $limit."
                } else {
                    "Show my cards"
                }
                if (holding) liveRegion = LiveRegionMode.Polite
                onClick(label = if (holding) "Hide my cards" else "Show my cards") {
                    holding = !holding
                    if (holding) announced++
                    true
                }
            }
            .testTag("peek"),
        contentAlignment = Alignment.Center,
    ) {
        if (holding) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState(), reverseScrolling = true),
                ) {
                    seat.hand.cards.forEachIndexed { i, v ->
                        val hidden = i < seat.hand.dealt.size && i != seat.hand.revealIndex
                        Box(
                            Modifier
                                .width(40.dp)
                                .then(if (hidden) Modifier.border(2.dp, Palette.Gold, RoundedCornerShape(6.dp)) else Modifier),
                        ) {
                            NumberCard(v, Modifier.fillMaxWidth())
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (over) "OVER" else "TOTAL", style = MaterialTheme.typography.labelSmall, color = if (over) Palette.Ember else Palette.TextFaint)
                    Text("${cardLabel(total)} / $limit", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = if (over) Palette.Ember else Palette.GoldBright)
                    Text("gold = hidden", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = Palette.TextFaint)
                }
            }
        } else {
            Text(
                "Hold to peek at your cards",
                style = MaterialTheme.typography.labelLarge,
                color = Palette.Gold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun BettingControls(r: Round, id: Int, actions: TableActions, buzz: () -> Unit) {
    val toCall = r.toCall(id)
    val min = r.minRaiseTo(id)
    val max = r.maxRaiseTo(id)
    // Keyed by player, phase, high bet and cap (see ActionPanel), so the amount always starts legal.
    var amount by remember { mutableIntStateOf(min ?: 0) }
    Column {
        if (min != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Stepper("−", enabled = amount > min) { amount = (amount - 1).coerceAtLeast(min); buzz() }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (r.high == 0) "BET" else "RAISE TO", style = MaterialTheme.typography.labelSmall, color = Palette.TextFaint, maxLines = 1)
                    Text("$amount", fontFamily = Cinzel, fontWeight = FontWeight.Black, fontSize = 26.sp, color = Palette.Text, modifier = Modifier.testTag("amount"))
                }
                Stepper("+", enabled = amount < max) { amount = (amount + 1).coerceAtMost(max); buzz() }
                Spacer(Modifier.width(8.dp))
                QuickChip("+5", enabled = amount < max) { amount = (amount + 5).coerceAtMost(max); buzz() }
                Spacer(Modifier.width(6.dp))
                QuickChip("Max", enabled = amount < max) { amount = max; buzz() }
            }
            Spacer(Modifier.height(10.dp))
        } else {
            Text(
                "Bets are capped this round: the poorest player still in can't cover more. Call or fold.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextFaint,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Fold", { buzz(); actions.onFold(id) }, Modifier.weight(0.8f).height(56.dp).testTag("fold"), accent = Palette.TextDim, compact = true)
            if (toCall > 0) {
                SecondaryButton("Call $toCall", { buzz(); actions.onCall(id) }, Modifier.weight(1f).height(56.dp).testTag("call"), compact = true)
            }
            if (min != null) {
                val s = r.seat(id)
                val allIn = s.paid - s.street + amount == s.startChips
                PrimaryButton(
                    when {
                        allIn -> "All in"
                        r.high == 0 -> "Bet $amount"
                        else -> "Raise"
                    },
                    { buzz(); actions.onRaise(id, amount) },
                    Modifier.weight(1.1f).height(56.dp).testTag("raise"),
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun Stepper(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.06f else 0.02f))
            .border(1.dp, if (enabled) Palette.Gold.copy(alpha = 0.5f) else Palette.StrokeSoft, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (label == "+") "More" else "Less" },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 24.sp, color = if (enabled) Palette.Gold else Palette.TextFaint)
    }
}

@Composable
private fun QuickChip(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = if (enabled) 0.05f else 0.02f))
                .border(1.dp, Palette.StrokeSoft, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = if (enabled) Palette.TextDim else Palette.TextFaint)
        }
    }
}

@Composable
private fun NetRevealPanel(game: GameState, r: Round) {
    val firstActor = r.toAct?.let { game.player(it).name }
    Panel(Modifier.fillMaxWidth()) {
        Text(
            if (firstActor != null) "Everyone's face-up card is on the table. $firstActor opens." else "Everyone's face-up card is on the table.",
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.TextDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(18.dp),
        )
    }
}

/** On your own phone while someone else acts: your cards are a press away, and you see who's up. */
@Composable
private fun NetWaitingPanel(game: GameState, r: Round, net: NetTable, peekPreview: Boolean) {
    val actor = r.toAct
    val actorName = actor?.let { game.player(it).name }
    val mine = r.seats[net.viewer]
    val haptics = LocalHapticFeedback.current
    val buzz = { if (game.settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    Panel(Modifier.fillMaxWidth(), borderColor = Palette.StrokeSoft, background = Palette.SurfaceHigh.copy(alpha = 0.9f)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (actor != null) {
                    val p = game.player(actor)
                    PlayerAvatar(p.name, game.players.indexOf(p), size = 28.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (actorName != null) "Waiting for $actorName" else "Waiting…",
                        style = MaterialTheme.typography.titleMedium,
                        color = Palette.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        r.events.lastOrNull()?.let { eventText(game, it) } ?: phaseTitle(r.phase),
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (mine != null) {
                PeekArea(mine, r.limit, preview = peekPreview, buzz = buzz)
            } else {
                Text("You're out of chips: watching the table.", style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
            Spacer(Modifier.height(10.dp))
            // The space your own controls take on your turn, so the table doesn't jump when the turn
            // comes round (and nothing appears where you were just tapping).
            val betting = r.phase == Phase.BET1 || r.phase == Phase.BET2
            Column(
                Modifier.fillMaxWidth().heightIn(min = if (betting) 114.dp else 56.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (net.isHost && actor != null && actor in net.absent) {
                    SecondaryButton(
                        when (r.phase) {
                            Phase.HITS -> "Stay for $actorName"
                            else -> "Fold for $actorName"
                        },
                        { net.onActForAbsent(actor) },
                        Modifier.fillMaxWidth().testTag("act_for_absent"),
                        accent = Palette.Ember,
                    )
                    Text(
                        "$actorName is offline. You can keep the game moving for them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextFaint,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                } else {
                    Text(
                        when {
                            mine == null -> ""
                            mine.folded -> "You folded this round."
                            else -> "Your buttons appear here on your turn."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextFaint,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

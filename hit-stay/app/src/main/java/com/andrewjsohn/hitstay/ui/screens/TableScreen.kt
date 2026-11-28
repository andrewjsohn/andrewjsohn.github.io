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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.andrewjsohn.hitstay.ui.eventText
import com.andrewjsohn.hitstay.ui.phaseTitle
import com.andrewjsohn.hitstay.ui.theme.Cinzel
import com.andrewjsohn.hitstay.ui.theme.Palette
import kotlinx.coroutines.delay

class TableActions(
    val onStart: () -> Unit = {},
    val onFold: (Int) -> Unit = {},
    val onCall: (Int) -> Unit = {},
    val onRaise: (Int, Int) -> Unit = { _, _ -> },
    val onHit: (Int) -> Unit = {},
    val onStay: (Int) -> Unit = {},
)

/**
 * The shared table. [revealing] is the moment everyone's chosen card flips face-up, before the
 * first round of betting. [peekPreview] shows the actor's private hand (screenshots only).
 */
@Composable
fun TableScreen(
    game: GameState,
    revealing: Boolean,
    actions: TableActions,
    peekPreview: Boolean = false,
) {
    val r = game.round ?: return
    val listState = rememberLazyListState()
    val seats = r.order
    // Keep whoever is acting in view.
    LaunchedEffect(r.toAct) {
        val i = seats.indexOf(r.toAct)
        if (i >= 0) listState.animateScrollToItem(i)
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TableHeader(game, r, revealing)
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(seats, key = { it }) { id ->
                SeatRow(game, r, r.seat(id), revealing = revealing, modifier = Modifier.animateItem())
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp)) {
            if (revealing) {
                RevealPanel(game, r, actions.onStart)
            } else {
                ActionPanel(game, r, actions, peekPreview)
            }
        }
    }
}

@Composable
private fun TableHeader(game: GameState, r: Round, revealing: Boolean) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Eyebrow("Round ${r.number} · base bet ${r.baseBet}")
            Spacer(Modifier.height(4.dp))
            AnimatedContent(
                targetState = if (revealing) "Cards revealed" else phaseTitle(r.phase),
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "phase",
            ) { t -> Text(t, style = MaterialTheme.typography.headlineSmall, color = Palette.Text, maxLines = 1) }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChipIcon(size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Text("Pot ", style = MaterialTheme.typography.titleSmall, color = Palette.TextDim)
                Text("${r.pot}", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Palette.GoldBright, modifier = Modifier.testTag("pot"))
                if (r.inPlay.size > 1) {
                    Spacer(Modifier.width(12.dp))
                    Text("Cap ${r.cap}", style = MaterialTheme.typography.labelMedium, color = Palette.TextFaint)
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LimitDie(r.limit, size = 60.dp)
            Text("LIMIT", style = MaterialTheme.typography.labelSmall, color = Palette.Gold)
        }
    }
}

@Composable
private fun SeatRow(game: GameState, r: Round, seat: SeatState, revealing: Boolean, modifier: Modifier = Modifier) {
    val p = game.player(seat.id)
    val idx = game.players.indexOf(p)
    val acting = !revealing && r.toAct == seat.id
    val shape = RoundedCornerShape(18.dp)
    // On the reveal screen the chosen cards start face-down and flip together.
    var flipped by remember(r.number, revealing) { mutableStateOf(!revealing) }
    LaunchedEffect(r.number, revealing) {
        if (revealing) {
            delay(350L + r.order.indexOf(seat.id) * 160L)
            flipped = true
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (acting) Palette.Gold.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.035f))
            .border(if (acting) 1.5.dp else 1.dp, if (acting) Palette.Gold.copy(alpha = 0.8f) else Palette.StrokeSoft, shape)
            .graphicsLayer { alpha = if (seat.folded) 0.55f else 1f }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("seat_${seat.id}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                PlayerAvatar(p.name, idx, size = 34.dp)
                if (seat.id == r.first) FirstMarker(Modifier.align(Alignment.BottomEnd).padding(start = 22.dp, top = 20.dp), size = 16.dp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChipIcon(size = 12.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("${seat.chipsLeft} left", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
            }
            when {
                seat.folded -> Tag("Folded", Palette.TextFaint)
                seat.allIn -> Tag("All in", Palette.Ember, filled = true)
                r.phase == Phase.HITS && seat.stayed -> Tag("Stayed", Palette.Mint)
                acting -> Tag("To act", Palette.Gold, filled = true)
            }
            if (!seat.folded && (r.phase == Phase.BET1 || r.phase == Phase.BET2) && seat.street > 0) {
                Spacer(Modifier.width(6.dp))
                BetPill(seat.street)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val hand = seat.hand
                hand.dealt.forEachIndexed { i, v ->
                    Box(Modifier.width(34.dp)) {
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
                    Box(Modifier.padding(horizontal = 2.dp).width(1.dp).height(40.dp).background(Palette.StrokeSoft))
                }
                hand.hits.forEach { v -> NumberCard(v, Modifier.width(34.dp)) }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("SHOWING", style = MaterialTheme.typography.labelSmall, color = Palette.TextFaint)
                Text(
                    if (flipped || seat.hand.revealIndex == null) "${seat.hand.visible.sum()}" else "–",
                    fontFamily = Cinzel,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = Palette.Text,
                )
            }
        }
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
                    val last = r.events.lastOrNull()
                    Text(
                        last?.let { eventText(game, it) } ?: "Pass the phone to ${p.name}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // Keyed by player so a held peek never carries over to the next person.
            androidx.compose.runtime.key(id) { PeekArea(seat, r.limit, preview = peekPreview, buzz = buzz) }
            Spacer(Modifier.height(10.dp))
            when (r.phase) {
                Phase.HITS -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Stay", { buzz(); actions.onStay(id) }, Modifier.weight(1f).testTag("stay"))
                    PrimaryButton("Hit", { buzz(); actions.onHit(id) }, Modifier.weight(1f).testTag("hit"))
                }
                else -> androidx.compose.runtime.key(id, r.phase, r.high) { BettingControls(r, id, actions, buzz) }
            }
        }
    }
}

/** Press and hold to see your own hidden cards; they disappear as soon as you let go. */
@Composable
private fun PeekArea(seat: SeatState, limit: Int, preview: Boolean, buzz: () -> Unit) {
    var holding by remember { mutableStateOf(preview) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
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
            .semantics { role = Role.Button; contentDescription = "Press and hold to see your cards" }
            .testTag("peek"),
        contentAlignment = Alignment.Center,
    ) {
        if (holding) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    seat.hand.cards.forEachIndexed { i, v ->
                        val hidden = i < seat.hand.dealt.size && i != seat.hand.revealIndex
                        Box(Modifier.width(40.dp)) {
                            NumberCard(v, Modifier.fillMaxWidth())
                            if (hidden) {
                                Text(
                                    "HIDDEN",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
                                    color = Palette.Ink,
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                val total = seat.hand.total
                val over = total > limit
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (over) "OVER" else "TOTAL", style = MaterialTheme.typography.labelSmall, color = if (over) Palette.Ember else Palette.TextFaint)
                    Text("$total / $limit", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = if (over) Palette.Ember else Palette.GoldBright)
                }
            }
        } else {
            Text("Hold here to peek at your cards", style = MaterialTheme.typography.labelLarge, color = Palette.Gold)
        }
    }
}

@Composable
private fun BettingControls(r: Round, id: Int, actions: TableActions, buzz: () -> Unit) {
    val toCall = r.toCall(id)
    val min = r.minRaiseTo(id)
    val max = r.maxRaiseTo(id)
    var amount by remember { mutableIntStateOf(min ?: 0) }
    Column {
        if (min != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Stepper("−", enabled = amount > min) { amount = (amount - 1).coerceAtLeast(min); buzz() }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (r.high == 0) "BET" else "RAISE TO", style = MaterialTheme.typography.labelSmall, color = Palette.TextFaint)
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
                "Betting is capped at ${r.cap} chips this round (the poorest player still in). You can call or fold.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextFaint,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Fold", { buzz(); actions.onFold(id) }, Modifier.weight(0.8f).testTag("fold"), accent = Palette.TextDim)
            if (toCall > 0) {
                SecondaryButton("Call $toCall", { buzz(); actions.onCall(id) }, Modifier.weight(1f).testTag("call"))
            }
            if (min != null) {
                val allIn = amount == max && r.seat(id).paid - r.seat(id).street + amount == r.seat(id).startChips
                PrimaryButton(
                    when {
                        allIn -> "All in"
                        r.high == 0 -> "Bet $amount"
                        else -> "Raise"
                    },
                    { buzz(); actions.onRaise(id, amount) },
                    Modifier.weight(1.1f).testTag("raise"),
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
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = if (enabled) 0.05f else 0.02f))
            .border(1.dp, Palette.StrokeSoft, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = if (enabled) Palette.TextDim else Palette.TextFaint)
    }
}

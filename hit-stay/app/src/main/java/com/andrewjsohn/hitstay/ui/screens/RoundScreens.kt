package com.andrewjsohn.hitstay.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.hitstay.game.EndReason
import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.LIMIT_FACES
import com.andrewjsohn.hitstay.ui.chips
import com.andrewjsohn.hitstay.ui.components.CardBack
import com.andrewjsohn.hitstay.ui.components.CardHighlight
import com.andrewjsohn.hitstay.ui.components.ChipIcon
import com.andrewjsohn.hitstay.ui.components.CrownIcon
import com.andrewjsohn.hitstay.ui.components.Eyebrow
import com.andrewjsohn.hitstay.ui.components.FirstMarker
import com.andrewjsohn.hitstay.ui.components.LimitDie
import com.andrewjsohn.hitstay.ui.components.NumberCard
import com.andrewjsohn.hitstay.ui.components.OrnamentDivider
import com.andrewjsohn.hitstay.ui.components.Panel
import com.andrewjsohn.hitstay.ui.components.PlayerAvatar
import com.andrewjsohn.hitstay.ui.components.PrimaryButton
import com.andrewjsohn.hitstay.ui.components.SecondaryButton
import com.andrewjsohn.hitstay.ui.components.Tag
import com.andrewjsohn.hitstay.ui.ordinal
import com.andrewjsohn.hitstay.ui.theme.Cinzel
import com.andrewjsohn.hitstay.ui.theme.Palette
import kotlinx.coroutines.delay

@Composable
fun rememberEntrance(key: Any?, delay: Int = 0): Float {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(1f, tween(500, delay, FastOutSlowInEasing)) }
    return a.value
}

private fun Modifier.rise(t: Float) = graphicsLayer {
    alpha = t
    translationY = (1f - t) * 24.dp.toPx()
}

/** Before a round ([rolled] = false) and right after the die is rolled ([rolled] = true). */
@Composable
fun RoundIntroScreen(
    game: GameState,
    rolled: Boolean,
    onRoll: () -> Unit,
    onDeal: () -> Unit,
    animateRoll: Boolean = true,
    /** Multi-device play: shown instead of the buttons on phones that don't run the table. */
    waitingText: String? = null,
) {
    val number = if (rolled) game.round!!.number else game.roundsPlayed + 1
    val first = if (rolled) game.round!!.first else game.nextFirst
    val base = if (rolled) game.round!!.baseBet else minOf(game.settings.baseBetFor(number), game.alive.minOf { game.chips.getValue(it) })
    val enter = rememberEntrance(number)
    val haptics = LocalHapticFeedback.current

    // Die roll: tumble through faces, then land on the limit.
    var shown by remember(number, rolled) { mutableStateOf<Int?>(if (rolled && !animateRoll) game.round!!.limit else null) }
    var landed by remember(number, rolled) { mutableStateOf(rolled && !animateRoll) }
    val spin = remember(number, rolled) { Animatable(0f) }
    LaunchedEffect(number, rolled) {
        if (rolled && animateRoll) {
            val faces = LIMIT_FACES.toList()
            var wait = 40L
            repeat(14) { k ->
                shown = faces[(k * 5 + number) % faces.size]
                spin.snapTo((k % 2) * 18f - 9f)
                delay(wait)
                wait += 12
            }
            spin.animateTo(0f, tween(180))
            shown = game.round!!.limit
            landed = true
            if (game.settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.height(24.dp))
            Eyebrow("Hit, Stay · ${game.alive.size} players left", Modifier.rise(enter))
            Spacer(Modifier.height(10.dp))
            Text("ROUND $number", style = MaterialTheme.typography.displayMedium.copy(brush = Palette.GoldGradient), modifier = Modifier.rise(enter))
            Spacer(Modifier.height(14.dp))
            OrnamentDivider(Modifier.width(200.dp))
            Spacer(Modifier.height(22.dp))

            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(150.dp)) {
                val glow = rememberInfiniteTransition(label = "glow").animateFloat(0.3f, 0.8f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "g")
                GlowDisc(Palette.Crimson, 0.35f) { glow.value }
                LimitDie(shown, size = 112.dp, modifier = Modifier.graphicsLayer { rotationZ = spin.value })
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    !rolled -> "The limit is set by an eight-sided die (5 to 12)."
                    landed -> "Limit ${game.round!!.limit}. Get close without going over."
                    else -> "Rolling…"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (landed) Palette.Text else Palette.TextDim,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    val fp = game.player(first)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FirstMarker(size = 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("${fp.name} is the first player", style = MaterialTheme.typography.titleSmall, color = Palette.Text)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChipIcon(size = 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Base bet: ${chips(base)} each", style = MaterialTheme.typography.titleSmall, color = Palette.Text)
                            Text("Rises by 1 after every ${game.settings.raiseBaseEvery} rounds", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    ChipStrip(game)
                }
            }
            Spacer(Modifier.height(20.dp))
        }
        if (waitingText != null) {
            WaitingNote(if (rolled && !landed) "Rolling…" else waitingText, Modifier.padding(bottom = 16.dp))
        } else if (!rolled) {
            PrimaryButton("Roll the die", onRoll, Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag("roll"))
        } else {
            PrimaryButton("Deal the cards", onDeal, Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag("deal"), enabled = landed)
        }
    }
}

@Composable
private fun ChipStrip(game: GameState) {
    val alive = game.alive
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        alive.sortedByDescending { game.chips.getValue(it) }.forEach { id ->
            val p = game.player(id)
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerAvatar(p.name, game.players.indexOf(p), size = 24.dp)
                Spacer(Modifier.width(10.dp))
                Text(p.name, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                ChipIcon(size = 14.dp)
                Spacer(Modifier.width(6.dp))
                Text("${game.chips.getValue(id)}", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Palette.Text)
            }
        }
    }
}

/** Privacy curtain before a player privately chooses their face-up card. */
@Composable
fun PassScreen(game: GameState, id: Int, onReady: () -> Unit) {
    val p = game.player(id)
    val idx = game.players.indexOf(p)
    val enter = rememberEntrance(id to game.round?.number)
    val glow = rememberInfiniteTransition(label = "pulse").animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "g")
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.rise(enter)) {
                GlowDisc(Palette.player(idx), 0.35f) { glow.value }
                PlayerAvatar(p.name, idx, size = 96.dp)
            }
            Spacer(Modifier.height(24.dp))
            Eyebrow("Pass the phone to", Modifier.rise(enter), color = Palette.TextDim)
            Spacer(Modifier.height(8.dp))
            Text(p.name, style = MaterialTheme.typography.displayMedium, color = Palette.Text, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.rise(enter))
            Spacer(Modifier.height(18.dp))
            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                        repeat(3) { CardBack(Modifier.width(30.dp)) }
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        "Everyone else, look away. You'll see your three cards and pick the one to show the table.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.TextDim,
                    )
                }
            }
        }
        PrimaryButton("I'm ready", onReady, Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag("ready"))
    }
}

/** A player privately chooses which of their three cards everyone will see. */
@Composable
fun ChooseScreen(game: GameState, id: Int, onChoose: (Int) -> Unit, initialSelection: Int? = null) {
    val r = game.round ?: return
    val p = game.player(id)
    val hand = r.seat(id).hand
    var selected by rememberSaveable(id, r.number) { mutableStateOf(initialSelection) }
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Round ${r.number} · ${p.name}")
                Spacer(Modifier.height(4.dp))
                Text("Choose a card to show", style = MaterialTheme.typography.headlineSmall, color = Palette.Text)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LimitDie(r.limit, size = 52.dp)
                Text("LIMIT", style = MaterialTheme.typography.labelSmall, color = Palette.Gold)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
              val cardW = minOf(108.dp, (maxWidth - 28.dp) / 3)
              Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                hand.dealt.forEachIndexed { i, v ->
                    Box(
                        Modifier
                            .width(cardW)
                            .clickable(remember { MutableInteractionSource() }, indication = null) {
                                selected = i
                                if (game.settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            .semantics { role = Role.RadioButton; this.selected = selected == i }
                            .testTag("card_$i"),
                    ) {
                        CardHighlight(active = selected == i, lift = 14.dp) { NumberCard(v, Modifier.fillMaxWidth()) }
                    }
                }
              }
            }
            Spacer(Modifier.height(28.dp))
            Text(
                "Your three cards total ${hand.total}. The card you pick goes face-up for everyone; the other two stay secret until the showdown.",
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim,
                textAlign = TextAlign.Center,
            )
        }
        PrimaryButton(
            if (selected == null) "Tap a card" else "Show the ${hand.dealt[selected!!].let { com.andrewjsohn.hitstay.ui.components.cardLabel(it) }}",
            { selected?.let(onChoose) },
            Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag("show_card"),
            enabled = selected != null,
        )
    }
}

/** The round's outcome: hands shown, pot awarded, eliminations. */
@Composable
fun ResultScreen(game: GameState, onContinue: () -> Unit, waitingText: String? = null) {
    val r = game.round ?: return
    val res = r.result ?: return
    val names = { ids: List<Int> -> ids.joinToString(" & ") { game.player(it).name } }
    val title = when {
        res.reason == EndReason.ALL_OVER -> "Everyone went over"
        res.winners.size > 1 -> "Split pot"
        else -> "${names(res.winners)} wins"
    }
    val subtitle = when (res.reason) {
        EndReason.FOLDS -> "Everyone else folded. ${names(res.winners)} takes ${chips(res.pot)} without showing."
        EndReason.ALL_OVER -> "Nobody stayed at or under ${r.limit}, so the ${chips(res.pot)} are shared."
        EndReason.SHOWDOWN -> if (res.winners.size > 1) "${names(res.winners)} tie and share ${chips(res.pot)}." else {
            val w = r.seat(res.winners.single()).hand
            val tieOnTotal = r.inPlay.count { id -> r.seat(id).hand.total == w.total } > 1
            "${w.total} against a limit of ${r.limit}" + (if (tieOnTotal) ", winning the tie with more cards" else "") + ". Takes ${chips(res.pot)}."
        }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Round ${r.number} · " + if (res.reason == EndReason.FOLDS) "result" else "showdown")
                Spacer(Modifier.height(4.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, color = Palette.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LimitDie(r.limit, size = 56.dp)
                Text("LIMIT", style = MaterialTheme.typography.labelSmall, color = Palette.Gold)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(14.dp))
            res.eliminated.forEach { id ->
                Spacer(Modifier.height(4.dp))
                Panel(Modifier.fillMaxWidth(), borderColor = Palette.Crimson.copy(alpha = 0.5f), background = Palette.Crimson.copy(alpha = 0.1f)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlayerAvatar(game.player(id).name, game.players.indexOf(game.player(id)), size = 28.dp)
                        Spacer(Modifier.width(10.dp))
                        // Places are decided by the order players run out: this group shares the worst place left.
                        val place = game.players.size - game.eliminated.sumOf { it.size } + 1
                        Text(
                            "${game.player(id).name} is out of chips and finishes ${ordinal(place)}" + if (res.eliminated.size > 1) " (shared)." else ".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.Text,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            r.order.forEachIndexed { i, id -> ResultRow(game, id, i) }
            Spacer(Modifier.height(12.dp))
        }
        if (waitingText != null) {
            WaitingNote(waitingText, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp))
        } else {
            PrimaryButton(
                if (game.isOver) "Final standings" else "Next round",
                onContinue,
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp).testTag("continue"),
            )
        }
    }
}

@Composable
private fun ResultRow(game: GameState, id: Int, index: Int) {
    val r = game.round!!
    val res = r.result!!
    val seat = r.seat(id)
    val p = game.player(id)
    val shown = id in res.shown
    val won = id in res.winners
    val change = game.chips.getValue(id) - seat.startChips
    val over = shown && seat.hand.total > r.limit
    val enter = rememberEntrance(r.number to id, delay = index * 120)
    var flipped by remember(r.number, id) { mutableIntStateOf(0) }
    LaunchedEffect(r.number, id) { delay(200L + index * 150L); flipped = 1 }
    Panel(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).rise(enter),
        borderColor = if (won) Palette.Gold.copy(alpha = 0.7f) else Palette.StrokeSoft,
        background = if (won) Palette.Gold.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.035f),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerAvatar(p.name, game.players.indexOf(p), size = 30.dp)
                Spacer(Modifier.width(10.dp))
                Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                when {
                    id in res.eliminated -> Tag("Out", Palette.Crimson, filled = true)
                    won -> Tag(if (res.winners.size > 1) "Split" else "Wins", Palette.Gold, filled = true)
                    seat.folded -> Tag("Folded", Palette.TextFaint)
                    over -> Tag("Over", Palette.Ember)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    (if (change > 0) "+" else if (change < 0) "−" else "±") + "${kotlin.math.abs(change)}",
                    fontFamily = Cinzel,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = when {
                        change > 0 -> Palette.Mint
                        change < 0 -> Palette.Ember
                        else -> Palette.TextDim
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BoxWithConstraints(Modifier.weight(1f)) {
                  // Every card stays visible: overlap them when a long hand would not fit.
                  val n = seat.hand.size
                  val gap = if (n > 1) ((maxWidth - 36.dp * n) / (n - 1)).coerceIn((-24).dp, 5.dp) else 5.dp
                  Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    seat.hand.cards.forEachIndexed { i, v ->
                        val public = i >= seat.hand.dealt.size || i == seat.hand.revealIndex
                        Box(Modifier.width(36.dp)) {
                            if (public || (shown && flipped == 1)) NumberCard(v, Modifier.fillMaxWidth(), dimmed = seat.folded)
                            else CardBack(Modifier.fillMaxWidth(), dimmed = seat.folded)
                        }
                    }
                  }
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (shown) "TOTAL" else "CHIPS", style = MaterialTheme.typography.labelSmall, color = Palette.TextFaint)
                    Text(
                        if (shown) com.andrewjsohn.hitstay.ui.components.cardLabel(seat.hand.total) else "${game.chips.getValue(id)}",
                        fontFamily = Cinzel,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = if (over) Palette.Ember else if (won) Palette.GoldBright else Palette.Text,
                    )
                }
            }
            if (shown) {
                Text("${seat.hand.size} cards · now ${chips(game.chips.getValue(id))}", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

/** A soft radial glow whose strength is read in the draw phase only (no recomposition per frame). */
@Composable
private fun GlowDisc(color: Color, maxAlpha: Float, size: androidx.compose.ui.unit.Dp = 150.dp, strength: () -> Float) {
    Box(
        Modifier.size(size).drawBehind {
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = maxAlpha * strength()), Color.Transparent), center = center, radius = this.size.minDimension / 2))
        },
    )
}

/** Final standings. */
@Composable
fun GameOverScreen(
    game: GameState,
    onPlayAgain: () -> Unit,
    onHome: () -> Unit,
    /** Multi-device play: only the host can start a rematch. */
    waitingText: String? = null,
    homeLabel: String = "Main menu",
) {
    val standings = game.standings
    val champ = standings.first().single()
    val outRound = game.history.flatMap { r -> r.result!!.eliminated.map { it to r.number } }.toMap()
    val glow = rememberInfiniteTransition(label = "shine").animateFloat(0.4f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse), label = "g")
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(28.dp))
            Eyebrow("Hit, Stay · final")
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                GlowDisc(Palette.Gold, 0.28f, size = 140.dp) { glow.value }
                CrownIcon(Modifier.size(72.dp))
            }
            Text(game.player(champ).name, style = MaterialTheme.typography.displaySmall.copy(brush = Palette.GoldGradient), textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                "is the last player standing with all ${chips(game.chips.getValue(champ))} after ${game.roundsPlayed} round${if (game.roundsPlayed == 1) "" else "s"}",
                style = MaterialTheme.typography.bodyLarge,
                color = Palette.TextDim,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            OrnamentDivider(Modifier.width(220.dp))
            Spacer(Modifier.height(20.dp))
            var place = 1
            standings.forEach { group ->
                group.forEach { id ->
                    val p = game.player(id)
                    val top = place == 1
                    Panel(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        borderColor = if (top) Palette.Gold.copy(alpha = 0.6f) else Palette.StrokeSoft,
                        background = if (top) Palette.Gold.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.035f),
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text((if (group.size > 1) "=" else "") + "$place", fontFamily = Cinzel, fontWeight = FontWeight.Black, fontSize = 22.sp, color = if (top) Palette.Gold else Palette.TextFaint, modifier = Modifier.width(34.dp))
                            PlayerAvatar(p.name, game.players.indexOf(p), size = 34.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    outRound[id]?.let { "Out in round $it" } ?: chips(game.chips.getValue(id)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Palette.TextFaint,
                                )
                            }
                        }
                    }
                }
                place += group.size
            }
            Spacer(Modifier.height(20.dp))
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp)) {
            if (waitingText != null) WaitingNote(waitingText) else PrimaryButton("Play again", onPlayAgain, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            SecondaryButton(homeLabel, onHome, Modifier.fillMaxWidth(), accent = Palette.TextDim)
        }
    }
}

/** A calm placeholder where a button would be, for players waiting on someone else. */
@Composable
fun WaitingNote(text: String, modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "wait").animateFloat(0.35f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "w")
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(Color.White.copy(alpha = 0.03f), androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp)
            .testTag("waiting"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(8.dp).drawBehind { drawCircle(Palette.Gold.copy(alpha = pulse.value)) })
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, color = Palette.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

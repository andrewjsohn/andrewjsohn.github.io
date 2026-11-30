package com.andrewjsohn.memorypoker.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.memorypoker.game.GRID_COLUMNS
import com.andrewjsohn.memorypoker.game.GRID_SIZE
import com.andrewjsohn.memorypoker.game.GameMode
import com.andrewjsohn.memorypoker.game.GameState
import com.andrewjsohn.memorypoker.game.RoundOutcome
import com.andrewjsohn.memorypoker.game.RoundState
import com.andrewjsohn.memorypoker.game.slotLetter
import com.andrewjsohn.memorypoker.poker.Card
import com.andrewjsohn.memorypoker.poker.HandValue
import com.andrewjsohn.memorypoker.poker.PickSolver
import com.andrewjsohn.memorypoker.poker.Rank
import com.andrewjsohn.memorypoker.poker.decidingIndex
import com.andrewjsohn.memorypoker.poker.madeRanks
import com.andrewjsohn.memorypoker.ui.components.CardBack
import com.andrewjsohn.memorypoker.ui.components.CardFace
import com.andrewjsohn.memorypoker.ui.components.CardHighlight
import com.andrewjsohn.memorypoker.ui.components.Eyebrow
import com.andrewjsohn.memorypoker.ui.components.FlipCard
import com.andrewjsohn.memorypoker.ui.components.Panel
import com.andrewjsohn.memorypoker.ui.components.PlayerAvatar
import com.andrewjsohn.memorypoker.ui.components.PlayerDot
import com.andrewjsohn.memorypoker.ui.components.PrimaryButton
import com.andrewjsohn.memorypoker.ui.components.SecondaryButton
import com.andrewjsohn.memorypoker.ui.components.Tag
import com.andrewjsohn.memorypoker.ui.ordinal
import com.andrewjsohn.memorypoker.ui.roundLabel
import com.andrewjsohn.memorypoker.ui.theme.Cinzel
import com.andrewjsohn.memorypoker.ui.theme.Palette
import com.andrewjsohn.memorypoker.ui.titleAndDetail
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ShowdownScreen(
    game: GameState,
    round: RoundState,
    outcome: RoundOutcome,
    onContinue: () -> Unit,
    initiallyShowBest: Boolean = false,
    initiallyShowBoard: Boolean = false,
) {
    val solver = remember(round.deal) { PickSolver(round.deal.grid, round.deal.shared) }
    var showBest by rememberSaveable(game.dealsMade) { mutableStateOf(initiallyShowBest) }
    var showBoard by rememberSaveable(game.dealsMade) { mutableStateOf(initiallyShowBoard) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val solo = game.mode == GameMode.SOLO
    val replay = outcome.isTopTie && (game.mode == GameMode.LADDER || (game.mode == GameMode.SHOWDOWN && game.settings.replayTies))
    val names = { ids: List<Int> -> ids.joinToString(" & ") { game.player(it).name } }
    // When the winner and the runner-up made the same kind of hand, the first card that separates them.
    val deciding: Int? = remember(outcome) {
        if (outcome.standings.size < 2) null
        else outcome.hands.getValue(outcome.topGroup.first()).decidingIndex(outcome.hands.getValue(outcome.standings[1].first()))
    }
    val winnerHand = outcome.hands.getValue(outcome.topGroup.first())

    val headline = when {
        solo -> {
            val v = outcome.hands.values.single()
            if (v.ties(solver.best)) "Perfect recall" else "Round complete"
        }
        replay -> "Dead heat"
        outcome.isTopTie -> "Split round"
        game.mode == GameMode.LADDER -> "${names(outcome.topGroup)} wins the duel"
        else -> "${names(outcome.topGroup)} wins"
    }
    val subline = when {
        solo -> {
            val v = outcome.hands.values.single()
            val place = solver.placementOf(v)
            if (place == 1) "You found the best possible hand." else "Your pick ranks ${ordinal(place)} of ${solver.outcomes.size} possible pairs."
        }
        replay -> "Identical hands at the top. ${names(outcome.topGroup)} replay with new cards."
        outcome.isTopTie -> "${names(outcome.topGroup)} share the round."
        else -> {
            val w = outcome.hands.getValue(outcome.topGroup.single())
            val kicker = deciding?.let { i -> if (i >= w.category.madeRanks) Rank.ofValue(w.tiebreak[i]) else null }
            if (kicker != null) "${w.description}, won on the ${kicker.singular.lowercase()} kicker" else w.description
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
            Eyebrow(roundLabel(game, round))
            Spacer(Modifier.height(6.dp))
            Text(headline, style = MaterialTheme.typography.headlineMedium, color = Palette.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(subline, style = MaterialTheme.typography.bodyMedium, color = if (replay) Palette.Ember else Palette.TextDim)
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(14.dp))
            SharedStrip(round.deal.shared)
            Spacer(Modifier.height(14.dp))
            var rank = 1
            outcome.standings.forEachIndexed { gi, group ->
                group.forEach { id ->
                    ResultCard(
                        game = game,
                        round = round,
                        playerId = id,
                        hand = outcome.hands.getValue(id),
                        place = rank,
                        tied = group.size > 1,
                        isWinner = !solo && gi == 0 && !replay,
                        solver = solver,
                        decidingRank = deciding?.let { i ->
                            val h = outcome.hands.getValue(id)
                            // Light up the deciding kicker for every hand that matched the winner up to it.
                            if (h.category == winnerHand.category && h.tiebreak.take(i) == winnerHand.tiebreak.take(i)) h.tiebreak.getOrNull(i) else null
                        },
                        showPlacement = solo || showBest,
                        enterDelay = (rank - 1) * 180,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                rank += group.size
            }
            AnimatedVisibility(showBest, enter = fadeIn(tween(250)) + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    BestHandPanel(game, round, outcome, solver)
                    Spacer(Modifier.height(12.dp))
                }
            }
            AnimatedVisibility(showBoard, enter = fadeIn(tween(250)) + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    BoardReveal(game, round, solver)
                    Spacer(Modifier.height(12.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    "Best hand",
                    active = showBest,
                    onClick = {
                        showBest = !showBest
                        if (showBest) scope.launch { delay(280); scroll.animateScrollTo(scroll.maxValue) }
                    },
                    modifier = Modifier.weight(1f).testTag("best_hand_button"),
                )
                SecondaryButton(
                    "Full board",
                    active = showBoard,
                    onClick = {
                        showBoard = !showBoard
                        if (showBoard) scope.launch { delay(280); scroll.animateScrollTo(scroll.maxValue) }
                    },
                    modifier = Modifier.weight(1f).testTag("board_button"),
                    accent = Palette.TextDim,
                )
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(continueLabel(game, round, outcome, replay), onContinue, Modifier.fillMaxWidth().testTag("continue"))
        }
    }
}

private fun continueLabel(game: GameState, round: RoundState, outcome: RoundOutcome, replay: Boolean): String = when (game.mode) {
    GameMode.SOLO -> if (game.roundsCompleted + 1 >= game.settings.rounds) "See results" else "Next round"
    GameMode.SHOWDOWN -> when {
        replay -> "Play tiebreak"
        game.roundsCompleted + 1 >= game.settings.rounds -> "Final results"
        else -> "Next round"
    }
    GameMode.LADDER -> "Update the ladder"
}

@Composable
private fun SharedStrip(shared: List<Card>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Eyebrow("Shared", color = Palette.TextFaint, modifier = Modifier.width(70.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            shared.forEach { CardFace(it, Modifier.width(40.dp)) }
        }
    }
}

@Composable
private fun ResultCard(
    game: GameState,
    round: RoundState,
    playerId: Int,
    hand: HandValue,
    place: Int,
    tied: Boolean,
    isWinner: Boolean,
    solver: PickSolver,
    showPlacement: Boolean,
    enterDelay: Int,
    decidingRank: Int? = null,
) {
    val p = game.player(playerId)
    val idx = game.players.indexOf(p)
    val pick = round.picks.getValue(playerId)
    val picked = pick.slots.associateBy { round.deal.grid[it] }
    val isNut = hand.ties(solver.best)
    val solo = game.mode == GameMode.SOLO
    val enter = rememberEntrance(playerId to round.deal, delay = enterDelay)
    val (title, detail) = hand.titleAndDetail()
    Panel(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = enter
                translationY = (1f - enter) * 24.dp.toPx()
            },
        borderColor = if (isWinner || (solo && isNut)) Palette.Gold.copy(alpha = 0.7f) else Palette.StrokeSoft,
        background = if (isWinner || (solo && isNut)) Palette.Gold.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.035f),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (game.mode != GameMode.SOLO) {
                    Text(
                        (if (tied) "=" else "") + "$place",
                        fontFamily = Cinzel,
                        fontWeight = FontWeight.Black,
                        fontSize = 20.sp,
                        color = if (place == 1) Palette.Gold else Palette.TextFaint,
                        modifier = Modifier.width(30.dp),
                    )
                }
                PlayerAvatar(p.name, idx, size = 30.dp)
                Spacer(Modifier.width(10.dp))
                Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (isWinner && game.mode != GameMode.SOLO) Tag(if (tied) "Shared" else "Winner", Palette.Gold, Modifier.padding(start = 6.dp), filled = true)
                if (game.mode == GameMode.SOLO && isNut) Tag("Perfect", Palette.Gold, Modifier.padding(start = 6.dp), filled = true)
            }
            Spacer(Modifier.height(14.dp))
            HandRow(hand, picked, revealDelay = enterDelay + 250, extraKeyRank = decidingRank)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = if (isWinner || isNut) Palette.GoldBright else Palette.Text)
                if (detail != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                buildAnnotatedString {
                    append("Picked ")
                    append(pick.slots.joinToString(" + ") { slotLetter(it) })
                    if (pick.autoFilled > 0) {
                        withStyle(SpanStyle(color = Palette.Ember)) {
                            append(" · time ran out, ${if (pick.autoFilled == 1) "1 card" else "both cards"} random")
                        }
                    }
                    if (showPlacement) {
                        append(" · ")
                        val pl = solver.placementOf(hand)
                        append(if (pl == 1) "best possible" else "${ordinal(pl)} of ${solver.outcomes.size}")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextFaint,
            )
        }
    }
}

/** The five cards of a hand: made-hand cards bright, kickers dimmed, grid picks tagged with their letter. */
@Composable
private fun HandRow(hand: HandValue, picked: Map<Card, Int>, revealDelay: Int, extraKeyRank: Int? = null) {
    var revealed by remember(hand) { mutableStateOf(false) }
    LaunchedEffect(hand) {
        delay(revealDelay.toLong())
        revealed = true
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 6.dp
        val w = minOf((maxWidth - gap * 4) / 5, 58.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.padding(top = 8.dp)) {
            hand.cards.forEachIndexed { i, card ->
                val slot = picked[card]
                val key = card in hand.keyCards || card.rank.value == extraKeyRank
                Box(Modifier.width(w)) {
                    FlipCard(
                        faceUp = revealed || slot == null,
                        delayMillis = i * 70,
                        front = { CardFace(card, Modifier.fillMaxWidth(), dimmed = !key) },
                        back = { CardBack(Modifier.fillMaxWidth(), letter = slot?.let { slotLetter(it) }) },
                    )
                    if (slot != null) {
                        Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .offset(y = (-10).dp)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Palette.Ink)
                                .border(1.dp, Palette.Gold, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                slotLetter(slot),
                                style = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 12.sp, color = Palette.Gold),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BestHandPanel(game: GameState, round: RoundState, outcome: RoundOutcome, solver: PickSolver) {
    val best = solver.best
    val pairs = solver.bestPicks.map { it.slots }
    val first = pairs.first()
    val picked = mapOf(round.deal.grid[first.first] to first.first, round.deal.grid[first.second] to first.second)
    val finders = outcome.hands.filter { (_, v) -> v.ties(best) }.keys.toList()
    val (title, detail) = best.titleAndDetail()
    Panel(
        Modifier.fillMaxWidth().testTag("best_hand_panel"),
        borderColor = Palette.Gold.copy(alpha = 0.55f),
        background = Palette.Gold.copy(alpha = 0.05f),
    ) {
        Column(Modifier.padding(16.dp)) {
            Eyebrow("Best possible hand")
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(title, style = MaterialTheme.typography.headlineSmall.copy(brush = Palette.GoldGradient))
                if (detail != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            HandRow(best, picked, revealDelay = 150)
            Spacer(Modifier.height(12.dp))
            val pairText = pairs.take(4).joinToString("  or  ") { "${slotLetter(it.first)} + ${slotLetter(it.second)}" } +
                if (pairs.size > 4) "  (+${pairs.size - 4} more)" else ""
            Text("Pick $pairText", style = MaterialTheme.typography.titleSmall, color = Palette.Text)
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    game.mode == GameMode.SOLO -> if (finders.isEmpty()) "You missed it this time." else "You found it."
                    finders.isEmpty() -> "Nobody found it this time."
                    finders.size == outcome.hands.size -> "Everyone found it."
                    else -> "Found by " + finders.joinToString(", ") { game.player(it).name } + "."
                },
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextDim,
            )
        }
    }
}

/** The whole board face-up, with each player's markers and the best pair outlined. */
@Composable
private fun BoardReveal(game: GameState, round: RoundState, solver: PickSolver) {
    val bestSlots = solver.bestPicks.flatMap { listOf(it.slots.first, it.slots.second) }.toSet()
    Panel(Modifier.fillMaxWidth().testTag("board_panel")) {
        Column(Modifier.padding(16.dp)) {
            Eyebrow("The board", color = Palette.TextDim)
            Spacer(Modifier.height(4.dp))
            Text("Gold outline = part of a best pair. Dots = who picked it.", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = 10.dp
                val w: Dp = minOf((maxWidth - gap * 3) / 4, 68.dp)
                Column(Modifier.align(Alignment.Center), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in 0 until GRID_SIZE / GRID_COLUMNS) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (col in 0 until GRID_COLUMNS) {
                                val i = row * GRID_COLUMNS + col
                                val pickers = round.picks.filter { i in it.value.slots }.keys.map { game.players.indexOfFirst { p -> p.id == it } }
                                Column(Modifier.width(w), horizontalAlignment = Alignment.CenterHorizontally) {
                                    CardHighlight(active = i in bestSlots, lift = 0.dp) {
                                        CardFace(round.deal.grid[i], Modifier.fillMaxWidth())
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 18.dp)) {
                                        Text(
                                            slotLetter(i),
                                            style = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 15.sp),
                                            color = if (i in bestSlots) Palette.Gold else Palette.TextFaint,
                                        )
                                        pickers.forEach { pi ->
                                            Spacer(Modifier.width(3.dp))
                                            PlayerDot(pi, size = 7.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.andrewjsohn.memorypoker.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.memorypoker.game.GameMode
import com.andrewjsohn.memorypoker.game.GameState
import com.andrewjsohn.memorypoker.game.LadderEvent
import com.andrewjsohn.memorypoker.game.LadderUpdate
import com.andrewjsohn.memorypoker.game.MemorizeStyle
import com.andrewjsohn.memorypoker.game.RoundKind
import com.andrewjsohn.memorypoker.game.RoundState
import com.andrewjsohn.memorypoker.ui.components.CardBack
import com.andrewjsohn.memorypoker.ui.components.Eyebrow
import com.andrewjsohn.memorypoker.ui.components.OrnamentDivider
import com.andrewjsohn.memorypoker.ui.components.Panel
import com.andrewjsohn.memorypoker.ui.components.PlayerAvatar
import com.andrewjsohn.memorypoker.ui.components.PrimaryButton
import com.andrewjsohn.memorypoker.ui.components.Tag
import com.andrewjsohn.memorypoker.ui.ordinal
import com.andrewjsohn.memorypoker.ui.modeName
import com.andrewjsohn.memorypoker.ui.secondsLabel
import com.andrewjsohn.memorypoker.ui.theme.Cinzel
import com.andrewjsohn.memorypoker.ui.theme.Palette

/** Animated entrance shared by the full-screen flow cards. */
@Composable
fun rememberEntrance(key: Any?, delay: Int = 0): Float {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(1f, tween(520, delay, FastOutSlowInEasing)) }
    return a.value
}

private fun Modifier.rise(t: Float) = graphicsLayer {
    alpha = t
    translationY = (1f - t) * 28.dp.toPx()
}

@Composable
fun RoundIntroScreen(game: GameState, round: RoundState, onBegin: () -> Unit) {
    val enter = rememberEntrance(round to game.dealsMade)
    val s = game.settings
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.height(32.dp))
            val eyebrow = when (round.kind) {
                RoundKind.REGULAR -> "${modeName(game.mode)} · ${game.settings.rounds} rounds"
                RoundKind.TIEBREAK -> "Round ${round.number} of ${game.settings.rounds}"
                RoundKind.DUEL -> "The ladder"
                RoundKind.REMATCH -> "The ladder · duel ${round.number}"
            }
            Eyebrow(eyebrow, Modifier.rise(enter))
            Spacer(Modifier.height(12.dp))
            val title = when (round.kind) {
                RoundKind.REGULAR -> "Round ${round.number}"
                RoundKind.TIEBREAK -> "Tiebreak"
                RoundKind.DUEL -> "Duel ${round.number}"
                RoundKind.REMATCH -> "Rematch"
            }
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.displayMedium.copy(brush = Palette.GoldGradient),
                modifier = Modifier.rise(enter),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            OrnamentDivider(Modifier.width(220.dp))
            Spacer(Modifier.height(24.dp))

            when {
                game.mode == GameMode.LADDER -> DuelCard(game, round, Modifier.rise(enter))
                round.kind == RoundKind.TIEBREAK -> {
                    Text(
                        "Tied at the top. As on the show, the tied players replay with new cards.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Palette.TextDim,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    ParticipantStrip(game, round)
                }
                game.mode == GameMode.SHOWDOWN -> Scoreboard(game, round, Modifier.rise(enter))
                else -> SoloRecap(game, Modifier.rise(enter))
            }

            Spacer(Modifier.height(28.dp))
            RuleStrip(
                listOf(
                    secondsLabel(s.memorizeSeconds) to "memorize",
                    "3" to "shared cards",
                    (if (s.pickSeconds == 0) "∞" else secondsLabel(s.pickSeconds)) to "to pick 2",
                ),
            )
            Spacer(Modifier.height(24.dp))
        }
        val first = game.player(round.participants.first()).name
        val note = when {
            game.mode == GameMode.SOLO -> "Get ready — the board appears face-up."
            s.memorizeStyle == MemorizeStyle.TOGETHER -> "Everyone studies the board together. Then $first picks first, in private."
            else -> "$first goes first. Each player memorizes and picks in private."
        }
        Spacer(Modifier.height(12.dp))
        Text(note, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        PrimaryButton("Begin", onBegin, Modifier.fillMaxWidth().padding(bottom = 16.dp))
    }
}

@Composable
private fun RuleStrip(items: List<Pair<String, String>>) {
    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            items.forEach { (big, small) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(big, fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Palette.Text)
                    Text(small.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.TextFaint)
                }
            }
        }
    }
}

@Composable
private fun ParticipantStrip(game: GameState, round: RoundState) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        round.participants.forEach { id ->
            val p = game.player(id)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
                PlayerAvatar(p.name, game.players.indexOf(p), size = 48.dp)
                Spacer(Modifier.height(6.dp))
                Text(p.name, style = MaterialTheme.typography.titleSmall, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Scoreboard(game: GameState, round: RoundState, modifier: Modifier = Modifier) {
    Panel(modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Eyebrow("Standings", color = Palette.TextFaint)
                Spacer(Modifier.weight(1f))
                Eyebrow("Rounds won", color = Palette.TextFaint)
            }
            val leader = game.scores.values.maxOrNull() ?: 0
            game.players.sortedByDescending { game.scores[it.id] ?: 0 }.forEach { p ->
                val pts = game.scores[p.id] ?: 0
                val order = round.participants.indexOf(p.id)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerAvatar(p.name, game.players.indexOf(p), size = 28.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (order == 0) Tag("First", Palette.TextDim, Modifier.padding(end = 10.dp))
                    Text(
                        "$pts",
                        fontFamily = Cinzel,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = if (pts == leader && pts > 0) Palette.Gold else Palette.TextDim,
                    )
                }
            }
        }
    }
}

@Composable
private fun SoloRecap(game: GameState, modifier: Modifier = Modifier) {
    val played = game.history.size
    val nuts = remember(game.history) {
        game.history.count { r ->
            val pick = r.picks.values.single()
            val solver = com.andrewjsohn.memorypoker.poker.PickSolver(r.deal.grid, r.deal.shared)
            r.deal.handFor(pick.slots).ties(solver.best)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (played == 0) "Memorize the 16 cards, then find the two that make the best hand with the shared cards."
            else "Best possible hand found in $nuts of $played round${if (played == 1) "" else "s"}.",
            style = MaterialTheme.typography.bodyLarge,
            color = Palette.TextDim,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DuelCard(game: GameState, round: RoundState, modifier: Modifier = Modifier) {
    val ladder = game.ladder ?: return
    val c = ladder.challenger ?: return
    val d = ladder.defender ?: return
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            Duelist(game, c, ladder.positionOf(c) + 1, "Challenger", Palette.Ember, Modifier.weight(1f))
            Text("VS", modifier = Modifier.padding(horizontal = 8.dp), fontFamily = Cinzel, fontWeight = FontWeight.Black, fontSize = 26.sp, color = Palette.Gold)
            Duelist(game, d, ladder.positionOf(d) + 1, "Defender", Palette.TextDim, Modifier.weight(1f))
        }
        Spacer(Modifier.height(20.dp))
        Text(
            if (round.kind == RoundKind.REMATCH) "The last duel was a dead heat. Same two players, new cards."
            else "Win and climb one place, then challenge again. Lose and the challenge ends.",
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.TextDim,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Duelist(game: GameState, id: Int, place: Int, role: String, roleColor: Color, modifier: Modifier = Modifier) {
    val p = game.player(id)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        PlayerAvatar(p.name, game.players.indexOf(p), size = 64.dp)
        Spacer(Modifier.height(10.dp))
        Text(
            p.name,
            style = if (p.name.length > 10) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
            color = Palette.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(ordinal(place) + " place", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
        Spacer(Modifier.height(6.dp))
        Tag(role, roleColor)
    }
}

/** Privacy curtain between turns. [playerId] null means "everyone, gather round". */
@Composable
fun PassScreen(game: GameState, playerId: Int?, memorizeNext: Boolean, onReady: () -> Unit) {
    val enter = rememberEntrance(playerId to game.round?.stepIndex)
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "glow")
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (playerId != null) {
                val p = game.player(playerId)
                val idx = game.players.indexOf(p)
                Box(contentAlignment = Alignment.Center, modifier = Modifier.rise(enter)) {
                    Box(
                        Modifier
                            .size(150.dp)
                            .background(Brush.radialGradient(listOf(Palette.player(idx).copy(alpha = 0.35f * glow), Color.Transparent)), CircleShape),
                    )
                    PlayerAvatar(p.name, idx, size = 96.dp)
                }
                Spacer(Modifier.height(24.dp))
                Eyebrow("Pass the phone to", Modifier.rise(enter), color = Palette.TextDim)
                Spacer(Modifier.height(8.dp))
                Text(
                    p.name,
                    style = MaterialTheme.typography.displayMedium,
                    color = Palette.Text,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.rise(enter),
                )
                Spacer(Modifier.height(18.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CardBack(Modifier.width(34.dp), letter = null)
                        Spacer(Modifier.width(14.dp))
                        Text(
                            if (memorizeNext) "Everyone else, look away. Your board appears face-up for ${game.settings.memorizeSeconds} seconds."
                            else "Everyone else, look away. The shared cards are revealed, then you choose two in secret.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.TextDim,
                        )
                    }
                }
            } else {
                Row(Modifier.rise(enter), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    com.andrewjsohn.memorypoker.poker.Suit.entries.forEach {
                        com.andrewjsohn.memorypoker.ui.components.SuitIcon(it, Modifier.size(22.dp), color = Palette.Gold.copy(alpha = 0.75f))
                    }
                }
                Spacer(Modifier.height(18.dp))
                Eyebrow("All picks locked", Modifier.rise(enter))
                Spacer(Modifier.height(10.dp))
                Text(
                    "Gather round",
                    style = MaterialTheme.typography.displayMedium.copy(brush = Palette.GoldGradient),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.rise(enter),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "Put the phone where everyone can see it. Every pick is about to be revealed.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.TextDim,
                    textAlign = TextAlign.Center,
                )
            }
        }
        PrimaryButton(
            if (playerId != null) "I'm ready" else "Reveal",
            onReady,
            Modifier.fillMaxWidth().padding(bottom = 16.dp),
        )
    }
}

/** Shown after each Ladder duel: the ladder re-orders with an animation. */
@Composable
fun LadderScreen(game: GameState, update: LadderUpdate, onContinue: () -> Unit) {
    var showAfter by remember(update) { mutableStateOf(false) }
    LaunchedEffect(update) {
        kotlinx.coroutines.delay(650)
        showAfter = true
    }
    val ladder = update.ladder
    val order = if (showAfter) ladder.order else update.orderBefore
    val ev = update.event
    val name = { id: Int -> game.player(id).name }
    val (headline, detail) = when (ev) {
        is LadderEvent.Climbed ->
            if (ev.reachedTop) "${name(ev.challenger)} reaches the top" to "${name(ev.challenger)} beat ${name(ev.defender)} and now holds 1st place."
            else "${name(ev.challenger)} climbs to ${ordinal(ev.newPosition + 1)}" to "${name(ev.defender)} drops one place. The challenge continues."
        is LadderEvent.Stopped -> "${name(ev.challenger)}'s run ends" to "${name(ev.defender)} holds on. ${name(ev.challenger)} stays in ${ordinal(ev.position + 1)}."
        is LadderEvent.Tied -> "Dead heat" to "Identical hands. ${name(ev.challenger)} and ${name(ev.defender)} replay with new cards."
    }
    val enter = rememberEntrance(update)

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Eyebrow("The ladder · after duel ${ladder.duelsPlayed}")
        Spacer(Modifier.height(8.dp))
        Text(headline, style = MaterialTheme.typography.headlineMedium, color = Palette.Text, modifier = Modifier.rise(enter))
        Spacer(Modifier.height(6.dp))
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        Spacer(Modifier.height(18.dp))

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(order, key = { _, id -> id }) { pos, id ->
                val p = game.player(id)
                val inZone = ladder.inZone(pos)
                val isChallenger = id == ladder.challenger
                val done = id in ladder.challenged
                val shape = RoundedCornerShape(16.dp)
                Row(
                    Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (inZone) Palette.Crimson.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.035f))
                        .border(1.dp, if (isChallenger) Palette.Ember.copy(alpha = 0.7f) else if (inZone) Palette.Crimson.copy(alpha = 0.35f) else Palette.StrokeSoft, shape)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${pos + 1}",
                        fontFamily = Cinzel,
                        fontWeight = FontWeight.Black,
                        fontSize = 20.sp,
                        color = if (pos == 0) Palette.Gold else Palette.TextFaint,
                        modifier = Modifier.width(30.dp),
                    )
                    PlayerAvatar(p.name, game.players.indexOf(p), size = 30.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    when {
                        isChallenger -> Tag("Challenger", Palette.Ember, filled = true)
                        id == ladder.queue.firstOrNull() -> Tag("Up next", Palette.Ember)
                        id in ladder.queue -> Tag("Queued", Palette.TextDim)
                        done -> Tag("Challenged", Palette.TextFaint)
                        inZone -> Tag("Danger", Palette.Crimson)
                    }
                }
            }
            item {
                Text(
                    "Bottom ${if (ladder.zone == 1) "place is" else "${ladder.zone} places are"} the elimination zone. Everyone who lands there gets one run, in the order they arrived.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextFaint,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        val label = when {
            ladder.isSettled -> "Final results"
            ev is LadderEvent.Tied -> "Rematch"
            else -> "Next duel"
        }
        PrimaryButton(label, onContinue, Modifier.fillMaxWidth().padding(bottom = 16.dp))
    }
}

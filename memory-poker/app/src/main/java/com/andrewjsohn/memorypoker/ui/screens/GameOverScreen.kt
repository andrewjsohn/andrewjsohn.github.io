package com.andrewjsohn.memorypoker.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.andrewjsohn.memorypoker.poker.HandValue
import com.andrewjsohn.memorypoker.poker.PickSolver
import com.andrewjsohn.memorypoker.ui.components.CardFace
import com.andrewjsohn.memorypoker.ui.components.Eyebrow
import com.andrewjsohn.memorypoker.ui.components.OrnamentDivider
import com.andrewjsohn.memorypoker.ui.components.Panel
import com.andrewjsohn.memorypoker.ui.components.PlayerAvatar
import com.andrewjsohn.memorypoker.ui.components.PrimaryButton
import com.andrewjsohn.memorypoker.ui.components.SecondaryButton
import com.andrewjsohn.memorypoker.ui.components.Tag
import com.andrewjsohn.memorypoker.ui.modeName
import com.andrewjsohn.memorypoker.ui.ordinal
import com.andrewjsohn.memorypoker.ui.theme.Cinzel
import com.andrewjsohn.memorypoker.ui.theme.Palette

/** Per-player memory stats across the whole game. */
private data class Recall(val rounds: Int, val nuts: Int, val bestHand: HandValue?, val avgPlace: Double)

private fun recallStats(game: GameState): Map<Int, Recall> {
    val acc = game.players.associate { it.id to mutableListOf<Pair<HandValue, Int>>() }
    var nutsBy = game.players.associate { it.id to 0 }
    for (r in game.history) {
        val solver = PickSolver(r.deal.grid, r.deal.shared)
        r.outcome.hands.forEach { (id, v) ->
            acc.getValue(id) += v to solver.placementOf(v)
            if (v.ties(solver.best)) nutsBy = nutsBy + (id to nutsBy.getValue(id) + 1)
        }
    }
    return acc.mapValues { (id, list) ->
        Recall(
            rounds = list.size,
            nuts = nutsBy.getValue(id),
            bestHand = list.maxOfOrNull { it.first.score }?.let { s -> list.first { it.first.score == s }.first },
            avgPlace = if (list.isEmpty()) 0.0 else list.map { it.second }.average(),
        )
    }
}

@Composable
fun GameOverScreen(game: GameState, onPlayAgain: () -> Unit, onHome: () -> Unit) {
    val stats = remember(game.history) { recallStats(game) }
    val enter = rememberEntrance(game.seed)
    val shimmer = rememberInfiniteTransition(label = "shimmer")
    val glow by shimmer.animateFloat(0.4f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse), label = "glow")

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(28.dp))
            Eyebrow(modeName(game.mode) + " · final")
            Spacer(Modifier.height(12.dp))

            when (game.mode) {
                GameMode.SOLO -> SoloSummary(game, stats.values.single(), glow)
                GameMode.SHOWDOWN -> ShowdownSummary(game, stats, glow)
                GameMode.LADDER -> LadderSummary(game, stats, glow)
            }
            Spacer(Modifier.height(24.dp))
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp, top = 8.dp).graphicsLayer { alpha = enter }) {
            PrimaryButton("Play again", onPlayAgain, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Main menu", onHome, Modifier.fillMaxWidth(), accent = Palette.TextDim)
        }
    }
}

@Composable
private fun Crown(glow: Float) {
    Box(contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(140.dp)
                .background(Brush.radialGradient(listOf(Palette.Gold.copy(alpha = 0.28f * glow), Color.Transparent)), CircleShape),
        )
        com.andrewjsohn.memorypoker.ui.components.CrownIcon(Modifier.size(72.dp))
    }
}

@Composable
private fun Headline(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.displaySmall.copy(brush = Palette.GoldGradient),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ShowdownSummary(game: GameState, stats: Map<Int, Recall>, glow: Float) {
    val standings = game.scoreStandings
    val champs = standings.first()
    Crown(glow)
    Headline(if (champs.size == 1) game.player(champs.single()).name else "Co-champions")
    Spacer(Modifier.height(6.dp))
    Text(
        if (champs.size == 1) "takes the table with ${game.scores[champs.single()]} of ${game.settings.rounds} rounds"
        else champs.joinToString(" & ") { game.player(it).name } + " share the crown",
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
            StandingRow(game, id, place, group.size > 1, "${game.scores[id]} won", stats.getValue(id), highlight = place == 1)
            Spacer(Modifier.height(10.dp))
        }
        place += group.size
    }
}

@Composable
private fun LadderSummary(game: GameState, stats: Map<Int, Recall>, glow: Float) {
    val ladder = game.ladder ?: return
    val top = ladder.order.first()
    Crown(glow)
    Headline("The ladder is settled")
    Spacer(Modifier.height(6.dp))
    Text(
        ladder.eliminated.joinToString(" & ") { game.player(it).name } + " " +
            (if (ladder.eliminated.size == 1) "is" else "are") + " eliminated after ${ladder.duelsPlayed} duel${if (ladder.duelsPlayed == 1) "" else "s"}.",
        style = MaterialTheme.typography.bodyLarge,
        color = Palette.TextDim,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(20.dp))
    OrnamentDivider(Modifier.width(220.dp))
    Spacer(Modifier.height(20.dp))
    ladder.order.forEachIndexed { i, id ->
        val out = id in ladder.eliminated
        StandingRow(
            game, id, i + 1, false,
            "${game.scores[id]} duel${if (game.scores[id] == 1) "" else "s"} won",
            stats.getValue(id),
            highlight = id == top,
            eliminated = out,
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SoloSummary(game: GameState, stats: Recall, glow: Float) {
    Crown(glow)
    Headline("${stats.nuts} / ${stats.rounds}")
    Spacer(Modifier.height(4.dp))
    Text("best possible hands found", style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
    Spacer(Modifier.height(20.dp))
    OrnamentDivider(Modifier.width(220.dp))
    Spacer(Modifier.height(20.dp))
    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("%.1f".format(stats.avgPlace), "avg. pick rank")
            Stat("${game.history.size}", "rounds")
            Stat(rating(stats), "rating")
        }
    }
    stats.bestHand?.let { best ->
        Spacer(Modifier.height(16.dp))
        Panel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Eyebrow("Your strongest hand", color = Palette.TextDim)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    best.cards.forEach { CardFace(it, Modifier.width(48.dp), dimmed = it !in best.keyCards) }
                }
                Spacer(Modifier.height(10.dp))
                Text(best.description, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            }
        }
    }
}

private fun rating(r: Recall): String {
    if (r.rounds == 0) return "—"
    val f = r.nuts.toDouble() / r.rounds
    return when {
        f >= 0.99 -> "S"
        f >= 0.8 -> "A"
        f >= 0.6 -> "B"
        f >= 0.4 -> "C"
        else -> "D"
    }
}

@Composable
private fun Stat(big: String, small: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(big, fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = Palette.Text)
        Text(small.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.TextFaint)
    }
}

@Composable
private fun StandingRow(
    game: GameState,
    id: Int,
    place: Int,
    tied: Boolean,
    scoreText: String,
    recall: Recall,
    highlight: Boolean,
    eliminated: Boolean = false,
) {
    val p = game.player(id)
    Panel(
        Modifier.fillMaxWidth(),
        borderColor = when {
            eliminated -> Palette.Crimson.copy(alpha = 0.5f)
            highlight -> Palette.Gold.copy(alpha = 0.6f)
            else -> Palette.StrokeSoft
        },
        background = when {
            eliminated -> Palette.Crimson.copy(alpha = 0.08f)
            highlight -> Palette.Gold.copy(alpha = 0.06f)
            else -> Color.White.copy(alpha = 0.035f)
        },
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (tied) "=" else "") + "$place",
                fontFamily = Cinzel,
                fontWeight = FontWeight.Black,
                fontSize = 22.sp,
                color = if (highlight) Palette.Gold else Palette.TextFaint,
                modifier = Modifier.width(34.dp),
            )
            PlayerAvatar(p.name, game.players.indexOf(p), size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        recall.rounds == 0 && game.mode == GameMode.LADDER -> "Safe · never had to duel"
                        recall.rounds == 0 -> scoreText
                        else -> "$scoreText · ${recall.nuts}/${recall.rounds} perfect"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (eliminated) Tag("Eliminated", Palette.Ember, filled = true)
            else if (highlight) Tag(if (game.mode == GameMode.LADDER) "Top" else ordinal(1), Palette.Gold, filled = true)
        }
    }
}

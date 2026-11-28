package com.andrewjsohn.memorypoker.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.memorypoker.poker.HandCategory
import com.andrewjsohn.memorypoker.poker.HandEvaluator
import com.andrewjsohn.memorypoker.poker.cards
import com.andrewjsohn.memorypoker.ui.components.CardFace
import com.andrewjsohn.memorypoker.ui.components.Eyebrow
import com.andrewjsohn.memorypoker.ui.components.Panel
import com.andrewjsohn.memorypoker.ui.theme.Cinzel
import com.andrewjsohn.memorypoker.ui.theme.Palette
import com.andrewjsohn.memorypoker.ui.titleAndDetail

private val EXAMPLES = listOf(
    HandCategory.STRAIGHT_FLUSH to cards("9h", "8h", "7h", "6h", "5h"),
    HandCategory.FOUR_OF_A_KIND to cards("Qs", "Qh", "Qd", "Qc", "4s"),
    HandCategory.FULL_HOUSE to cards("Ks", "Kh", "Kd", "7c", "7s"),
    HandCategory.FLUSH to cards("Ad", "Jd", "8d", "5d", "2d"),
    HandCategory.STRAIGHT to cards("Ts", "9h", "8d", "7c", "6s"),
    HandCategory.THREE_OF_A_KIND to cards("5s", "5h", "5d", "Kc", "2h"),
    HandCategory.TWO_PAIR to cards("Js", "Jh", "4d", "4c", "Ah"),
    HandCategory.ONE_PAIR to cards("9s", "9d", "Ac", "Kh", "3s"),
    HandCategory.HIGH_CARD to cards("As", "Jh", "8d", "4c", "2s"),
)

@Composable
fun RulesScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("How to play", onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Memory Poker tests how well you can hold sixteen cards in your head, and how well you read a poker board.",
                style = MaterialTheme.typography.bodyLarge,
                color = Palette.TextDim,
            )
            Spacer(Modifier.height(20.dp))
            StepRow(1, "Memorize", "Sixteen random cards from one 52-card deck are laid out face-up in a 4 × 4 grid. You get 20 seconds (adjustable).")
            StepRow(2, "Face down", "The cards turn over. Each position now shows only a letter, A to P.")
            StepRow(3, "Shared cards", "Three shared cards are revealed. Everyone uses them.")
            StepRow(4, "Pick two", "Choose two letters (60 seconds by default). Your two cards plus the three shared cards make your 5-card hand. Players can pick the same letters, since each has their own board.")
            StepRow(5, "Showdown", "All picks are revealed at once. The best poker hand wins. Suits never break ties; if hands are identical it's a tie, which the show replays with new cards.")
            Spacer(Modifier.height(8.dp))

            Eyebrow("Modes")
            Spacer(Modifier.height(10.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    ModeText("Solo practice", "One player. See where your pick ranks among all 120 possible pairs.")
                    Spacer(Modifier.height(12.dp))
                    ModeText("Showdown", "2–8 players pass the phone. Everyone plays every round; the best hand takes the round.")
                    Spacer(Modifier.height(12.dp))
                    ModeText(
                        "Ladder (show format)",
                        "Players are ranked. The bottom player challenges the one directly above in a 1-on-1. A win swaps places and the challenger keeps climbing; a loss ends the run. Anyone pushed down into the elimination zone gets their own challenge. When everyone in the zone has challenged, they're eliminated.",
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Eyebrow("Hand rankings · strongest first")
            Spacer(Modifier.height(10.dp))
            EXAMPLES.forEach { (cat, hand) ->
                val v = HandEvaluator.evaluate(hand)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(cat.title, style = MaterialTheme.typography.titleSmall, color = Palette.Text)
                        Text(v.titleAndDetail().second ?: "", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint, maxLines = 1)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        v.cards.forEach { CardFace(it, Modifier.width(30.dp), dimmed = it !in v.keyCards) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "A-2-3-4-5 is the lowest straight (5-high); 10-J-Q-K-A is the highest. Straights don't wrap around (Q-K-A-2-3 is not a straight).",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextFaint,
            )

            Spacer(Modifier.height(24.dp))
            Eyebrow("Pass-and-play tips", color = Palette.TextDim)
            Spacer(Modifier.height(8.dp))
            Text(
                "• When the phone shows a player's name, everyone else looks away.\n" +
                    "• Nobody sees anyone's picks until the showdown.\n" +
                    "• After each reveal, tap Best possible hand to see the strongest pair on the board, and Full board to check your memory.",
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim,
            )
            Spacer(Modifier.height(24.dp))
            Eyebrow("Show rules vs. house rules", color = Palette.TextDim)
            Spacer(Modifier.height(8.dp))
            Text(
                "From the show: 52-card deck, 4 × 4 board, 20 s to memorize, letters A–P, 3 shared cards revealed after the flip, " +
                    "2 picks in 60 s on your own board (duplicates allowed), standard rankings with no suit tiebreaks, A-2-3-4-5 straights, " +
                    "exact ties replayed, and the ladder: the bottom two challenge upward one-on-one, 15th place first.\n\n" +
                    "House rules for this app: Showdown and Solo modes, pass-and-play turns, picks filled at random if time runs out, " +
                    "the Royal Flush name for an ace-high straight flush, and adjustable timers and zone size.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextDim,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                "Based on Memory Poker (기억 포커), the fourth mini-game of the Day 1 main match \"Either Or\" in " +
                    "The Devil's Plan: Dead Again (Season 3, Episode 2). Fan-made; not affiliated with Netflix.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextFaint,
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun StepRow(n: Int, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Box(
            Modifier
                .size(30.dp)
                .background(Palette.Gold.copy(alpha = 0.1f), CircleShape)
                .border(1.dp, Palette.Gold.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$n", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Palette.Gold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
    }
}

@Composable
private fun ModeText(title: String, body: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.Gold)
        Spacer(Modifier.height(2.dp))
        Text(body, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
    }
}

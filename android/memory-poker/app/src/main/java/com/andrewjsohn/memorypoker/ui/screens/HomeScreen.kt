package com.andrewjsohn.memorypoker.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.memorypoker.poker.Card
import com.andrewjsohn.memorypoker.poker.Rank
import com.andrewjsohn.memorypoker.poker.Suit
import com.andrewjsohn.memorypoker.ui.components.CardBack
import com.andrewjsohn.memorypoker.ui.components.CardFace
import com.andrewjsohn.memorypoker.ui.components.Eyebrow
import com.andrewjsohn.memorypoker.ui.components.OrnamentDivider
import com.andrewjsohn.memorypoker.ui.components.PrimaryButton
import com.andrewjsohn.memorypoker.ui.components.SecondaryButton
import com.andrewjsohn.memorypoker.ui.theme.Palette

@Composable
fun HomeScreen(onPlay: () -> Unit, onRules: () -> Unit, animate: Boolean = true) {
    val enter = if (animate) rememberEntrance("home") else 1f
    val float = rememberInfiniteTransition(label = "float")
    val bob by float.animateFloat(
        initialValue = if (animate) -1f else 0f,
        targetValue = if (animate) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CardFan(bob, enter)
                Spacer(Modifier.height(36.dp))
                Eyebrow("A game of recall & hold'em", Modifier.graphicsLayer { alpha = enter })
                Spacer(Modifier.height(14.dp))
                Text(
                    "MEMORY",
                    style = MaterialTheme.typography.displayLarge.copy(brush = Palette.GoldGradient, fontSize = 52.sp, lineHeight = 54.sp),
                    modifier = Modifier.graphicsLayer { alpha = enter; translationY = (1 - enter) * 30f },
                )
                Text(
                    "POKER",
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 52.sp, lineHeight = 54.sp, letterSpacing = 12.sp),
                    color = Palette.Text,
                    modifier = Modifier.graphicsLayer { alpha = enter; translationY = (1 - enter) * 40f },
                )
                Spacer(Modifier.height(18.dp))
                OrnamentDivider(Modifier.width(200.dp))
                Spacer(Modifier.height(18.dp))
                Text(
                    "Memorize sixteen cards in twenty seconds.\nRecall two. Build the best hand.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.TextDim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer { alpha = enter },
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp).graphicsLayer { alpha = enter }) {
            PrimaryButton("Play", onPlay, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            SecondaryButton("How to play", onRules, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun CardFan(bob: Float, enter: Float) {
    val cards = listOf(
        Card(Rank.ACE, Suit.SPADES),
        Card(Rank.KING, Suit.HEARTS),
        null,
        Card(Rank.QUEEN, Suit.DIAMONDS),
        null,
    )
    val letters = mapOf(2 to "G", 4 to "P")
    Box(Modifier.height(170.dp).width(300.dp), contentAlignment = Alignment.Center) {
        cards.forEachIndexed { i, card ->
            val offset = i - 2
            Box(
                Modifier
                    .width(86.dp)
                    .graphicsLayer {
                        val spread = enter
                        rotationZ = offset * 13f * spread
                        translationX = offset * 46.dp.toPx() * spread
                        translationY = (kotlin.math.abs(offset) * 12.dp.toPx() + bob * (if (offset % 2 == 0) 4 else -4).dp.toPx()) * spread
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1.2f)
                        shadowElevation = 12.dp.toPx()
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(9.dp)
                        clip = false
                    },
            ) {
                if (card != null) CardFace(card, Modifier.fillMaxWidth())
                else CardBack(Modifier.fillMaxWidth(), letter = letters[i])
            }
        }
    }
}

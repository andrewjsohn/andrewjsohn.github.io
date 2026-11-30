package com.andrewjsohn.memorypoker.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.andrewjsohn.memorypoker.poker.Card
import com.andrewjsohn.memorypoker.poker.Rank
import com.andrewjsohn.memorypoker.poker.Suit
import com.andrewjsohn.memorypoker.ui.theme.Cinzel
import com.andrewjsohn.memorypoker.ui.theme.Inter
import com.andrewjsohn.memorypoker.ui.theme.Palette

const val CARD_ASPECT = 5f / 7f

fun suitColor(suit: Suit): Color = if (suit.isRed) Palette.CardRed else Palette.CardBlack

/** Suit symbols drawn as vector paths, so they never fall back to emoji glyphs. */
@Composable
fun SuitIcon(suit: Suit, modifier: Modifier = Modifier, color: Color = suitColor(suit)) {
    Canvas(modifier) { drawSuit(suit, color) }
}

fun DrawScope.drawSuit(suit: Suit, color: Color) {
    val s = minOf(size.width, size.height) / 100f
    val dx = (size.width - 100f * s) / 2f
    val dy = (size.height - 100f * s) / 2f
    translate(dx, dy) {
        scale(s, s, pivot = Offset.Zero) {
            when (suit) {
                Suit.HEARTS -> drawPath(HeartPath, color)
                Suit.DIAMONDS -> drawPath(DiamondPath, color)
                Suit.SPADES -> drawPath(SpadePath, color)
                Suit.CLUBS -> {
                    drawCircle(color, 21f, Offset(50f, 27f))
                    drawCircle(color, 21f, Offset(27f, 58f))
                    drawCircle(color, 21f, Offset(73f, 58f))
                    drawCircle(color, 12f, Offset(50f, 52f))
                    drawPath(StemPath, color)
                }
            }
        }
    }
}

private val HeartPath = Path().apply {
    moveTo(50f, 96f)
    cubicTo(22f, 74f, 2f, 56f, 2f, 32f)
    cubicTo(2f, 14f, 15f, 4f, 29f, 4f)
    cubicTo(39f, 4f, 46f, 10f, 50f, 19f)
    cubicTo(54f, 10f, 61f, 4f, 71f, 4f)
    cubicTo(85f, 4f, 98f, 14f, 98f, 32f)
    cubicTo(98f, 56f, 78f, 74f, 50f, 96f)
    close()
}

private val DiamondPath = Path().apply {
    moveTo(50f, 1f)
    quadraticTo(68f, 28f, 89f, 50f)
    quadraticTo(68f, 72f, 50f, 99f)
    quadraticTo(32f, 72f, 11f, 50f)
    quadraticTo(32f, 28f, 50f, 1f)
    close()
}

private val SpadePath = Path().apply {
    moveTo(50f, 2f)
    cubicTo(78f, 28f, 98f, 42f, 98f, 62f)
    cubicTo(98f, 77f, 87f, 86f, 74f, 86f)
    cubicTo(65f, 86f, 58f, 82f, 54f, 76f)
    cubicTo(55f, 87f, 60f, 94f, 68f, 99f)
    lineTo(32f, 99f)
    cubicTo(40f, 94f, 45f, 87f, 46f, 76f)
    cubicTo(42f, 82f, 35f, 86f, 26f, 86f)
    cubicTo(13f, 86f, 2f, 77f, 2f, 62f)
    cubicTo(2f, 42f, 22f, 28f, 50f, 2f)
    close()
}

private val StemPath = Path().apply {
    moveTo(47f, 60f)
    cubicTo(47f, 80f, 42f, 92f, 32f, 99f)
    lineTo(68f, 99f)
    cubicTo(58f, 92f, 53f, 80f, 53f, 60f)
    close()
}

/** A face-up playing card. Width drives every measurement; height follows the 5:7 aspect. */
@Composable
fun CardFace(card: Card, modifier: Modifier = Modifier, dimmed: Boolean = false) {
    BoxWithConstraints(
        modifier
            .aspectRatio(CARD_ASPECT)
            .clearAndSetSemantics { contentDescription = "${card.rank.singular} of ${card.suit.displayName}" },
    ) {
        val w = maxWidth
        val density = LocalDensity.current
        val corner = w * 0.10f
        val color = suitColor(card.suit)
        val compact = w < 52.dp
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(corner))
                .background(Brush.verticalGradient(listOf(Color(0xFFFFFDF8), Palette.CardFace, Color(0xFFF0E9DA))))
                .border(1.dp, Palette.CardFaceEdge, RoundedCornerShape(corner)),
        ) {
            val rankSize = with(density) { (w * if (compact) 0.42f else 0.30f).toSp() }
            val rankStyle = TextStyle(
                fontFamily = Inter,
                fontWeight = FontWeight.ExtraBold,
                fontSize = rankSize,
                lineHeight = rankSize,
                letterSpacing = if (card.rank == Rank.TEN) (-0.08).em else 0.em,
                color = color,
                textAlign = TextAlign.Center,
            )
            if (compact) {
                Column(
                    Modifier.fillMaxSize().padding(vertical = w * 0.10f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(card.rank.label, style = rankStyle)
                    Box(Modifier.weight(1f))
                    SuitIcon(card.suit, Modifier.size(w * 0.46f))
                }
            } else {
                CornerIndex(card, rankStyle, w, Modifier.align(Alignment.TopStart))
                CornerIndex(card, rankStyle, w, Modifier.align(Alignment.BottomEnd).rotate(180f))
                if (card.rank.isFace) {
                    val frame = RoundedCornerShape(w * 0.06f)
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .size(w * 0.34f, w * 0.54f)
                            .border(1.dp, color.copy(alpha = 0.35f), frame)
                            .background(color.copy(alpha = 0.06f), frame)
                            .clip(frame),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Clipped to the frame so the Q's sweeping tail can't reach the corner pips.
                        val faceSize = with(density) { (w * 0.26f).toSp() }
                        Text(
                            card.rank.label,
                            style = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Black, fontSize = faceSize, lineHeight = faceSize, color = color),
                        )
                    }
                } else {
                    SuitIcon(card.suit, Modifier.align(Alignment.Center).size(w * 0.40f))
                }
            }
            if (dimmed) {
                // Shade rather than fade, so the card stays solid on the dark table.
                Box(Modifier.matchParentSize().background(Palette.Ink.copy(alpha = 0.42f)))
            }
        }
    }
}

@Composable
private fun CornerIndex(card: Card, rankStyle: TextStyle, w: Dp, modifier: Modifier) {
    Column(
        modifier.padding(start = w * 0.07f, top = w * 0.07f).size(width = w * 0.30f, height = w * 0.55f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(card.rank.label, style = rankStyle, maxLines = 1, softWrap = false)
        SuitIcon(card.suit, Modifier.padding(top = w * 0.02f).size(w * 0.15f))
    }
}

/** The patterned card back. [letter] is the slot label (A–P) or null for an unlabelled back. */
@Composable
fun CardBack(
    modifier: Modifier = Modifier,
    letter: String? = null,
    tint: Color = Palette.CrimsonDeep,
) {
    BoxWithConstraints(
        modifier
            .aspectRatio(CARD_ASPECT)
            .clearAndSetSemantics { contentDescription = if (letter != null) "Face-down card $letter" else "Face-down card" },
    ) {
        val w = maxWidth
        val density = LocalDensity.current
        val corner = w * 0.10f
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(corner))
                .drawBehind { drawBackPattern(tint, corner.toPx()) },
            contentAlignment = Alignment.Center,
        ) {
            if (letter != null) {
                val fs = with(density) { (w * 0.40f).toSp() }
                Box(
                    Modifier
                        .size(w * 0.58f)
                        .background(Color(0x99130409), CircleShape)
                        .border(1.dp, Palette.Gold.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        letter,
                        style = TextStyle(
                            fontFamily = Cinzel,
                            fontWeight = FontWeight.Bold,
                            fontSize = fs,
                            lineHeight = fs,
                            brush = Palette.GoldGradient,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
            } else {
                Canvas(Modifier.size(w * 0.26f)) {
                    drawSuit(Suit.DIAMONDS, Palette.Gold.copy(alpha = 0.55f))
                }
            }
        }
    }
}

private fun DrawScope.drawBackPattern(tint: Color, cornerPx: Float) {
    drawRect(
        Brush.radialGradient(
            listOf(lerpColor(tint, Color(0xFFE0455A), 0.35f), tint, lerpColor(tint, Color.Black, 0.55f)),
            center = Offset(size.width * 0.5f, size.height * 0.42f),
            radius = size.maxDimension * 0.75f,
        ),
    )
    val inset = size.width * 0.075f
    val innerSize = Size(size.width - inset * 2, size.height - inset * 2)
    val innerRadius = CornerRadius((cornerPx - inset / 2).coerceAtLeast(2f))
    // Diamond lattice clipped to the inner panel.
    val panel = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(inset, inset, inset + innerSize.width, inset + innerSize.height, innerRadius))
    }
    clipPath(panel) {
        val step = size.width / 5.5f
        val lattice = Palette.Gold.copy(alpha = 0.10f)
        var x = -size.height
        while (x < size.width + size.height) {
            drawLine(lattice, Offset(x, 0f), Offset(x + size.height, size.height), strokeWidth = 1.2f)
            drawLine(lattice, Offset(x + size.height, 0f), Offset(x, size.height), strokeWidth = 1.2f)
            x += step
        }
    }
    drawRoundRect(
        Palette.Gold.copy(alpha = 0.75f),
        topLeft = Offset(inset, inset),
        size = innerSize,
        cornerRadius = innerRadius,
        style = Stroke(width = size.width * 0.018f),
    )
    drawRoundRect(
        Color.White.copy(alpha = 0.10f),
        cornerRadius = CornerRadius(cornerPx),
        style = Stroke(width = 2f),
    )
}

private fun lerpColor(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t,
)

/**
 * A card that flips between [front] (face-up) and [back] with a 3D rotation.
 * The initial state is shown without animation.
 */
@Composable
fun FlipCard(
    faceUp: Boolean,
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    durationMillis: Int = 560,
    front: @Composable () -> Unit,
    back: @Composable () -> Unit,
) {
    val rotation by animateFloatAsState(
        targetValue = if (faceUp) 0f else 180f,
        animationSpec = tween(durationMillis, delayMillis, FastOutSlowInEasing),
        label = "flip",
    )
    Box(
        modifier.graphicsLayer {
            rotationY = rotation
            cameraDistance = 16f * density
        },
    ) {
        if (rotation <= 90f) {
            front()
        } else {
            Box(Modifier.graphicsLayer { rotationY = 180f }) { back() }
        }
    }
}

/** Highlight wrapper used for selected/winning cards: lift, gold rim and glow. */
@Composable
fun CardHighlight(
    active: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Palette.Gold,
    lift: Dp = 6.dp,
    content: @Composable () -> Unit,
) {
    val t by animateFloatAsState(
        if (active) 1f else 0f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "highlight",
    )
    BoxWithConstraints(modifier) {
        val corner = maxWidth * 0.10f
        Box(
            Modifier
                .graphicsLayer {
                    translationY = -lift.toPx() * t
                    val s = 1f + 0.035f * t
                    scaleX = s
                    scaleY = s
                }
                .then(
                    if (t > 0.01f) Modifier.shadow(14.dp * t, RoundedCornerShape(corner), ambientColor = color, spotColor = color) else Modifier,
                ),
        ) {
            content()
            if (t > 0.01f) {
                Box(
                    Modifier
                        .matchParentSize()
                        .border(2.5.dp, color.copy(alpha = t), RoundedCornerShape(corner)),
                )
            }
        }
    }
}

/** A small chip used as a board marker, like the tokens placed on the show's boards. */
@Composable
fun MarkerChip(label: String, color: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val density = LocalDensity.current
    Box(
        modifier
            .size(size)
            .shadow(4.dp, CircleShape)
            .background(Brush.radialGradient(listOf(color, lerpColor(color, Color.Black, 0.35f))), CircleShape)
            .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
            .padding(2.dp)
            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val fs = with(density) { (size * 0.5f).toSp() }
        Text(
            label,
            style = TextStyle(fontFamily = Inter, fontWeight = FontWeight.ExtraBold, fontSize = fs, lineHeight = fs, color = Palette.Ink),
        )
    }
}

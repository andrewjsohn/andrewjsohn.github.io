package com.andrewjsohn.hitstay.ui.components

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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
import com.andrewjsohn.hitstay.ui.theme.Cinzel
import com.andrewjsohn.hitstay.ui.theme.Palette

const val CARD_ASPECT = 5f / 7f

/** "−1" with a true minus sign, otherwise the plain number. */
fun cardLabel(value: Int): String = if (value < 0) "−${-value}" else "$value"

private fun valueColor(value: Int): Color = if (value < 0) Palette.CardRed else Palette.CardBlack

/** Diamond ornament. */
fun DrawScope.drawDiamond(color: Color) {
    val w = size.width
    val h = size.height
    val p = Path().apply {
        moveTo(w / 2, 0f)
        quadraticTo(w * 0.68f, h * 0.28f, w * 0.89f, h / 2)
        quadraticTo(w * 0.68f, h * 0.72f, w / 2, h)
        quadraticTo(w * 0.32f, h * 0.72f, w * 0.11f, h / 2)
        quadraticTo(w * 0.32f, h * 0.28f, w / 2, 0f)
        close()
    }
    drawPath(p, color)
}

/**
 * A face-up number card (−1 to 7). Width drives every measurement.
 * [dimmed] shades the card (e.g. a folded hand).
 */
@Composable
fun NumberCard(value: Int, modifier: Modifier = Modifier, dimmed: Boolean = false) {
    BoxWithConstraints(
        modifier
            .aspectRatio(CARD_ASPECT)
            .clearAndSetSemantics { contentDescription = if (value < 0) "minus ${-value}" else "$value" },
    ) {
        val w = maxWidth
        val density = LocalDensity.current
        val corner = w * 0.12f
        val color = valueColor(value)
        val compact = w < 46.dp
        val negative = value < 0
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(corner))
                .background(
                    Brush.verticalGradient(
                        if (negative) listOf(Color(0xFFFFF4F2), Color(0xFFFBE7E4), Color(0xFFF3D6D2))
                        else listOf(Color(0xFFFFFDF8), Palette.CardFace, Color(0xFFF0E9DA)),
                    ),
                )
                .border(1.dp, if (negative) Palette.CardRed.copy(alpha = 0.35f) else Palette.CardFaceEdge, RoundedCornerShape(corner)),
            contentAlignment = Alignment.Center,
        ) {
            if (!compact) {
                // Inner frame and corner indices.
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(w * 0.07f)
                        .border(1.dp, color.copy(alpha = 0.16f), RoundedCornerShape(w * 0.07f)),
                )
                val idx = with(density) { (w * 0.17f).toSp() }
                val idxStyle = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = idx, lineHeight = idx, color = color)
                Text(cardLabel(value), style = idxStyle, modifier = Modifier.align(Alignment.TopStart).padding(start = w * 0.13f, top = w * 0.12f))
                Text(
                    cardLabel(value),
                    style = idxStyle,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = w * 0.13f, bottom = w * 0.12f).rotate(180f),
                )
            }
            val big = with(density) { (w * if (compact) 0.56f else 0.50f).toSp() }
            Text(
                cardLabel(value),
                style = TextStyle(
                    fontFamily = Cinzel,
                    fontWeight = FontWeight.Black,
                    fontSize = big,
                    lineHeight = big,
                    letterSpacing = if (negative) (-0.04).em else 0.em,
                    color = color,
                    textAlign = TextAlign.Center,
                ),
            )
            if (dimmed) Box(Modifier.matchParentSize().background(Palette.Ink.copy(alpha = 0.45f)))
        }
    }
}

/** The patterned card back, with an optional short [label] (e.g. "?" or a player's initial). */
@Composable
fun CardBack(modifier: Modifier = Modifier, label: String? = null, dimmed: Boolean = false) {
    BoxWithConstraints(
        modifier
            .aspectRatio(CARD_ASPECT)
            .clearAndSetSemantics { contentDescription = "Face-down card" },
    ) {
        val w = maxWidth
        val density = LocalDensity.current
        val corner = w * 0.12f
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(corner))
                .drawBehind { drawBackPattern(corner.toPx(), dense = w < 46.dp) }
                .graphicsLayer { alpha = if (dimmed) 0.45f else 1f },
            contentAlignment = Alignment.Center,
        ) {
            if (label != null) {
                val fs = with(density) { (w * 0.36f).toSp() }
                Text(
                    label,
                    style = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = fs, lineHeight = fs, brush = Palette.GoldGradient),
                )
            } else {
                Canvas(Modifier.size(w * 0.26f, w * 0.30f)) { drawDiamond(Palette.Gold.copy(alpha = 0.6f)) }
            }
        }
    }
}

private fun DrawScope.drawBackPattern(cornerPx: Float, dense: Boolean) {
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFFA9233A), Palette.CrimsonDeep, Color(0xFF3A0610)),
            center = Offset(size.width * 0.5f, size.height * 0.42f),
            radius = size.maxDimension * 0.75f,
        ),
    )
    val inset = size.width * if (dense) 0.09f else 0.075f
    val inner = RoundRect(inset, inset, size.width - inset, size.height - inset, CornerRadius((cornerPx - inset / 2).coerceAtLeast(2f)))
    clipPath(Path().apply { addRoundRect(inner) }) {
        val step = size.width / if (dense) 3.5f else 5.5f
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
        size = Size(size.width - 2 * inset, size.height - 2 * inset),
        cornerRadius = inner.topLeftCornerRadius,
        style = Stroke(width = size.width * 0.02f),
    )
    drawRoundRect(Color.White.copy(alpha = 0.10f), cornerRadius = CornerRadius(cornerPx), style = Stroke(width = 2f))
}

/** A card that flips between [front] and [back] with a 3D rotation; the first state is shown without animation. */
@Composable
fun FlipCard(
    faceUp: Boolean,
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    durationMillis: Int = 520,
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
        if (rotation <= 90f) front() else Box(Modifier.graphicsLayer { rotationY = 180f }) { back() }
    }
}

/** Lift + rim highlight for a selected card. */
@Composable
fun CardHighlight(
    active: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Palette.Gold,
    lift: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    val t by animateFloatAsState(
        if (active) 1f else 0f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "highlight",
    )
    BoxWithConstraints(modifier) {
        val corner = maxWidth * 0.12f
        Box(
            Modifier
                .graphicsLayer {
                    translationY = -lift.toPx() * t
                    val s = 1f + 0.04f * t
                    scaleX = s
                    scaleY = s
                }
                .then(if (t > 0.01f) Modifier.shadow(16.dp * t, RoundedCornerShape(corner), ambientColor = color, spotColor = color) else Modifier),
        ) {
            content()
            if (t > 0.01f) Box(Modifier.matchParentSize().border(2.5.dp, color.copy(alpha = t), RoundedCornerShape(corner)))
        }
    }
}

/** A poker-chip glyph. */
@Composable
fun ChipIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, color: Color = Palette.Gold) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        val c = center
        drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0.75f)), center = c, radius = r), r, c)
        // Edge spots.
        for (k in 0 until 6) {
            val a = Math.toRadians(k * 60.0 + 30)
            val p = Offset(c.x + (r * 0.78f) * kotlin.math.cos(a).toFloat(), c.y + (r * 0.78f) * kotlin.math.sin(a).toFloat())
            drawCircle(Palette.Ink.copy(alpha = 0.55f), r * 0.14f, p)
        }
        drawCircle(Palette.Ink.copy(alpha = 0.35f), r * 0.52f, c, style = Stroke(r * 0.12f))
    }
}

/** The 5–12 limit die (an eight-sided die), showing [value]. */
@Composable
fun LimitDie(value: Int?, modifier: Modifier = Modifier, size: Dp = 64.dp, label: String? = null) {
    val density = LocalDensity.current
    Box(
        modifier
            .size(size)
            .clearAndSetSemantics { contentDescription = if (value != null) "Limit $value" else "Limit die" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            // An octahedron seen from a vertex: a diamond split into four shaded facets.
            val top = Offset(w / 2, h * 0.02f)
            val bottom = Offset(w / 2, h * 0.98f)
            val left = Offset(w * 0.06f, h / 2)
            val right = Offset(w * 0.94f, h / 2)
            val mid = Offset(w / 2, h * 0.56f)
            fun facet(a: Offset, b: Offset, c: Offset, color: Color) = drawPath(
                Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close() },
                color,
            )
            facet(top, left, mid, Color(0xFFE23A50))
            facet(top, right, mid, Color(0xFFB81E33))
            facet(left, bottom, mid, Color(0xFF8E1428))
            facet(right, bottom, mid, Color(0xFF6A0B1C))
            val outline = Path().apply { moveTo(top.x, top.y); lineTo(right.x, right.y); lineTo(bottom.x, bottom.y); lineTo(left.x, left.y); close() }
            drawPath(outline, Palette.Gold.copy(alpha = 0.85f), style = Stroke(w * 0.025f))
            drawLine(Palette.Gold.copy(alpha = 0.35f), top, mid, w * 0.012f)
            drawLine(Palette.Gold.copy(alpha = 0.35f), left, mid, w * 0.012f)
            drawLine(Palette.Gold.copy(alpha = 0.35f), right, mid, w * 0.012f)
            drawLine(Palette.Gold.copy(alpha = 0.35f), bottom, mid, w * 0.012f)
        }
        val fs = with(density) { (size * 0.34f).toSp() }
        Text(
            label ?: value?.toString() ?: "?",
            style = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Black, fontSize = fs, lineHeight = fs, color = Color.White, textAlign = TextAlign.Center),
            modifier = Modifier.padding(top = size * 0.08f),
        )
    }
}

/** Round seat marker for the first player. */
@Composable
fun FirstMarker(modifier: Modifier = Modifier, size: Dp = 18.dp) {
    val density = LocalDensity.current
    Box(
        modifier
            .size(size)
            .background(Palette.GoldGradient, CircleShape)
            .clearAndSetSemantics { contentDescription = "First player" },
        contentAlignment = Alignment.Center,
    ) {
        val fs = with(density) { (size * 0.56f).toSp() }
        Text("1", style = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Black, fontSize = fs, lineHeight = fs, color = Palette.Ink))
    }
}

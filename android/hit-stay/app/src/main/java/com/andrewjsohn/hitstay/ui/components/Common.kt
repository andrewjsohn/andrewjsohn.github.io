package com.andrewjsohn.hitstay.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.hitstay.ui.theme.Cinzel
import com.andrewjsohn.hitstay.ui.theme.Palette

/** Layered night background: deep gradient, crimson glow up top, faint gold haze below. */
@Composable
fun AppBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .fillMaxSize()
            .background(Palette.Ink)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF14101A), Palette.Night, Palette.Ink)))
                drawRect(
                    Brush.radialGradient(
                        listOf(Palette.Crimson.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.5f, -size.height * 0.05f),
                        radius = size.width * 1.1f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(Palette.Gold.copy(alpha = 0.06f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 1.05f),
                        radius = size.width * 1.0f,
                    ),
                )
            },
        content = content,
    )
}

@Composable
private fun pressScale(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.965f else 1f, tween(120), label = "press")
    return s
}

/** Button label that shrinks to fit rather than truncating (amounts like "CALL 12" must stay whole). */
@Composable
private fun ButtonLabel(text: String, color: Color, letterSpacing: androidx.compose.ui.unit.TextUnit) {
    val style = MaterialTheme.typography.labelLarge.copy(letterSpacing = letterSpacing, color = color, textAlign = TextAlign.Center)
    BasicText(
        text.uppercase(),
        style = style,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Tighter padding and tracking for rows of several buttons. */
    compact: Boolean = false,
    leading: (@Composable RowScope.() -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val scale = pressScale(source)
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (enabled) Palette.GoldGradient else Brush.linearGradient(listOf(Palette.SurfaceHigh, Palette.SurfaceHigh)))
            .border(1.dp, if (enabled) Palette.GoldBright.copy(alpha = 0.6f) else Palette.Stroke, shape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        leading?.invoke(this)
        ButtonLabel(text, if (enabled) Palette.Ink else Palette.TextFaint, if (compact) 0.8.sp else 1.6.sp)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Palette.Gold,
    /** Toggle buttons: shown filled while their panel is open. */
    active: Boolean = false,
    /** Tighter padding and tracking for rows of several buttons. */
    compact: Boolean = false,
    leading: (@Composable RowScope.() -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val scale = pressScale(source)
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.4f }
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (active) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.035f))
            .border(if (active) 1.5.dp else 1.dp, accent.copy(alpha = if (active) 0.9f else 0.45f), shape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (active) selected = true }
            .padding(horizontal = if (compact) 8.dp else 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        leading?.invoke(this)
        ButtonLabel(text, accent, if (compact) 0.8.sp else 1.4.sp)
    }
}

/** Small uppercase label used above sections. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = Palette.Gold) {
    Text(text.uppercase(), modifier = modifier, style = MaterialTheme.typography.labelMedium, color = color)
}

/** Rounded translucent panel. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    borderColor: Color = Palette.StrokeSoft,
    background: Color = Color.White.copy(alpha = 0.035f),
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape),
        content = content,
    )
}

@Composable
fun PlayerDot(index: Int, modifier: Modifier = Modifier, size: Dp = 10.dp) {
    Box(modifier.size(size).background(Palette.player(index), CircleShape))
}

/** Avatar circle with the player's initial. */
@Composable
fun PlayerAvatar(name: String, index: Int, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val c = Palette.player(index)
    Box(
        modifier
            .size(size)
            .background(Brush.linearGradient(listOf(c, c.copy(alpha = 0.55f))), CircleShape)
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val fs = with(LocalDensity.current) { (size * 0.46f).toSp() }
        Text(
            name.trim().take(1).uppercase().ifEmpty { "?" },
            style = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Black, fontSize = fs, lineHeight = fs, color = Palette.Ink, textAlign = TextAlign.Center),
        )
    }
}

/**
 * Remaining milliseconds until [endsAtUptime] (SystemClock.elapsedRealtime based), updated each frame.
 * Returns null when there is no deadline.
 */
@Composable
fun rememberRemainingMillis(endsAtUptime: Long?): Long? {
    if (endsAtUptime == null) return null
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(endsAtUptime) {
        while (true) {
            withFrameMillis { now = SystemClock.elapsedRealtime() }
            if (now >= endsAtUptime) break
        }
    }
    return (endsAtUptime - now).coerceAtLeast(0)
}

/** Circular countdown. Turns crimson for the final [warnSeconds]. */
@Composable
fun TimerRing(
    remainingMillis: Long,
    totalMillis: Long,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    warnSeconds: Int = 5,
) {
    val fraction = if (totalMillis <= 0) 0f else (remainingMillis.toFloat() / totalMillis).coerceIn(0f, 1f)
    val secs = ((remainingMillis + 999) / 1000).toInt()
    val warn = secs <= warnSeconds
    val color = if (warn) Palette.Ember else Palette.Gold
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = this.size.minDimension * 0.075f
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(Color.White.copy(alpha = 0.08f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(
                color,
                -90f,
                360f * fraction,
                false,
                Offset(inset, inset),
                arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        val fs = with(LocalDensity.current) { (size * 0.36f).toSp() }
        Text(
            "$secs",
            style = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Black, fontSize = fs, lineHeight = fs),
            color = if (warn) Palette.Ember else Palette.Text,
            modifier = Modifier.semantics { contentDescription = "$secs seconds left" },
        )
    }
}

/** Thin progress line for timers in tight spaces. */
@Composable
fun TimerBar(fraction: Float, warn: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(3.dp)
                .background(if (warn) Palette.Ember else Palette.Gold, CircleShape),
        )
    }
}

/** Pill-shaped tag. */
@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false) {
    Box(
        modifier
            .clip(CircleShape)
            .background(if (filled) color else color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = if (filled) 0f else 0.4f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (filled) Palette.Ink else color,
        )
    }
}

/** Ornamental divider: line · diamond · line. */
@Composable
fun OrnamentDivider(modifier: Modifier = Modifier, color: Color = Palette.Gold.copy(alpha = 0.5f)) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, color))))
        Canvas(Modifier.padding(horizontal = 10.dp).size(8.dp)) {
            drawDiamond(color)
        }
        Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(color, Color.Transparent))))
    }
}

/** Vector crown, filled with the gold gradient. */
@Composable
fun CrownIcon(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = minOf(size.width / 100f, size.height / 90f)
        val ox = (size.width - 100f * s) / 2f
        val oy = (size.height - 90f * s) / 2f
        fun o(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(o(10f, 70f).x, o(10f, 70f).y)
            lineTo(o(6f, 26f).x, o(6f, 26f).y)
            lineTo(o(31f, 46f).x, o(31f, 46f).y)
            lineTo(o(50f, 12f).x, o(50f, 12f).y)
            lineTo(o(69f, 46f).x, o(69f, 46f).y)
            lineTo(o(94f, 26f).x, o(94f, 26f).y)
            lineTo(o(90f, 70f).x, o(90f, 70f).y)
            close()
        }
        val brush = Brush.verticalGradient(listOf(Palette.GoldBright, Palette.Gold, Palette.GoldDeep), startY = oy, endY = oy + 90f * s)
        drawPath(body, brush)
        drawRoundRect(brush, topLeft = o(10f, 75f), size = androidx.compose.ui.geometry.Size(80f * s, 11f * s), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * s))
        listOf(o(6f, 24f), o(50f, 9f), o(94f, 24f)).forEach { drawCircle(brush, 6.5f * s, it) }
        drawCircle(Palette.Crimson, 5f * s, o(50f, 56f))
    }
}

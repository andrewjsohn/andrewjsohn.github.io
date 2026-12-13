package com.andrewjsohn.malpan.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.andrewjsohn.malpan.data.Pain.BodyView
import com.andrewjsohn.malpan.data.Pain.DeviceKind
import com.andrewjsohn.malpan.data.Pain.Side
import com.andrewjsohn.malpan.data.Pain.Spot
import com.andrewjsohn.malpan.data.Pain.Zone

/**
 * The body figure is drawn in a 100 × 240 box, facing the viewer, with the patient's RIGHT at x < 50 (as a person
 * lying in bed looks to someone standing at the foot of it). The back view and the mirror setting flip it.
 */
object Body {
    const val W = 100f
    const val H = 240f
    val WHOLE = Rect(0f, 0f, W, H)
    val HEAD_CROP = Rect(30f, 0f, 70f, 46f)

    enum class Shape { OVAL, ROUND, RECT }

    /** A zone's outline in the front-view box (patient's right on the left). */
    fun zoneShape(zone: Zone): Pair<Rect, Shape> = when (zone) {
        Zone.HEAD, Zone.OCCIPUT -> Rect(38f, 2f, 62f, 30f) to Shape.OVAL
        Zone.FOREHEAD -> Rect(40f, 3f, 60f, 12f) to Shape.OVAL
        Zone.EYE_R -> Rect(42f, 12f, 48f, 16f) to Shape.OVAL
        Zone.EYE_L -> Rect(52f, 12f, 58f, 16f) to Shape.OVAL
        Zone.EAR_R -> Rect(35f, 12f, 38f, 20f) to Shape.OVAL
        Zone.EAR_L -> Rect(62f, 12f, 65f, 20f) to Shape.OVAL
        Zone.NOSE -> Rect(48f, 15f, 52f, 21f) to Shape.OVAL
        Zone.MOUTH -> Rect(45f, 22f, 55f, 25f) to Shape.OVAL
        Zone.NECK_R -> Rect(44f, 30f, 48.5f, 41f) to Shape.RECT
        Zone.THROAT -> Rect(47.5f, 30f, 52.5f, 41f) to Shape.RECT
        Zone.NECK_L -> Rect(51.5f, 30f, 56f, 41f) to Shape.RECT
        Zone.NAPE -> Rect(44f, 30f, 56f, 41f) to Shape.RECT
        Zone.SHOULDER_R -> Rect(24f, 41f, 38f, 52f) to Shape.ROUND
        Zone.SHOULDER_L -> Rect(62f, 41f, 76f, 52f) to Shape.ROUND
        Zone.CHEST -> Rect(30f, 50f, 70f, 82f) to Shape.ROUND
        Zone.BELLY -> Rect(32f, 82f, 68f, 118f) to Shape.ROUND
        Zone.ARM_R -> Rect(10f, 46f, 24f, 128f) to Shape.ROUND
        Zone.ARM_L -> Rect(76f, 46f, 90f, 128f) to Shape.ROUND
        Zone.HAND_R -> Rect(10f, 128f, 24f, 142f) to Shape.OVAL
        Zone.HAND_L -> Rect(76f, 128f, 90f, 142f) to Shape.OVAL
        Zone.WRIST_R -> Rect(10f, 120f, 24f, 130f) to Shape.ROUND
        Zone.WRIST_L -> Rect(76f, 120f, 90f, 130f) to Shape.ROUND
        Zone.GROIN -> Rect(40f, 112f, 60f, 124f) to Shape.ROUND
        Zone.LEG_R -> Rect(31f, 120f, 48f, 222f) to Shape.ROUND
        Zone.LEG_L -> Rect(52f, 120f, 69f, 222f) to Shape.ROUND
        Zone.FOOT_R -> Rect(31f, 222f, 48f, 236f) to Shape.OVAL
        Zone.FOOT_L -> Rect(52f, 222f, 69f, 236f) to Shape.OVAL
        Zone.UPBACK_R -> Rect(30f, 50f, 43.3f, 82f) to Shape.RECT
        Zone.UPBACK_MID -> Rect(43.3f, 50f, 56.7f, 82f) to Shape.RECT
        Zone.UPBACK_L -> Rect(56.7f, 50f, 70f, 82f) to Shape.RECT
        Zone.LOWBACK_R -> Rect(32f, 82f, 44f, 112f) to Shape.RECT
        Zone.LOWBACK_MID -> Rect(44f, 82f, 56f, 112f) to Shape.RECT
        Zone.LOWBACK_L -> Rect(56f, 82f, 68f, 112f) to Shape.RECT
        Zone.BUTTOCK_R -> Rect(30f, 112f, 50f, 135f) to Shape.ROUND
        Zone.BUTTOCK_L -> Rect(50f, 112f, 70f, 135f) to Shape.ROUND
        Zone.SACRUM -> Rect(45f, 112f, 55f, 124f) to Shape.OVAL
        Zone.HEEL_R -> Rect(33f, 226f, 46f, 236f) to Shape.OVAL
        Zone.HEEL_L -> Rect(54f, 226f, 67f, 236f) to Shape.OVAL
        Zone.CLAVICLE_R -> Rect(35f, 50f, 47f, 58f) to Shape.OVAL
        Zone.CLAVICLE_L -> Rect(53f, 50f, 65f, 58f) to Shape.OVAL
        Zone.FLANK_R -> Rect(30f, 62f, 37f, 86f) to Shape.ROUND
        Zone.FLANK_L -> Rect(63f, 62f, 70f, 86f) to Shape.ROUND
        Zone.WHOLE -> Rect(10f, 2f, 90f, 236f) to Shape.RECT
    }

    /** True when the figure is drawn flipped left-right (the back view, or the mirror setting; both undo each other). */
    fun flipped(view: BodyView, mirror: Boolean) = (view == BodyView.BACK) xor mirror

    private fun flipX(r: Rect) = Rect(W - r.right, r.top, W - r.left, r.bottom)

    /** Where a zone is drawn in the 100 × 240 box, for a view and mirror setting. */
    fun zoneRect(zone: Zone, view: BodyView, mirror: Boolean): Rect =
        zoneShape(zone).first.let { if (flipped(view, mirror)) flipX(it) else it }

    /** Where a tube or line goes in (front-view box), on the patient's [side] (right when not known). */
    fun deviceAnchor(kind: DeviceKind, side: Side?): Offset {
        val right = when (kind.spot) {
            Spot.NECK_SIDE -> Offset(46f, 36f)
            Spot.THROAT -> Offset(50f, 37f)
            Spot.UNDER_CLAVICLE -> Offset(41f, 55f)
            Spot.ARM_HAND -> Offset(17f, 96f)
            Spot.WRIST -> Offset(17f, 125f)
            Spot.UPPER_ARM -> Offset(17f, 64f)
            Spot.FINGER -> Offset(17f, 140f)
            Spot.CHEST_SIDE -> Offset(33f, 74f)
            Spot.MOUTH -> Offset(50f, 23.5f)
            Spot.NOSE -> Offset(51f, 19f)
            Spot.GROIN -> Offset(50f, 119f)
            Spot.BELLY -> Offset(58f, 100f)
            Spot.CHEST -> Offset(42f, 62f)
            else -> Offset(50f, 60f)
        }
        return if (side == Side.LEFT && right.x != 50f && kind.sided) Offset(W - right.x, right.y) else right
    }

    /** Unflipped outline of the whole figure, as one path. */
    fun silhouette(): Path {
        val parts = listOf(
            Rect(38f, 2f, 62f, 30f) to Shape.OVAL,
            Rect(44f, 26f, 56f, 44f) to Shape.RECT,
            Rect(24f, 41f, 76f, 60f) to Shape.ROUND,
            Rect(30f, 45f, 70f, 124f) to Shape.ROUND,
            Rect(10f, 46f, 24f, 130f) to Shape.ROUND,
            Rect(76f, 46f, 90f, 130f) to Shape.ROUND,
            Rect(10f, 127f, 24f, 142f) to Shape.OVAL,
            Rect(76f, 127f, 90f, 142f) to Shape.OVAL,
            Rect(31f, 112f, 48f, 224f) to Shape.ROUND,
            Rect(52f, 112f, 69f, 224f) to Shape.ROUND,
            Rect(31f, 220f, 48f, 236f) to Shape.OVAL,
            Rect(52f, 220f, 69f, 236f) to Shape.OVAL,
        )
        var out = Path()
        for ((r, s) in parts) {
            val p = shapePath(r, s)
            out = Path().apply { op(out, p, PathOperation.Union) }
        }
        return out
    }

    fun shapePath(r: Rect, s: Shape): Path = Path().apply {
        when (s) {
            Shape.OVAL -> addOval(r)
            Shape.RECT -> addRect(r)
            Shape.ROUND -> addRoundRect(RoundRect(r, CornerRadius(minOf(r.width, r.height) / 2f)))
        }
    }
}

/**
 * A small drawing of his body with [highlight] filled in, and a tube going in where [device] is, for recognition:
 * the words on the key say where. [crop] picks part of the 100 × 240 box ([Body.HEAD_CROP] for the head), null for
 * the whole body. [outline] is the key's text colour (so it works in the dark theme), [hot] the highlight colour.
 */
@Composable
fun BodyFigure(
    view: BodyView,
    highlight: Set<Zone>,
    device: DeviceKind?,
    deviceSide: Side?,
    crop: Rect?,
    mirror: Boolean,
    outline: Color,
    hot: Color,
    modifier: Modifier = Modifier,
) {
    val silhouette = remember { Body.silhouette() }
    Canvas(modifier) {
        val c = crop ?: Body.WHOLE
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val s = minOf(size.width / c.width, size.height / c.height)
        val ox = (size.width - c.width * s) / 2f
        val oy = (size.height - c.height * s) / 2f
        val flip = Body.flipped(view, mirror)
        withTransform({
            translate(ox, oy)
            scale(s, s, pivot = Offset.Zero)
            translate(-c.left, -c.top)
            if (flip) scale(-1f, 1f, pivot = Offset(Body.W / 2f, 0f))
        }) {
            clipRect(c.left, c.top, c.right, c.bottom) {
                drawFigure(silhouette, view, highlight, device, deviceSide, outline, hot, s)
            }
        }
    }
}

private fun DrawScope.drawFigure(
    silhouette: Path, view: BodyView, highlight: Set<Zone>, device: DeviceKind?, deviceSide: Side?, outline: Color, hot: Color, s: Float,
) {
    val unit = 1f / s // one pixel, in box units
    drawPath(silhouette, outline.copy(alpha = 0.10f))
    // Face on the front, a spine on the back: which way he faces at a glance.
    if (view == BodyView.FRONT) {
        drawOval(outline.copy(alpha = 0.35f), Offset(43f, 13f), Size(4f, 2.5f))
        drawOval(outline.copy(alpha = 0.35f), Offset(53f, 13f), Size(4f, 2.5f))
        drawLine(outline.copy(alpha = 0.35f), Offset(46.5f, 23.5f), Offset(53.5f, 23.5f), strokeWidth = 1.2f)
    } else {
        drawLine(outline.copy(alpha = 0.3f), Offset(50f, 46f), Offset(50f, 112f), strokeWidth = 1.2f)
        drawOval(outline.copy(alpha = 0.18f), Offset(39f, 2f), Size(22f, 14f))
    }
    drawPath(silhouette, outline.copy(alpha = 0.55f), style = Stroke(2.5.dp.toPx() * unit))
    for (z in highlight) {
        val (r, shape) = Body.zoneShape(z)
        if (z == Zone.WHOLE) {
            drawPath(silhouette, hot.copy(alpha = 0.75f))
            continue
        }
        val path = Body.shapePath(r, shape)
        drawPath(path, hot.copy(alpha = 0.9f))
        drawPath(path, hot, style = Stroke(1.5.dp.toPx() * unit))
        // Small areas (an eye, an ear, a side of the neck) get a ring around them too, so they can be seen.
        val minPx = 16.dp.toPx()
        if (minOf(r.width, r.height) * s < minPx) {
            drawCircle(hot, radius = 10.dp.toPx() * unit, center = r.center, style = Stroke(3.dp.toPx() * unit))
        }
    }
    if (device != null) {
        val sides = if (device.sided && deviceSide == null) listOf(Side.RIGHT, Side.LEFT) else listOf(deviceSide)
        for (sd in sides) drawDevice(Body.deviceAnchor(device, sd), unit)
    }
}

private val DEVICE_ORANGE = Color(0xFFFF8F00)

/** An orange dot where the line goes in and a short tube curving away from the body. */
private fun DrawScope.drawDevice(at: Offset, unit: Float) {
    val dir = when {
        at.x < 50f -> -1f
        at.x > 50f -> 1f
        else -> 1f
    }
    val tube = Path().apply {
        moveTo(at.x, at.y)
        cubicTo(at.x + dir * 5f, at.y - 6f, at.x + dir * 9f, at.y + 2f, at.x + dir * 14f, at.y - 5f)
    }
    drawPath(tube, Color.White, style = Stroke(5.dp.toPx() * unit))
    drawPath(tube, DEVICE_ORANGE, style = Stroke(3.dp.toPx() * unit))
    val r = maxOf(3f, 5.dp.toPx() * unit)
    drawCircle(Color.White, radius = r + 1.5.dp.toPx() * unit, center = at)
    drawCircle(DEVICE_ORANGE, radius = r, center = at)
}

package app.switchback.compass

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import app.switchback.engine.Angles
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.Palette
import kotlin.math.hypot

/** Dial geometry is drawn in the prototype's 320 x 320 SVG units and scaled to fit. */
private const val VB = 320f
private const val C = 160f

/** Touches at least this far from the centre (in dial units) grab the bezel ring. */
private const val RING_RADIUS = 100f

private val UnitDensity = Density(1f, 1f)

/**
 * The baseplate compass dial from the prototype's `buildDial`: a rotating card with ticks, numbers
 * and cardinal letters, the target marker riding on the bezel, a fixed lubber line and direction of
 * travel arrow.
 *
 * Drag the outer ring to set the target. With no compass sensor, drag the centre to turn the card.
 */
@Composable
fun CompassDial(
    palette: Palette,
    heading: Double,
    target: Double,
    locked: Boolean,
    onHeading: Boolean,
    manualTurn: Boolean,
    onRingDrag: (Double) -> Unit,
    onRingRelease: () -> Unit,
    onCenterDrag: (Double) -> Unit,
    onLockedTouch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val lockedNow by rememberUpdatedState(locked)
    val manualNow by rememberUpdatedState(manualTurn)
    val ringDrag by rememberUpdatedState(onRingDrag)
    val ringRelease by rememberUpdatedState(onRingRelease)
    val centerDrag by rememberUpdatedState(onCenterDrag)
    val lockedTouch by rememberUpdatedState(onLockedTouch)

    Canvas(
        modifier
            .semantics { contentDescription = "Compass dial" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val k = size.width / VB
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    fun angleOf(p: Offset) = Angles.bearing((p.x - cx).toDouble(), (p.y - cy).toDouble())
                    val rad = hypot(down.position.x - cx, down.position.y - cy) / k
                    val ring = rad >= RING_RADIUS
                    if (ring && lockedNow) {
                        lockedTouch()
                        return@awaitEachGesture
                    }
                    if (!ring && !manualNow) return@awaitEachGesture
                    down.consume()
                    var last = angleOf(down.position)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        if (ch.positionChange() != Offset.Zero) {
                            val a = angleOf(ch.position)
                            val d = Angles.diff(last, a)
                            last = a
                            if (ring) ringDrag(d) else centerDrag(d)
                            ch.consume()
                        }
                    }
                    if (ring) ringRelease()
                }
            },
    ) {
        val k = size.minDimension / VB
        scale(k, pivot = Offset.Zero) {
            drawDial(palette, measurer, heading, target, locked, onHeading)
        }
    }
}

private fun DrawScope.drawDial(
    p: Palette,
    tm: TextMeasurer,
    heading: Double,
    target: Double,
    locked: Boolean,
    onHeading: Boolean,
) {
    val center = Offset(C, C)
    // Housing
    drawCircle(p.surface, 157f, center)
    drawCircle(p.line, 157f, center, style = Stroke(2f))

    rotate(-heading.toFloat(), pivot = center) {
        drawCircle(p.surface2, 150f, center)
        drawCircle(p.surface, 114f, center)
        drawCircle(p.line, 114f, center, style = Stroke(1f))

        for (d in 0 until 360 step 5) {
            val len = if (d % 30 == 0) 13f else if (d % 10 == 0) 9f else 5f
            val major = d % 30 == 0
            rotate(d.toFloat(), pivot = center) {
                drawLine(
                    if (major) p.ink else p.ink2, Offset(C, 12f), Offset(C, 12f + len),
                    strokeWidth = if (major) 2f else 1.2f,
                )
            }
        }
        for (d in 30 until 360 step 30) {
            if (d % 90 == 0) continue
            rotate(d.toFloat(), pivot = center) {
                text(tm, d.toString(), 12f, FontWeight.SemiBold, p.ink2, baselineY = 42f)
            }
        }
        listOf("N" to 0, "E" to 90, "S" to 180, "W" to 270).forEach { (l, d) ->
            rotate(d.toFloat(), pivot = center) {
                text(tm, l, 24f, FontWeight.Bold, if (l == "N") p.accent else p.ink, baselineY = 78f)
            }
        }
        listOf(45, 135, 225, 315).forEach { d ->
            rotate(d.toFloat(), pivot = center) { drawCircle(p.ink2, 3f, Offset(C, 68f)) }
        }

        // Target marker on the bezel: two lume bars and a dashed guide line. Hollow while unlocked.
        rotate(target.toFloat(), pivot = center) {
            glow(p) {
                drawLine(
                    p.lume.copy(alpha = .8f), Offset(C, 44f), Offset(C, 132f), strokeWidth = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 5f)),
                )
                for (x in listOf(149f, 165f)) {
                    if (locked) {
                        drawRoundRect(p.lume, Offset(x, 8f), Size(6f, 22f), CornerRadius(3f))
                    } else {
                        drawRoundRect(p.lume, Offset(x, 8f), Size(6f, 22f), CornerRadius(3f), style = Stroke(1.8f))
                    }
                }
            }
        }
    }

    // Fixed parts: lubber index, direction-of-travel line and arrow, pivot.
    drawPath(Path().apply { moveTo(151f, 1f); lineTo(169f, 1f); lineTo(160f, 15f); close() }, if (onHeading) p.good else p.accent)
    drawLine(
        p.ink.copy(alpha = .55f), Offset(C, 70f), Offset(C, 262f), strokeWidth = 1.5f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 5f)), cap = StrokeCap.Butt,
    )
    drawPath(Path().apply { moveTo(160f, 54f); lineTo(150f, 74f); lineTo(170f, 74f); close() }, p.ink)
    drawCircle(p.ink, 6f, center)
}

/** In dark mode the lume glows, like the prototype's drop-shadow filter. */
private inline fun DrawScope.glow(p: Palette, block: DrawScope.() -> Unit) {
    if (p.dark) {
        drawIntoCanvas { canvas ->
            val paint = android.graphics.Paint().apply {
                color = p.lume.copy(alpha = .6f).toArgb()
                maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
                style = android.graphics.Paint.Style.FILL
            }
            canvas.nativeCanvas.drawRoundRect(147f, 6f, 157f, 32f, 4f, 4f, paint)
            canvas.nativeCanvas.drawRoundRect(163f, 6f, 173f, 32f, 4f, 4f, paint)
        }
    }
    block()
}

private fun DrawScope.text(
    tm: TextMeasurer,
    s: String,
    sizeUnits: Float,
    weight: FontWeight,
    color: Color,
    baselineY: Float,
) {
    // Measured at density 1 so one sp is one dial unit; the surrounding scale() sizes it on screen.
    val style = TextStyle(fontFamily = BarlowCondensed, fontWeight = weight, fontSize = sizeUnits.sp, color = color)
    val layout = tm.measure(s, style, density = UnitDensity)
    drawText(layout, topLeft = Offset(C - layout.size.width / 2f, baselineY - layout.firstBaseline))
}

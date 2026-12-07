package app.switchback.compass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.map.Flow
import app.switchback.map.FlowStep
import app.switchback.ui.ButtonRow
import app.switchback.ui.SbButton
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.exp


private const val FIGURE8 =
    "M100 40 C125 8 175 8 175 40 C175 72 125 72 100 40 C75 8 25 8 25 40 C25 72 75 72 100 40Z"

/** Calibration on its own, as on the compass screen. */
@Composable
fun CalibrationOverlay(reducedMotion: Boolean, onFinish: () -> Unit) {
    GuidedFlowOverlay(Flow(listOf(FlowStep.figure8()), onDone = onFinish), reducedMotion, fixes = { null }, onClose = {})
}

/**
 * The prototype's guided steps overlay (`runFlow`): a card with a step count, title, animation, body and a
 * progress bar. Auto steps advance on their own when the bar fills; others enable Continue. [fixes] reports
 * (count, averaged accuracy) of fixes gathered so far, for the hold-still step.
 */
@Composable
fun GuidedFlowOverlay(flow: Flow, reducedMotion: Boolean, fixes: () -> Pair<Int, Double>?, onClose: () -> Unit) {
    val p = LocalPalette.current
    var index by remember(flow) { mutableIntStateOf(0) }
    val step = flow.steps.getOrNull(index) ?: return
    val progress = remember(flow, index) { Animatable(0f) }

    fun next() {
        var i = index + 1
        while (i < flow.steps.size && flow.steps[i].skipIf?.invoke() == true) i++
        if (i >= flow.steps.size) {
            onClose()
            flow.onDone()
        } else index = i
    }

    LaunchedEffect(flow, index) {
        progress.animateTo(1f, tween(step.durationMs.toInt().coerceAtLeast(1), easing = LinearEasing))
        if (step.auto) {
            kotlinx.coroutines.delay(450)
            next()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x8C080E0A))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.surface)
                .semantics { paneTitle = step.title }
                .padding(18.dp),
        ) {
            step.step?.let { (i, n) ->
                Text("Step $i of $n", style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.accent))
            }
            Text(
                step.title, Modifier.padding(top = 2.dp, bottom = 6.dp),
                style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 27.sp, color = p.ink),
            )
            val vis = Modifier.fillMaxWidth().height(124.dp)
            when (step.kind) {
                FlowStep.Kind.Figure8 -> FigureEight(reducedMotion, vis)
                FlowStep.Kind.Still -> HoldStill(progress.value, fixes(), vis)
                FlowStep.Kind.Walk -> WalkOut(reducedMotion, vis)
            }
            Text(step.body, Modifier.padding(top = 6.dp, bottom = 12.dp), style = TextStyle(fontFamily = Barlow, fontSize = 16.sp, color = p.ink2))
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(p.line)) {
                Box(Modifier.fillMaxWidth(progress.value).height(5.dp).background(p.accent))
            }
            if (!step.auto) {
                ButtonRow(Modifier.padding(top = 14.dp)) {
                    if (step.skippable) SbButton("Skip", ::next, Modifier.weight(1f))
                    else SbButton("Cancel", { onClose(); flow.onCancel() }, Modifier.weight(1f))
                    SbButton(step.cta, ::next, Modifier.weight(1f), primary = true, enabled = progress.value >= 1f)
                }
            } else {
                // Accept whatever accuracy the fixes so far give, instead of waiting out the timer.
                val f = fixes()
                ButtonRow(Modifier.padding(top = 14.dp)) {
                    SbButton("Cancel", { onClose(); flow.onCancel() }, Modifier.weight(.8f))
                    SbButton(
                        if (f != null && f.first > 0) "Accept ±${"%.1f".format(f.second)} m" else "Waiting for GPS…",
                        ::next, Modifier.weight(1.4f), primary = true, enabled = f == null || f.first > 0,
                    )
                }
            }
        }
    }
}

@Composable
private fun FigureEight(reducedMotion: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val path = remember { PathParser().parsePathString(FIGURE8).toPath() }
    val measure = remember { PathMeasure().apply { setPath(path, false) } }
    val t by rememberInfiniteTransition(label = "f8").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "f8t",
    )
    Canvas(modifier) {
        val k = size.height / 80f
        translate(left = (size.width - 200f * k) / 2f) {
            scale(k, pivot = Offset.Zero) {
                drawPath(path, p.line, style = Stroke(3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f))))
                val d = if (reducedMotion) 0f else t * measure.length
                val pos = if (reducedMotion) Offset(175f, 40f) else measure.getPosition(d)
                val tan = measure.getTangent(d)
                val angle = if (reducedMotion) 0f else Math.toDegrees(atan2(tan.y, tan.x).toDouble()).toFloat()
                rotate(angle, pivot = pos) {
                    drawRoundRect(p.accent, Offset(pos.x - 7f, pos.y - 11f), Size(14f, 22f), CornerRadius(3f))
                }
            }
        }
    }
}

/** Countdown ring with seconds left and the accuracy gained so far (`VIS.still`). */
@Composable
private fun HoldStill(k: Float, fixes: Pair<Int, Double>?, modifier: Modifier) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val (n, acc) = fixes ?: (Math.round(20 * k).toInt() to 2.8 + 9 * exp(-4.0 * k))
    Canvas(modifier) {
        val unit = size.height / 120f
        translate(left = (size.width - size.height) / 2f) {
            scale(unit, pivot = Offset.Zero) {
                val c = Offset(60f, 60f)
                drawCircle(p.line, 50f, c, style = Stroke(8f))
                drawArc(p.accent, -90f, 360f * k, false, Offset(10f, 10f), Size(100f, 100f), style = Stroke(8f, cap = StrokeCap.Round))
                val one = Density(1f, 1f)
                val sec = tm.measure("${ceil(20 * (1 - k)).toInt()}", TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = p.ink), density = one)
                drawText(sec, topLeft = Offset(60f - sec.size.width / 2f, 64f - sec.firstBaseline))
                val a = tm.measure("±${"%.1f".format(acc)} m, $n fixes", TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = p.ink2), density = one)
                drawText(a, topLeft = Offset(60f - a.size.width / 2f, 86f - a.firstBaseline))
            }
        }
    }
}

/** A dot walking 20 ft out from the junction and back (`VIS.walk`). */
@Composable
private fun WalkOut(reducedMotion: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val t by rememberInfiniteTransition(label = "walk").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "walkt",
    )
    Canvas(modifier) {
        val unit = size.height / 80f
        translate(left = (size.width - 220f * unit) / 2f) {
            scale(unit, pivot = Offset.Zero) {
                drawPath(PathParser().parsePathString("M10 75 L40 40 L10 5").toPath(), p.ink2, style = Stroke(4f, cap = StrokeCap.Round))
                drawLine(p.ink2, Offset(49f, 40f), Offset(205f, 40f), 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f)))
                drawCircle(p.surface, 9f, Offset(40f, 40f))
                drawCircle(p.ink, 9f, Offset(40f, 40f), style = Stroke(2.5f))
                val label = tm.measure("about 20 ft", TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink2), density = Density(1f, 1f))
                drawText(label, topLeft = Offset(150f - label.size.width / 2f, 68f - label.firstBaseline))
                val f = if (reducedMotion) 1f else if (t < .5f) t * 2 else (1 - t) * 2
                drawCircle(p.accent, 7f, Offset(40f + 110f * f, 40f))
            }
        }
    }
}


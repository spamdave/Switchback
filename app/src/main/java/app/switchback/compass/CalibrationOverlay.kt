package app.switchback.compass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.ui.ButtonRow
import app.switchback.ui.SbButton
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette
import kotlin.math.atan2

private const val FIGURE8 =
    "M100 40 C125 8 175 8 175 40 C175 72 125 72 100 40 C75 8 25 8 25 40 C25 72 75 72 100 40Z"

/**
 * The prototype's figure-8 calibration step (`F8_STEP`): a phone glyph traces an infinity sign while a
 * 4 second bar fills. Done unlocks when the bar is full; Skip ends it straight away. Both finish the flow.
 */
@Composable
fun CalibrationOverlay(reducedMotion: Boolean, onFinish: () -> Unit) {
    val p = LocalPalette.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(4000, easing = LinearEasing)) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x8C080E0A))
            // Swallow taps on the scrim without merging the card's semantics into it.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(p.surface)
                .semantics { paneTitle = "Calibrate the compass" }
                .padding(18.dp),
        ) {
            Text(
                "Calibrate the compass",
                Modifier.padding(top = 2.dp, bottom = 6.dp),
                style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 27.sp, color = p.ink),
            )
            FigureEight(reducedMotion, Modifier.fillMaxWidth().height(124.dp))
            Text(
                "Wave your phone in a figure-8, like an infinity sign, three or four times. " +
                    "This resets the compass so headings stay true.",
                Modifier.padding(top = 6.dp, bottom = 12.dp),
                style = TextStyle(fontFamily = Barlow, fontSize = 16.sp, color = p.ink2),
            )
            Box(
                Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(p.line),
            ) {
                Box(Modifier.fillMaxWidth(progress.value).height(5.dp).background(p.accent))
            }
            ButtonRow(Modifier.padding(top = 14.dp)) {
                SbButton("Skip", onFinish, Modifier.weight(1f))
                SbButton("Done", onFinish, Modifier.weight(1f), primary = true, enabled = progress.value >= 1f)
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

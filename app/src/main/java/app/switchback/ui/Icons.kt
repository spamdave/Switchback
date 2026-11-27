package app.switchback.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The prototype's inline SVG icons (24 x 24, stroked with currentColor; tinted by Icon). */
object SbIcons {
    private fun icon(
        name: String,
        strokeWidth: Float,
        stroked: List<String>,
        filled: List<String> = emptyList(),
        round: Boolean = true,
    ) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        stroked.forEach {
            addPath(
                PathParser().parsePathString(it).toNodes(),
                stroke = SolidColor(Color.Black), strokeLineWidth = strokeWidth,
                strokeLineCap = if (round) StrokeCap.Round else StrokeCap.Butt,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        filled.forEach { addPath(PathParser().parsePathString(it).toNodes(), fill = SolidColor(Color.Black)) }
    }.build()

    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"

    val Brand = icon("brand", 2.4f, listOf("M4 20 L10 14 L7 11 L14 4 L20 10"))

    val Sun = icon(
        "sun", 2f,
        listOf(circle(12f, 12f, 4f), "M12 2v2M12 20v2M2 12h2M20 12h2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"),
    )

    val Moon = icon("moon", 2f, listOf("M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z"), round = false)

    val TabCompass = icon("compass", 2f, listOf(circle(12f, 12f, 9.5f)), listOf("M12 5 L14.5 12 L12 19 L9.5 12 Z"), round = false)

    val TabMap = icon("map", 2f, listOf("M3 6l6-2 6 2 6-2v14l-6 2-6-2-6 2z", "M9 4v14M15 6v14"), round = false)

    val Locate = icon("locate", 2f, listOf(circle(12f, 12f, 4f), "M12 2v4M12 18v4M2 12h4M18 12h4"))

    val TabProfile = icon("profile", 2f, listOf(circle(12f, 8f, 4f), "M4 21c1.5-4 4.5-6 8-6s6.5 2 8 6"))
}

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

    val Arrow = icon("arrow", 0f, emptyList(), listOf("M12 3l6 8h-4v10h-4V11H6z"))

    /** Start hike: ring with a filled dot. */
    val Record = icon("record", 2f, listOf(circle(12f, 12f, 10f)), listOf(circle(12f, 12f, 5f)))

    val Diamond = icon("diamond", 2f, listOf("M12 3l9 9-9 9-9-9z"), round = false)

    val StubIcon = icon("stub", 2f, listOf(circle(5f, 19f, 2.5f), "M7 17l8-8", "M12 6h6v6"))

    val Tree = icon("tree", 2f, listOf("M12 3l-5 8h3l-4 6h12l-4-6h3z", "M12 17v4"))

    val StopIcon = icon("stop", 0f, emptyList(), listOf("M8 6h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z"))

    /** Settings cog (Feather icons, MIT). */
    val Gear = icon(
        "gear", 2f,
        listOf(
            circle(12f, 12f, 3f),
            "M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z",
        ),
    )

    val TabProfile = icon("profile", 2f, listOf(circle(12f, 8f, 4f), "M4 21c1.5-4 4.5-6 8-6s6.5 2 8 6"))
}

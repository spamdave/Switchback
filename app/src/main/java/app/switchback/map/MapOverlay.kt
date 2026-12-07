package app.switchback.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.switchback.engine.trailnet.Geometry
import app.switchback.engine.trailnet.Edge
import app.switchback.engine.trailnet.EdgeKind
import app.switchback.engine.trailnet.LocalProjection
import app.switchback.engine.trailnet.Node
import app.switchback.engine.trailnet.TrailNetwork
import app.switchback.engine.track.TrackPoint
import app.switchback.record.RecMark
import app.switchback.record.RecStub
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.Palette
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/**
 * Local metres to screen pixels for the current camera, the prototype's `toS`. Calibrated from three
 * projections around the camera target each frame, so drawing thousands of points needs no native calls.
 */
class ScreenMap(private val cx: Float, private val cy: Float, private val x0: Double, private val y0: Double, val sx: Double, val sy: Double, val density: Float) {
    fun toS(x: Double, y: Double) = Offset((cx + (x - x0) * sx).toFloat(), (cy + (y - y0) * sy).toFloat())

    /** The prototype's view.s: CSS pixels (dp) per metre, for its zoom-dependent sizes. */
    val s: Double get() = sx / density

    companion object {
        fun of(map: MapLibreMap, proj: LocalProjection, density: Float): ScreenMap? {
            val t = map.cameraPosition.target ?: return null
            val d = 0.001
            val c = map.projection.toScreenLocation(t)
            val e = map.projection.toScreenLocation(LatLng(t.latitude, t.longitude + d))
            val n = map.projection.toScreenLocation(LatLng(t.latitude + d, t.longitude))
            val o = proj.toXY(t.latitude, t.longitude)
            val ex = proj.toXY(t.latitude, t.longitude + d)
            val ny = proj.toXY(t.latitude + d, t.longitude)
            val sx = (e.x - c.x) / (ex.x - o.x)
            val sy = (n.y - c.y) / (ny.y - o.y)
            if (!sx.isFinite() || !sy.isFinite()) return null
            return ScreenMap(c.x, c.y, o.x, o.y, sx, sy, density)
        }
    }
}


private fun DrawScope.polyline(pts: List<Offset>, color: Color, width: Float, dash: FloatArray? = null, alpha: Float = 1f) {
    if (pts.size < 2) return
    val path = Path().apply { moveTo(pts[0].x, pts[0].y); for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y) }
    drawPath(
        path, color, alpha = alpha,
        style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash?.let { PathEffect.dashPathEffect(it) }),
    )
}

/** One stretch of track, with a halo unless dashed (`drawTrack`). */
fun DrawScope.drawTrack(sm: ScreenMap, p: Palette, pts: List<TrackPoint>, from: Int, to: Int, color: Color, w: Float, dash: FloatArray?, halo: Boolean = dash == null) {
    if (to - from < 1) return
    val d = density
    val s = (from..to).map { sm.toS(pts[it].x, pts[it].y) }
    if (halo) polyline(s, p.halo, (w + 3) * d)
    polyline(s, color, w * d, dash?.map { it * d }?.toFloatArray())
}

/** A track split into trail and bushwhack stretches (`drawRuns`). */
fun DrawScope.drawRuns(sm: ScreenMap, p: Palette, pts: List<TrackPoint>, from: Int = 0, to: Int = pts.size - 1, color: Color = p.accent, w: Float = 4f) {
    if (to - from < 1) return
    var s = from
    var cur = pts[from + 1].bw
    for (i in from + 2..to) {
        val b = pts[i].bw
        if (b != cur) {
            drawTrack(sm, p, pts, s, i - 1, if (cur) p.past else color, if (cur) w + 1 else w, if (cur) floatArrayOf(1f, 8f) else null, true)
            s = i - 1
            cur = b
        }
    }
    drawTrack(sm, p, pts, s, to, if (cur) p.past else color, if (cur) w + 1 else w, if (cur) floatArrayOf(1f, 8f) else null, true)
}

/** Glow under stretches of a recording that are new trail (`drawUnlock`). */
fun DrawScope.drawUnlock(sm: ScreenMap, p: Palette, pts: List<TrackPoint>) {
    val path = Path()
    var on = false
    for (i in 1 until pts.size) {
        val q = pts[i]
        if (!q.known && !q.bw) {
            val a = sm.toS(pts[i - 1].x, pts[i - 1].y)
            val b = sm.toS(q.x, q.y)
            if (!on) { path.moveTo(a.x, a.y); on = true }
            path.lineTo(b.x, b.y)
        } else on = false
    }
    drawPath(path, p.lume, alpha = .55f, style = Stroke(13 * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Dashed arrow from a junction showing a side trail's direction (`drawStub`). */
fun DrawScope.drawStub(sm: ScreenMap, x: Double, y: Double, bearing: Double, color: Color) {
    val d = density
    val c = sm.toS(x, y)
    val r = Math.toRadians(bearing)
    val dx = sin(r).toFloat()
    val dy = -cos(r).toFloat()
    val l = 26 * d
    drawLine(color, Offset(c.x + dx * 8 * d, c.y + dy * 8 * d), Offset(c.x + dx * l, c.y + dy * l), 3 * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * d, 4 * d)))
    val ax = c.x + dx * (l + 5 * d)
    val ay = c.y + dy * (l + 5 * d)
    drawPath(
        Path().apply {
            moveTo(ax, ay)
            lineTo(ax - dx * 7 * d + dy * 4.5f * d, ay - dy * 7 * d - dx * 4.5f * d)
            lineTo(ax - dx * 7 * d - dy * 4.5f * d, ay - dy * 7 * d + dx * 4.5f * d)
            close()
        },
        color,
    )
}

/** Recorded intersection diamonds and stub arrows (`drawMarks`). */
fun DrawScope.drawMarks(sm: ScreenMap, p: Palette, marks: List<Pair<Double, Double>>, stubs: List<Triple<Double, Double, Double>>, color: Color = p.accent) {
    for ((x, y, b) in stubs) drawStub(sm, x, y, b, color)
    val d = density
    for ((x, y) in marks) {
        val c = sm.toS(x, y)
        rotate(45f, c) {
            drawRect(color, Offset(c.x - 6 * d, c.y - 6 * d), Size(12 * d, 12 * d))
            drawRect(p.surface, Offset(c.x - 6 * d, c.y - 6 * d), Size(12 * d, 12 * d), style = Stroke(2 * d))
        }
    }
}

fun RecMark.pair() = x to y
fun RecStub.triple() = Triple(x, y, bearing)

/** Start (green circle) and end (dark square) of a track (`endDot`). */
fun DrawScope.endDot(sm: ScreenMap, p: Palette, pt: TrackPoint, fill: Color, square: Boolean) {
    val d = density
    val c = sm.toS(pt.x, pt.y)
    if (square) {
        drawRect(fill, Offset(c.x - 7 * d, c.y - 7 * d), Size(14 * d, 14 * d))
        drawRect(p.surface, Offset(c.x - 7 * d, c.y - 7 * d), Size(14 * d, 14 * d), style = Stroke(2.5f * d))
    } else {
        drawCircle(fill, 7 * d, c)
        drawCircle(p.surface, 7 * d, c, style = Stroke(2.5f * d))
    }
}

private fun DrawScope.haloText(tm: TextMeasurer, text: String, center: Offset, style: TextStyle, halo: Color) {
    val layout = tm.measure(text, style)
    val tl = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f)
    drawText(layout, color = halo, topLeft = tl, drawStyle = Stroke(3.5f * density, join = StrokeJoin.Round))
    drawText(layout, topLeft = tl)
}

/**
 * The trail network (`drawNet`): edges colored by difficulty heading away from you, bushwhacks dotted,
 * the planned route highlighted with direction arrows, stubs, numbered junctions and trail names.
 */
fun DrawScope.drawNet(
    sm: ScreenMap,
    p: Palette,
    net: TrailNetwork,
    tm: TextMeasurer,
    me: app.switchback.engine.trailnet.XY?,
    dim: Boolean,
    highlight: Set<Edge>?,
    route: Route?,
    /** Trails you've walked yourself; community-only trails draw lighter and thinner. */
    mine: (Edge) -> Boolean = { true },
) {
    if (net.edges.isEmpty()) return
    val d = density
    val w = (sm.s * 7).coerceIn(3.0, 6.0).toFloat()
    for (e in net.edges) {
        val hl = highlight?.contains(e) == true
        val own = mine(e)
        val alpha = (if (dim || (highlight != null && !hl)) .45f else 1f) * (if (own || hl) 1f else .6f)
        val ew = if (own || hl) w else w * .7f
        val s = e.pts.map { sm.toS(it.x, it.y) }
        val bw = e.kind == EdgeKind.Bushwhack
        val dash = if (bw) floatArrayOf(1 * d, 10 * d) else null
        polyline(s, p.halo, (ew + if (hl) 8 else 5) * d, dash, alpha)
        if (hl) polyline(s, p.accent, (ew + 5) * d, null, alpha)
        val color = if (bw) p.past else p.difficulty(net.difficulty(e, net.awayFrom(e, me)))
        polyline(s, color, (if (bw) ew + 1 else ew) * d, dash, alpha)
    }
    route?.legs?.forEach { l ->
        val fwd = l.from === l.e.a
        val a = net.pointAlong(l.e, l.e.len / 2)
        val b = net.pointAlong(l.e, (l.e.len / 2 + if (fwd) 6 else -6).coerceIn(0.0, l.e.len))
        val c = sm.toS(a.x, a.y)
        val ang = Math.toDegrees(atan2(b.y - a.y, b.x - a.x)).toFloat()
        rotate(ang, c) {
            val tri = Path().apply { moveTo(c.x + 7 * d, c.y); lineTo(c.x - 5 * d, c.y - 6 * d); lineTo(c.x - 5 * d, c.y + 6 * d); close() }
            drawPath(tri, p.surface)
            drawPath(tri, p.accent, style = Stroke(2 * d))
        }
    }
    val q = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Palette.Unexplored)
    for (st in net.stubs) {
        drawStub(sm, st.node.x, st.node.y, st.bearing, Palette.Unexplored)
        val c = sm.toS(st.node.x, st.node.y)
        val r = Math.toRadians(st.bearing)
        haloText(tm, "?", Offset(c.x + sin(r).toFloat() * 44 * d, c.y - cos(r).toFloat() * 44 * d), q, p.halo)
    }
    val labelStyle = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 10.sp)
    for (n in net.nodes) {
        val c = sm.toS(n.x, n.y)
        if (net.degree(n) == 1 && !n.marked) {
            drawRect(p.surface, Offset(c.x - 4 * d, c.y - 4 * d), Size(8 * d, 8 * d))
            drawRect(p.ink, Offset(c.x - 4 * d, c.y - 4 * d), Size(8 * d, 8 * d), style = Stroke(2 * d))
            continue
        }
        val r = (if (n.marked) 8f else 6.5f) * d
        drawCircle(if (n.marked) p.ink else p.surface, r, c)
        drawCircle(if (n.marked) p.surface else p.ink, r, c, style = Stroke(2 * d))
        if (sm.s > .5) {
            val layout = tm.measure(n.label.toString(), labelStyle.copy(color = if (n.marked) p.surface else p.ink))
            drawText(layout, topLeft = Offset(c.x - layout.size.width / 2f, c.y - layout.size.height / 2f))
        }
    }
    if (sm.s > .9) {
        val nameStyle = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = p.ink)
        for (e in net.edges) {
            if (e.name.isEmpty()) continue
            val m = net.pointAlong(e, e.len / 2)
            val c = sm.toS(m.x, m.y)
            haloText(tm, e.name, Offset(c.x, c.y - 12 * d), nameStyle, p.halo)
        }
    }
}

sealed interface Hit {
    data class OnNode(val n: Node) : Hit
    data class OnEdge(val e: Edge) : Hit
}

/** What a tap at screen point [px],[py] lands on: a junction within 20 dp, else a trail within 14 dp (`netHit`). */
fun netHit(net: TrailNetwork, sm: ScreenMap, px: Float, py: Float): Hit? {
    val d = sm.density
    for (n in net.nodes) {
        val c = sm.toS(n.x, n.y)
        if (hypot(c.x - px, c.y - py) < 20 * d) return Hit.OnNode(n)
    }
    var best: Edge? = null
    var bd = 14.0 * d
    for (e in net.edges) {
        for (i in 1 until e.pts.size) {
            val a = sm.toS(e.pts[i - 1].x, e.pts[i - 1].y)
            val b = sm.toS(e.pts[i].x, e.pts[i].y)
            val dist = Geometry.distToSegment(px.toDouble(), py.toDouble(), a.x.toDouble(), a.y.toDouble(), b.x.toDouble(), b.y.toDouble())
            if (dist < bd) { bd = dist; best = e }
        }
    }
    return best?.let { Hit.OnEdge(it) }
}

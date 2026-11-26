package app.switchback.engine.trailnet

import app.switchback.engine.Angles
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Flat local projection around an origin, ported from the prototype's `toXY` / `toLL`.
 * x is metres east, y is metres south (screen style), matching every threshold in the trail engine.
 */
data class LatLon(val lat: Double, val lon: Double)

data class XY(val x: Double, val y: Double)

class LocalProjection(val origin: LatLon) {
    private val mPerDegLon = cos(origin.lat / Angles.R2D) * M_PER_DEG_LON_EQUATOR

    fun toXY(lat: Double, lon: Double): XY =
        XY((lon - origin.lon) * mPerDegLon, -(lat - origin.lat) * M_PER_DEG_LAT)

    fun toLatLon(x: Double, y: Double): LatLon =
        LatLon(origin.lat - y / M_PER_DEG_LAT, origin.lon + x / mPerDegLon)

    companion object {
        const val M_PER_DEG_LON_EQUATOR = 111320.0
        const val M_PER_DEG_LAT = 110540.0
    }
}

object Geometry {
    /** Distance from point p to segment ab, ported from the prototype's `dSeg`. */
    fun distToSegment(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val l = dx * dx + dy * dy
        val t = if (l != 0.0) (((px - ax) * dx + (py - ay) * dy) / l).coerceIn(0.0, 1.0) else 0.0
        return hypot(px - ax - t * dx, py - ay - t * dy)
    }
}

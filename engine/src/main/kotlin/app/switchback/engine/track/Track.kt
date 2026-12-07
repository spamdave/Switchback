package app.switchback.engine.track

import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * One recorded point in local metres (x east, y south) with seconds since the start.
 * [e] is elevation in metres; [known] says the point lay on already-mapped trail when recorded.
 */
data class TrackPoint(
    val x: Double,
    val y: Double,
    val t: Double,
    val e: Double,
    val bw: Boolean = false,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val known: Boolean = false,
    /** Raw readings behind [e] while recording: GPS height above sea level, its accuracy, barometric height. */
    val gps: Double? = null,
    val vacc: Double? = null,
    val baro: Double? = null,
)

/** Hike stats exactly as the prototype's `computeStats`. Distances in metres, times in seconds, speeds m/s. */
data class HikeStats(
    val dist: Double = 0.0,
    val total: Double = 0.0,
    val moving: Double = 0.0,
    val breaks: Double = 0.0,
    val gain: Double = 0.0,
    val loss: Double = 0.0,
    val high: Double = 0.0,
    val top: Double = 0.0,
    val avg: Double = 0.0,
    val mov: Double = 0.0,
    val bw: Double = 0.0,
)

object Track {
    /** Walking pace threshold: slower than this over 10 s counts as a break. */
    const val MOVING_MS = 0.45

    /** Distance only accumulates in steps of at least this, which filters GPS jitter. */
    const val DIST_STEP_M = 5.0

    /** Elevation changes smaller than this are noise. */
    const val ELEV_STEP_M = 4.0

    /** Average speed over the last [window] seconds ending at point [i] (`speedOver`). */
    fun speedOver(pts: List<TrackPoint>, i: Int, window: Double): Double {
        var j = i
        while (j > 0 && pts[i].t - pts[j].t < window) j--
        val dt = pts[i].t - pts[j].t
        return if (dt > 0) hypot(pts[i].x - pts[j].x, pts[i].y - pts[j].y) / dt else 0.0
    }

    fun currentSpeed(pts: List<TrackPoint>): Double = if (pts.size < 2) 0.0 else speedOver(pts, pts.size - 1, 10.0)

    /**
     * [elevStep] is the climb threshold: the prototype's 4 m suits barometric elevation; GPS-only
     * elevation needs [Elevation.GPS_STEP_M] (see [Elevation]).
     */
    fun stats(pts: List<TrackPoint>, a: Int = 0, b: Int = pts.size - 1, elevStep: Double = ELEV_STEP_M): HikeStats {
        if (b - a < 1) return HikeStats()
        val total = pts[b].t - pts[a].t
        var ref = pts[a].e
        var anchor = pts[a]
        var high = pts[a].e
        var dist = 0.0; var moving = 0.0; var gain = 0.0; var loss = 0.0; var top = 0.0; var bw = 0.0
        for (i in a + 1..b) {
            val p = pts[i]
            val dt = p.t - pts[i - 1].t
            var j = i
            while (j > a && p.t - pts[j].t < 10) j--
            val span = p.t - pts[j].t
            val vw = if (span > 0) hypot(p.x - pts[j].x, p.y - pts[j].y) / span else 0.0
            if (vw > MOVING_MS) {
                moving += dt
                val d = hypot(p.x - anchor.x, p.y - anchor.y)
                if (d >= DIST_STEP_M) {
                    dist += d
                    if (p.bw) bw += d
                    anchor = p
                }
            } else {
                anchor = p
            }
            if (vw > top) top = vw
            val df = p.e - ref
            if (df > elevStep) { gain += df; ref = p.e } else if (df < -elevStep) { loss -= df; ref = p.e }
            if (p.e > high) high = p.e
        }
        return HikeStats(
            dist = dist, total = total, moving = moving, breaks = total - moving, gain = gain, loss = loss,
            high = high, top = top, avg = if (total > 0) dist / total else 0.0,
            mov = if (moving > 0) dist / moving else 0.0, bw = bw,
        )
    }

    data class Drive(val at: Int, val top: Double)

    /**
     * Finds the drive home tacked onto a hike (`detectDrive`): faster than 5 m/s over 15 s after the first
     * 30 s, then walks back to where speed first rose above 2.5 m/s.
     */
    fun detectDrive(pts: List<TrackPoint>): Drive? {
        for (i in 1 until pts.size) {
            if (speedOver(pts, i, 15.0) > 5 && pts[i].t > 30) {
                var j = i
                while (j > 1 && speedOver(pts, j, 15.0) > 2.5) j--
                var top = 0.0
                for (k in i until pts.size) top = maxOf(top, speedOver(pts, k, 15.0))
                return Drive(j, top)
            }
        }
        return null
    }

    /** Keeps points 4 m or 30 s apart, plus every bushwhack on/off change and both ends (`simplify`). */
    fun simplify(pts: List<TrackPoint>): List<TrackPoint> {
        if (pts.size < 3) return pts.toList()
        val out = mutableListOf(pts[0])
        for (i in 1 until pts.size - 1) {
            val l = out.last()
            val p = pts[i]
            if (hypot(p.x - l.x, p.y - l.y) >= 4 || p.t - l.t >= 30 || p.bw != l.bw) out.add(p)
        }
        out.add(pts.last())
        return out
    }

    data class Fix(val x: Double, val y: Double, val acc: Double)

    data class Averaged(val x: Double, val y: Double, val acc: Double, val n: Int)

    /** Averages fixes taken while holding still. Accuracy improves with the square root of the count. */
    fun averageFixes(fixes: List<Fix>, fallback: Fix): Averaged {
        val f = fixes.ifEmpty { listOf(fallback) }
        val x = f.sumOf { it.x } / f.size
        val y = f.sumOf { it.y } / f.size
        val acc = f.sumOf { it.acc } / f.size / sqrt(f.size.toDouble())
        return Averaged(x, y, acc, f.size)
    }
}

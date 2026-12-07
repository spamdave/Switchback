package app.switchback.engine.track



/**
 * Turns raw per-fix altitude readings into a clean elevation profile.
 *
 * GPS height is far noisier than GPS position (often ±10–15 m, worse on water or under trees), so the
 * prototype's 4 m climb threshold counted noise as climbing. A barometer measures height changes to
 * about a foot, so when the phone has one its readings carry the shape of the profile and GPS only sets
 * the absolute level. Without one, GPS height is cleaned up instead: readings the phone flags as poor are
 * dropped, the rest go through a two-minute median, and climbs must exceed [GPS_STEP_M] to count.
 */
object Elevation {
    /** Climb threshold with barometric elevation (the prototype's value). */
    const val BARO_STEP_M = 4.0

    /** Climb threshold with GPS-only elevation: smaller wobbles are within GPS noise. */
    const val GPS_STEP_M = 10.0

    /** GPS altitude readings with a vertical accuracy worse than this are ignored. */
    const val MAX_VACC_M = 20.0

    /** Half-width of the GPS median window, seconds. */
    const val GPS_WINDOW_S = 60.0

    /** One reading: GPS altitude above sea level, its reported vertical accuracy, barometric altitude. */
    data class Sample(val t: Double, val gps: Double?, val vacc: Double? = null, val baro: Double? = null)

    enum class Source { Barometer, Gps, None }

    class Profile(val e: List<Double>, val source: Source) {
        /** The climb threshold that suits this profile's source. */
        val step: Double get() = if (source == Source.Barometer) BARO_STEP_M else GPS_STEP_M
        val hasAlt: Boolean get() = source != Source.None
    }

    fun profile(samples: List<Sample>): Profile {
        if (samples.isEmpty()) return Profile(emptyList(), Source.None)
        val baroCount = samples.count { it.baro != null }
        return when {
            baroCount >= samples.size / 2 && baroCount > 0 -> barometric(samples)
            samples.any { it.gps != null } -> gpsOnly(samples)
            else -> Profile(samples.map { 0.0 }, Source.None)
        }
    }

    private fun barometric(s: List<Sample>): Profile {
        val baro = fill(s.map { it.baro })
        // Weather shifts barometric altitude, so anchor it to sea level with the median GPS offset.
        val good = s.indices.filter { s[it].gps != null && (s[it].vacc ?: 0.0) <= MAX_VACC_M }
        val any = s.indices.filter { s[it].gps != null }
        val offset = median((good.ifEmpty { any }).map { s[it].gps!! - baro[it] }) ?: 0.0
        val e = baro.map { it + offset }
        // Light smoothing over ±2 readings for sensor jitter.
        val smoothed = e.indices.map { i -> (maxOf(0, i - 2)..minOf(e.size - 1, i + 2)).map { e[it] }.average() }
        return Profile(smoothed, Source.Barometer)
    }

    private fun gpsOnly(s: List<Sample>): Profile {
        val usable = s.map { if (it.gps != null && (it.vacc ?: 0.0) <= MAX_VACC_M) it.gps else null }
        val vals = if (usable.any { it != null }) usable else s.map { it.gps }
        var lo = 0
        var hi = 0
        val e = s.indices.map { i ->
            while (s[i].t - s[lo].t > GPS_WINDOW_S) lo++
            while (hi + 1 < s.size && s[hi + 1].t - s[i].t <= GPS_WINDOW_S) hi++
            median((lo..hi).mapNotNull { vals[it] })
        }
        return Profile(fill(e), Source.Gps)
    }

    /** Fills gaps with the nearest earlier value, or the first known one at the start. */
    private fun fill(v: List<Double?>): List<Double> {
        val first = v.firstOrNull { it != null } ?: 0.0
        var last = first
        return v.map { x -> (x ?: last).also { last = it } }
    }

    private fun median(v: List<Double>): Double? {
        if (v.isEmpty()) return null
        val s = v.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
    }

    /** True when every reading sits within [tolerance] of the profile's mean: a flat outing. */
}

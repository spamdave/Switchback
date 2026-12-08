package app.switchback.engine.sea

import kotlin.math.PI
import kotlin.math.cos

/** A predicted high or low tide: epoch ms and height in feet (NOAA's MLLW datum). */
data class TideExtreme(val t: Long, val ft: Double, val high: Boolean)

/** How the tide moved during an outing. Heights in feet. */
data class TideSummary(
    val startFt: Double,
    val endFt: Double,
    val minFt: Double,
    val maxFt: Double,
    /** Highs and lows that fell inside the outing. */
    val turns: List<TideExtreme>,
) {
    val change: Double get() = endFt - startFt

    /** "Rising 0.3 ft", "Falling 1.1 ft", or "Slack" for under a tenth of a foot. */
    fun describe(): String = when {
        turns.isNotEmpty() -> "Turned ${if (turns.last().high) "falling" else "rising"}, ${"%.1f".format(minFt)}–${"%.1f".format(maxFt)} ft"
        change > .05 -> "Rising ${"%.1f".format(change)} ft"
        change < -.05 -> "Falling ${"%.1f".format(-change)} ft"
        else -> "Slack"
    }
}

/**
 * Tide heights between NOAA's predicted highs and lows. Subordinate stations (most small ones in the Keys)
 * only publish the turns, so heights in between follow the standard half-cosine from one turn to the next.
 */
object Tides {
    fun heightAt(turns: List<TideExtreme>, t: Long): Double? {
        val s = turns.sortedBy { it.t }
        val i = s.indexOfLast { it.t <= t }
        if (i < 0 || i == s.size - 1) return null
        val a = s[i]
        val b = s[i + 1]
        val f = (t - a.t).toDouble() / (b.t - a.t)
        return a.ft + (b.ft - a.ft) * (1 - cos(PI * f)) / 2
    }

    /** The tide over [startMs]..[endMs], sampled every 6 minutes, or null if the turns don't cover it. */
    fun summarize(turns: List<TideExtreme>, startMs: Long, endMs: Long): TideSummary? {
        val step = 6 * 60_000L
        val samples = generateSequence(startMs) { (it + step).takeIf { n -> n < endMs } }.toList() + endMs
        val h = samples.map { heightAt(turns, it) ?: return null }
        val inside = turns.filter { it.t in startMs..endMs }.sortedBy { it.t }
        // The predicted turns themselves, so a high tide between samples still sets the range.
        val all = h + inside.map { it.ft }
        return TideSummary(h.first(), h.last(), all.min(), all.max(), inside)
    }
}

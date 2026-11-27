package app.switchback.engine.map

import app.switchback.engine.Units
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** The map's scale bar, ported from the prototype's `drawScale` and `niceNum`. */
object ScaleBar {
    /** The bar aims for about this many screen units (dp) before rounding to a nice number. */
    const val TARGET_DP = 90.0

    /** Rounds down to 1, 2 or 5 times a power of ten. */
    fun niceNum(v: Double): Double {
        val p = 10.0.pow(floor(log10(v)))
        val f = v / p
        return (if (f >= 5) 5.0 else if (f >= 2) 2.0 else 1.0) * p
    }

    data class Bar(val lengthDp: Double, val label: String)

    /** Feet up to 2,500 ft across the target width, miles beyond. */
    fun forScale(metersPerDp: Double): Bar {
        val m = TARGET_DP * metersPerDp
        val ft = m * Units.M2FT
        return if (ft < 2500) {
            val n = niceNum(ft)
            Bar(n / Units.M2FT / metersPerDp, "%,d ft".format(Locale.US, n.toLong()))
        } else {
            val n = niceNum(m * Units.M2MI)
            val label = if (n >= 1) "${n.toLong()} mi" else "${n.toBigDecimal().stripTrailingZeros().toPlainString()} mi"
            Bar(n / Units.M2MI / metersPerDp, label)
        }
    }
}

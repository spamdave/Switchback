package app.switchback.engine

import kotlin.math.roundToInt

/** US units, as the prototype shows them (`fmtDist`, `fmtFt`, `fmtMph`). */
object Units {
    const val M2MI = 1 / 1609.344
    const val M2FT = 3.28084
    const val MS2MPH = 2.23694

    /** Under 0.1 mi shows feet; under 10 mi shows two decimals; beyond that one. */
    fun distance(m: Double): String {
        val mi = m * M2MI
        return when {
            mi < 0.1 -> "${(m * M2FT).roundToInt()} ft"
            mi < 10 -> "%.2f mi".format(java.util.Locale.US, mi)
            else -> "%.1f mi".format(java.util.Locale.US, mi)
        }
    }

    fun feet(m: Double): String = "%,d ft".format(java.util.Locale.US, (m * M2FT).roundToInt())

    fun mph(ms: Double): String = "%.1f mph".format(java.util.Locale.US, ms * MS2MPH)
}

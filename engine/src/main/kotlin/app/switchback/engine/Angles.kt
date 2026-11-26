package app.switchback.engine

import kotlin.math.atan2
import kotlin.math.roundToInt

/** Angle helpers ported from the prototype (`angNorm`, `angDiff`, `cardinal`, `bearing`). Degrees throughout. */
object Angles {
    const val R2D = 180.0 / Math.PI

    private val CARD = arrayOf(
        "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
        "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
    )

    /** Normalizes to [0, 360). */
    fun norm(a: Double): Double {
        val r = ((a % 360.0) + 360.0) % 360.0
        return if (r >= 360.0) 0.0 else r
    }

    /** Signed shortest turn from [a] to [b], in (-180, 180]. Positive means turn right (clockwise). */
    fun diff(a: Double, b: Double): Double {
        var d = norm(b - a)
        if (d > 180.0) d -= 360.0
        return d
    }

    /** 16-point compass name for a heading. */
    fun cardinal(a: Double): String = CARD[(norm(a) / 22.5).roundToInt() % 16]

    /** Bearing of a vector in screen-style local coordinates (x east, y south). */
    fun bearing(dx: Double, dy: Double): Double = norm(atan2(dx, -dy) * R2D)

    /** Heading of a vector given its east and north components. */
    fun headingOf(east: Double, north: Double): Double = norm(atan2(east, north) * R2D)
}

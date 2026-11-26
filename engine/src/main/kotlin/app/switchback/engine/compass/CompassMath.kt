package app.switchback.engine.compass

import app.switchback.engine.Angles
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Compass constants and pure helpers, ported from the prototype's `compLoop` and declination controls. */
object CompassMath {
    /** Within this many degrees of the target counts as on heading. */
    const val ON_HEADING_DEG = 3.0

    /** Per-frame easing toward the raw sensor heading at 60 frames per second. */
    const val SMOOTHING_PER_FRAME = 0.18

    /** Declination buttons move in half-degree steps. */
    const val DECLINATION_STEP = 0.5

    /**
     * Eases [current] toward [raw] along the shortest arc. The prototype eased by 0.18 each animation
     * frame; this scales that to the real frame time so 90 and 120 Hz screens feel the same as 60 Hz.
     */
    fun smooth(current: Double, raw: Double, frameSeconds: Double): Double {
        val frames = (frameSeconds * 60.0).coerceIn(0.0, 10.0)
        val k = 1.0 - (1.0 - SMOOTHING_PER_FRAME).pow(frames)
        return Angles.norm(current + Angles.diff(current, raw) * k)
    }

    /** Applies declination when true north is selected. East declination is positive. */
    fun applyNorth(magnetic: Double, trueNorth: Boolean, declination: Double): Double =
        Angles.norm(magnetic + if (trueNorth) declination else 0.0)

    fun stepDeclination(decl: Double, steps: Int): Double =
        ((decl + steps * DECLINATION_STEP) * 2).roundToInt() / 2.0

    fun formatDeclination(decl: Double): String =
        "%.1f° %s".format(java.util.Locale.US, abs(decl), if (decl >= 0) "E" else "W")

    fun wholeDegrees(a: Double): Int = a.roundToInt() % 360

    data class Steer(val onHeading: Boolean, val delta: Double, val text: String)

    /** The line under the big heading number: "On heading at 210°" or "Turn left 12° to 210°". */
    fun steer(heading: Double, target: Double): Steer {
        val t = wholeDegrees(target)
        val delta = Angles.diff(heading, target)
        val on = abs(delta) <= ON_HEADING_DEG
        val text = if (on) "On heading at $t°" else
            "Turn ${if (delta > 0) "right" else "left"} ${abs(delta).roundToInt()}° to $t°"
        return Steer(on, delta, text)
    }
}

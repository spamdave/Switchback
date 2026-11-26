package app.switchback.engine.compass

import app.switchback.engine.Angles
import kotlin.math.abs

/**
 * Turns a device rotation matrix into a compass heading, ported from the prototype's `headingFromR`.
 *
 * [r] is row-major and maps device axes to world axes (x east, y north, z up). This matches both the
 * W3C DeviceOrientation matrix the prototype builds and Android's `SensorManager.getRotationMatrixFromVector`.
 *
 * Held flat, the heading is where the top of the phone points. Held upright (sighting through the camera),
 * it is where the back of the phone points. Hysteresis between [UPRIGHT_ON] and [UPRIGHT_OFF] stops the
 * reading flipping between the two near 45 degrees of tilt.
 */
class HeadingResolver {
    var upright: Boolean = false
        private set

    fun headingFrom(r: FloatArray): Double {
        require(r.size >= 9) { "Expected a 3x3 rotation matrix" }
        val up = abs(r[7].toDouble()) // R[2][1]: vertical component of the device's y axis
        if (!upright && up > UPRIGHT_ON) upright = true
        else if (upright && up < UPRIGHT_OFF) upright = false
        return if (upright) {
            Angles.headingOf(-r[2].toDouble(), -r[5].toDouble())
        } else {
            Angles.headingOf(r[1].toDouble(), r[4].toDouble())
        }
    }

    companion object {
        const val UPRIGHT_ON = 0.78
        const val UPRIGHT_OFF = 0.62
    }
}

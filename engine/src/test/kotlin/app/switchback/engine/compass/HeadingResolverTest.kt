package app.switchback.engine.compass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class HeadingResolverTest {
    /** The prototype's `rFromEuler` (W3C DeviceOrientation alpha, beta, gamma), flattened row-major. */
    private fun rFromEuler(a: Double, b: Double, g: Double): FloatArray {
        val d = Math.PI / 180
        val cA = cos(a * d); val sA = sin(a * d)
        val cB = cos(b * d); val sB = sin(b * d)
        val cG = cos(g * d); val sG = sin(g * d)
        return doubleArrayOf(
            cA * cG - sA * sB * sG, -cB * sA, cG * sA * sB + cA * sG,
            cG * sA + cA * sB * sG, cA * cB, sA * sG - cA * cG * sB,
            -cB * sG, sB, cB * cG,
        ).map { it.toFloat() }.toFloatArray()
    }

    private fun assertAngle(expected: Double, actual: Double) {
        val d = app.switchback.engine.Angles.diff(expected, actual)
        assertEquals("expected $expected got $actual", 0.0, d, 0.01)
    }

    @Test fun flatPhoneReadsWhereTheTopPoints() {
        val r = HeadingResolver()
        assertAngle(0.0, r.headingFrom(rFromEuler(0.0, 0.0, 0.0)))
        // W3C alpha turns counter-clockwise, so alpha 90 means the top points west.
        assertAngle(270.0, r.headingFrom(rFromEuler(90.0, 0.0, 0.0)))
        assertAngle(90.0, r.headingFrom(rFromEuler(270.0, 0.0, 0.0)))
        assertFalse(r.upright)
    }

    @Test fun uprightPhoneReadsWhereTheCameraPoints() {
        val r = HeadingResolver()
        assertAngle(0.0, r.headingFrom(rFromEuler(0.0, 90.0, 0.0)))
        assertTrue(r.upright)
        assertAngle(90.0, r.headingFrom(rFromEuler(270.0, 90.0, 0.0)))
    }

    @Test fun uprightSwitchHasHysteresis() {
        val r = HeadingResolver()
        // sin(45°) ≈ 0.707 sits between the thresholds: stays flat going up...
        r.headingFrom(rFromEuler(0.0, 45.0, 0.0)); assertFalse(r.upright)
        r.headingFrom(rFromEuler(0.0, 55.0, 0.0)); assertTrue(r.upright) // sin 55° ≈ 0.819 > 0.78
        // ...and stays upright coming back down until below 0.62.
        r.headingFrom(rFromEuler(0.0, 45.0, 0.0)); assertTrue(r.upright)
        r.headingFrom(rFromEuler(0.0, 35.0, 0.0)); assertFalse(r.upright) // sin 35° ≈ 0.574
    }
}

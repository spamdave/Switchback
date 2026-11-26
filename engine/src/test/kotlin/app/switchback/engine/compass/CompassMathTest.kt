package app.switchback.engine.compass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompassMathTest {
    @Test fun smoothingMatchesPrototypeAtSixtyHz() {
        assertEquals(18.0, CompassMath.smooth(0.0, 100.0, 1 / 60.0), 1e-9)
    }

    @Test fun smoothingIsFrameRateIndependent() {
        var a = 0.0
        repeat(2) { a = CompassMath.smooth(a, 100.0, 1 / 120.0) }
        assertEquals(18.0, a, 1e-9)
    }

    @Test fun smoothingCrossesNorthTheShortWay() {
        val h = CompassMath.smooth(350.0, 10.0, 1 / 60.0)
        assertEquals(353.6, h, 1e-9)
    }

    @Test fun steerOnHeadingWithinThreeDegrees() {
        val s = CompassMath.steer(207.0, 210.0)
        assertTrue(s.onHeading)
        assertEquals("On heading at 210°", s.text)
        assertFalse(CompassMath.steer(206.9, 210.0).onHeading)
    }

    @Test fun steerSaysWhichWayToTurn() {
        assertEquals("Turn right 20° to 10°", CompassMath.steer(350.0, 10.0).text)
        assertEquals("Turn left 30° to 180°", CompassMath.steer(210.0, 180.0).text)
    }

    @Test fun trueNorthAddsEastDeclination() {
        assertEquals(15.0, CompassMath.applyNorth(5.0, true, 10.0), 1e-9)
        assertEquals(5.0, CompassMath.applyNorth(5.0, false, 10.0), 1e-9)
        assertEquals(355.0, CompassMath.applyNorth(5.0, true, -10.0), 1e-9)
    }

    @Test fun declinationStepsAndFormats() {
        assertEquals(0.5, CompassMath.stepDeclination(0.0, 1), 1e-9)
        assertEquals(-1.0, CompassMath.stepDeclination(-0.5, -1), 1e-9)
        assertEquals(13.0, CompassMath.stepDeclination(12.7, 1), 1e-9) // snaps to half degrees like the prototype
        assertEquals("12.5° E", CompassMath.formatDeclination(12.5))
        assertEquals("3.0° W", CompassMath.formatDeclination(-3.0))
    }
}

package app.switchback.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class AnglesTest {
    @Test fun normWrapsIntoRange() {
        assertEquals(350.0, Angles.norm(-10.0), 1e-9)
        assertEquals(0.0, Angles.norm(360.0), 1e-9)
        assertEquals(10.0, Angles.norm(730.0), 1e-9)
    }

    @Test fun diffTakesShortestSignedArc() {
        assertEquals(20.0, Angles.diff(350.0, 10.0), 1e-9)
        assertEquals(-20.0, Angles.diff(10.0, 350.0), 1e-9)
        assertEquals(180.0, Angles.diff(0.0, 180.0), 1e-9)
        assertEquals(-90.0, Angles.diff(90.0, 0.0), 1e-9)
    }

    @Test fun cardinalUses16Points() {
        assertEquals("N", Angles.cardinal(0.0))
        assertEquals("N", Angles.cardinal(11.2))
        assertEquals("NNE", Angles.cardinal(11.3))
        assertEquals("SW", Angles.cardinal(225.0))
        assertEquals("N", Angles.cardinal(355.0))
        assertEquals("NNW", Angles.cardinal(337.5))
    }

    @Test fun bearingIsScreenStyle() {
        assertEquals(0.0, Angles.bearing(0.0, -1.0), 1e-9) // up the screen is north
        assertEquals(90.0, Angles.bearing(1.0, 0.0), 1e-9)
        assertEquals(180.0, Angles.bearing(0.0, 1.0), 1e-9)
        assertEquals(270.0, Angles.bearing(-1.0, 0.0), 1e-9)
    }
}

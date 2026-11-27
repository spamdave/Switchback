package app.switchback.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class UnitsTest {
    @Test fun distanceSwitchesUnits() {
        assertEquals("328 ft", Units.distance(100.0))
        assertEquals("0.62 mi", Units.distance(1000.0))
        assertEquals("12.4 mi", Units.distance(20000.0))
    }

    @Test fun feetAndSpeed() {
        assertEquals("3,281 ft", Units.feet(1000.0))
        assertEquals("2.2 mph", Units.mph(1.0))
    }
}

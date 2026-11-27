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

    @Test fun durationsAndClocks() {
        assertEquals("40 s", Units.duration(40.0))
        assertEquals("12 min", Units.duration(725.0))
        assertEquals("2 h 5 min", Units.duration(7500.0))
        assertEquals("2:03", Units.clock(123.0))
        assertEquals("1:02:03", Units.clock(3723.0))
        assertEquals("0:00", Units.clock(-5.0))
    }
}

package app.switchback.engine.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaleBarTest {
    @Test fun niceNumRoundsDownTo125() {
        assertEquals(1.0, ScaleBar.niceNum(1.9), 1e-12)
        assertEquals(2.0, ScaleBar.niceNum(4.99), 1e-12)
        assertEquals(500.0, ScaleBar.niceNum(738.0), 1e-9)
        assertEquals(0.05, ScaleBar.niceNum(0.07), 1e-12)
    }

    @Test fun closeInShowsFeet() {
        // 1 m per dp: 90 m = 295 ft -> 200 ft bar
        val b = ScaleBar.forScale(1.0)
        assertEquals("200 ft", b.label)
        assertEquals(200 / 3.28084, b.lengthDp, 1e-6)
    }

    @Test fun thousandsOfFeetGetASeparator() {
        // 2,000 ft target band
        assertEquals("2,000 ft", ScaleBar.forScale(7.0).label)
    }

    @Test fun farOutShowsMiles() {
        assertEquals("0.5 mi", ScaleBar.forScale(10.0).label) // 900 m = 0.56 mi
        assertEquals("5 mi", ScaleBar.forScale(100.0).label) // 9 km = 5.6 mi
        val b = ScaleBar.forScale(100.0)
        assertTrue(b.lengthDp in 45.0..90.0)
    }
}

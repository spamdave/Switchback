package app.switchback.engine.sea

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TidesTest {
    private val h = 3_600_000L

    // NOAA's Perky station on 8 Dec 2026 (GMT): low -0.012 ft at 16:38, high 0.315 ft at 20:45.
    private val day0 = 1_796_688_000_000L // 2026-12-08 00:00 GMT
    private fun at(hh: Int, mm: Int) = day0 + hh * h + mm * 60_000L
    private val perky = listOf(
        TideExtreme(at(7, 0), 0.554, true), TideExtreme(at(16, 38), -0.012, false),
        TideExtreme(at(20, 45), 0.315, true), TideExtreme(at(27, 49), 0.048, false),
    )

    @Test fun followsTheCurveBetweenTurns() {
        assertEquals(-0.012, Tides.heightAt(perky, at(16, 38))!!, 1e-9)
        assertEquals((-0.012 + 0.315) / 2, Tides.heightAt(perky, at(16, 38) + (at(20, 45) - at(16, 38)) / 2)!!, 1e-6)
        assertNull(Tides.heightAt(perky, at(6, 0))) // before the first turn
    }

    @Test fun sugarloafPaddleOnARisingTide() {
        // The paddle behind the Sugarloaf Lodge: 17:04 to 18:31 GMT.
        val s = Tides.summarize(perky, at(17, 4), at(18, 31))!!
        assertEquals(0.0, s.startFt, 0.05)
        assertEquals(0.12, s.endFt, 0.05)
        assertEquals("Rising 0.1 ft", s.describe())
    }

    @Test fun anOutingAcrossHighTide() {
        val s = Tides.summarize(perky, at(19, 0), at(22, 0))!!
        assertEquals(0.315, s.maxFt, 1e-6)
        assertEquals(1, s.turns.size)
        assertEquals(true, s.describe().startsWith("Turned falling"))
    }
}

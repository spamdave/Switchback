package app.switchback.engine.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class ElevationTest {
    /** Deterministic pseudo-random noise in [-1, 1]. */
    private var seed = 42L
    private fun noise(): Double {
        seed = (seed * 1103515245 + 12345) % 2147483648L
        return seed / 2147483648.0 * 2 - 1
    }

    /** A 3.5 h paddle at sea level: GPS height wanders ±15 m with ±25 m spikes and waves rock the phone. */
    private fun paddle(withBaro: Boolean): List<Elevation.Sample> = (0 until 12600).map { i ->
        val t = i.toDouble()
        val wander = 15 * sin(t / 400) + 8 * sin(t / 97)
        val spike = if (i % 600 < 20) 25.0 else 0.0
        val waves = 0.6 * sin(t * 1.7)
        Elevation.Sample(
            t, gps = 1.0 + wander + spike + 6 * noise(), vacc = if (spike > 0) 35.0 else 12.0,
            baro = if (withBaro) 120.0 + waves + 0.3 * noise() + t / 12600 * 3 else null, // 3 m of weather drift
        )
    }

    private fun stats(samples: List<Elevation.Sample>): HikeStats {
        val prof = Elevation.profile(samples)
        val pts = samples.mapIndexed { i, s -> TrackPoint(i * 0.9, 0.0, s.t, prof.e[i]) }
        return Track.stats(pts, elevStep = prof.step)
    }

    @Test fun gpsOnlyPaddleStaysNearlyFlat() {
        val raw = paddle(false)
        // What the app did before: raw GPS heights with the 4 m threshold.
        val before = Track.stats(raw.mapIndexed { i, s -> TrackPoint(i * 0.9, 0.0, s.t, s.gps!!) })
        assertTrue("raw GPS counts lots of fake climbing (${before.gain})", before.gain > 400)
        val after = stats(raw)
        assertEquals(Elevation.Source.Gps, Elevation.profile(raw).source)
        // Slow GPS drift over minutes can't be told apart from a gentle hill, so GPS-only can't reach zero;
        // it must still remove most of the fake climbing. The barometer test below covers the flat case.
        assertTrue("filtered gain ${after.gain} m vs ${before.gain} m before", after.gain < before.gain / 4)
    }

    @Test fun barometerPaddleIsFlatAndAnchoredToSeaLevel() {
        val s = stats(paddle(true))
        assertTrue("gain ${s.gain} m", s.gain < 5)
        assertTrue("high point ${s.high} m should be near sea level", s.high in -10.0..15.0)
    }

    @Test fun barometerKeepsRealClimbs() {
        // 300 m climb over an hour and back down, GPS noisy, barometer clean.
        val samples = (0 until 7200).map { i ->
            val t = i.toDouble()
            val h = if (t < 3600) t / 12 else (7200 - t) / 12
            Elevation.Sample(t, gps = 500 + h + 10 * noise(), vacc = 10.0, baro = 800 + h + 0.3 * noise())
        }
        val s = stats(samples)
        assertEquals(300.0, s.gain, 15.0)
        assertEquals(300.0, s.loss, 15.0)
        assertEquals(800.0, s.high, 15.0)
    }

    @Test fun gpsOnlyKeepsRealClimbs() {
        val samples = (0 until 7200).map { i ->
            val t = i.toDouble()
            val h = if (t < 3600) t / 12 else (7200 - t) / 12
            Elevation.Sample(t, gps = 500 + h + 8 * noise(), vacc = 10.0)
        }
        val s = stats(samples)
        assertEquals(300.0, s.gain, 30.0)
        assertEquals(800.0, s.high, 15.0)
    }

    @Test fun noAltitudeAtAll() {
        val p = Elevation.profile((0 until 10).map { Elevation.Sample(it.toDouble(), null) })
        assertEquals(Elevation.Source.None, p.source)
        assertTrue(!p.hasAlt)
    }
}

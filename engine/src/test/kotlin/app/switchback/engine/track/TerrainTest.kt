package app.switchback.engine.track

import org.junit.Assert.assertEquals
import org.junit.Test

class TerrainTest {
    private fun rgb(h: Double): Int {
        val v = h + 32768
        val r = (v / 256).toInt()
        val g = (v - r * 256).toInt()
        val b = ((v - r * 256 - g) * 256).toInt()
        return (r shl 16) or (g shl 8) or b
    }

    @Test fun decodesTerrarium() {
        assertEquals(0.0, Terrain.decode((128 shl 16) or (0 shl 8) or 0), 1e-9)
        assertEquals(4391.5, Terrain.decode(rgb(4391.5)), 0.01)
        assertEquals(-10.0, Terrain.decode(rgb(-10.0)), 0.01)
    }

    @Test fun findsTheTile() {
        // Checked against tiles fetched for these places.
        val keyLargo = Terrain.pixel(25.0865, -80.4470)
        assertEquals(2265, keyLargo.tileX)
        assertEquals(3505, keyLargo.tileY)
        val ruffner = Terrain.pixel(33.5525, -86.7050)
        assertEquals(2122, ruffner.tileX)
        assertEquals(3284, ruffner.tileY)
    }

    /** Reads a real terrain tile kept in test resources (fetched from the open terrarium tile set). */
    private fun tile(name: String): (Int, Int) -> Int {
        val img = javax.imageio.ImageIO.read(javaClass.getResource("/terrain/$name.png")!!)
        return { x, y -> img.getRGB(x, y) and 0xffffff }
    }

    private fun elevation(lat: Double, lon: Double, name: String) = Terrain.sample(Terrain.pixel(lat, lon), tile(name))

    @Test fun keyLargoIsAtSeaLevel() {
        assertEquals(0.0, elevation(25.1180, -80.4290, "13_2265_3505"), 0.5) // Blackwater Sound
        assertEquals(2.0, elevation(25.0865, -80.4470, "13_2265_3505"), 1.0) // US-1, mile marker 100
    }

    @Test fun ruffnerMountainHasItsRidge() {
        val valley = elevation(33.5750, -86.7250, "13_2122_3284")
        val ridge = elevation(33.5525, -86.7050, "13_2122_3284")
        assertEquals(199.0, valley, 5.0)
        assertEquals(277.0, ridge, 5.0)
    }

    @Test fun samplesBetweenPixelsAndFloorsAtSeaLevel() {
        val slope = { x: Int, _: Int -> rgb(x * 1.0) }
        assertEquals(10.0, Terrain.sample(Terrain.Pixel(0, 0, 10.5, 3.0), slope), 1e-6)
        assertEquals(10.25, Terrain.sample(Terrain.Pixel(0, 0, 10.75, 3.0), slope), 1e-6)
        assertEquals(0.0, Terrain.sample(Terrain.Pixel(0, 0, 100.0, 100.0)) { _, _ -> rgb(-4.0) }, 1e-9)
    }

    @Test fun paddleOnTerrainIsFlat() {
        val e = Terrain.profile(List(500) { 0.0 })
        val s = Track.stats(e.mapIndexed { i, h -> TrackPoint(i * 1.0, 0.0, i.toDouble(), h) }, elevStep = Terrain.STEP_M)
        assertEquals(0.0, s.gain, 0.0)
        assertEquals(0.0, s.high, 0.0)
    }

    @Test fun barometerKeepsItsShapeAtTheTerrainLevel() {
        // Barometer reads 120 m too high (weather); terrain is right but misses a 6 m bridge hump.
        val terrain = List(100) { 50.0 }
        val baro = List(100) { i -> 170.0 + if (i in 40..60) 6.0 else 0.0 }
        val e = Terrain.profile(terrain, baro)
        assertEquals(50.0, e[0], 1e-9)
        assertEquals(56.0, e[50], 1e-9)
    }

    @Test fun barometerDriftIsRemoved() {
        // Two hours on flat ground; the barometer creeps up 27 m with the weather and sees a 4 m bridge.
        val n = 7200
        val t = List(n) { it.toDouble() }
        val terrain = List(n) { 100.0 }
        val baro = List(n) { i -> 40.0 + 27.0 * i / n + if (i in 3000..3060) 4.0 else 0.0 }
        val e = Terrain.profile(terrain, baro, t)
        // At the very ends the window is one-sided, so drift biases the level by about a metre.
        assertEquals(100.0, e.first(), 1.5)
        assertEquals(100.0, e.last(), 1.5)
        assertEquals(100.0, e[n / 2], 0.5)
        assertEquals(4.0, e[3030] - e[2900], 0.5)
        val s = Track.stats(e.mapIndexed { i, h -> TrackPoint(i * 1.0, 0.0, t[i], h) }, elevStep = Terrain.STEP_M)
        assertEquals(0.0, s.gain, 0.0)
    }

    @Test fun waterLevelIgnoresTheBanks() {
        // A mangrove channel: half the samples pick up 2-9 m from the banks.
        val samples = List(400) { i -> if (i % 2 == 0) 0.0 else 2.0 + i % 8 }
        assertEquals(0.0, Terrain.waterLevel(samples), 0.0)
        // A lake at 180 m with shoreline cells up to 190 m.
        assertEquals(180.0, Terrain.waterLevel(List(400) { i -> 180.0 + if (i % 3 == 0) (i % 11).toDouble() else 0.0 }), 0.0)
    }
}

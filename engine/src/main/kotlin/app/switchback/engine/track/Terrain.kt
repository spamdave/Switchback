package app.switchback.engine.track

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * Elevation from a terrain model instead of GPS height, as fitness apps do. Uses the open "terrarium"
 * terrain tiles (256 px PNGs in web-map tiling; height = R*256 + G + B/256 - 32768 metres).
 * GPS height drifts by tens of metres over an outing; the terrain model gives the ground's height above sea
 * level at each point, so a paddle reads flat at sea level and a trail gets its real climbs.
 */
object Terrain {
    /** About 17 m per pixel at 28°N; plenty for trail elevation, and few tiles per hike. */
    const val ZOOM = 13

    /** Climb threshold with terrain elevation: the model is smooth, so small steps are real. */
    const val STEP_M = 5.0

    data class Pixel(val tileX: Int, val tileY: Int, val px: Double, val py: Double)

    /** Which tile a point falls in, and its fractional pixel position inside it. */
    fun pixel(lat: Double, lon: Double, zoom: Int = ZOOM): Pixel {
        val n = 1 shl zoom
        val fx = (lon + 180) / 360 * n
        val r = Math.toRadians(lat)
        val fy = (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * n
        val tx = floor(fx).toInt().coerceIn(0, n - 1)
        val ty = floor(fy).toInt().coerceIn(0, n - 1)
        return Pixel(tx, ty, (fx - tx) * 256, (fy - ty) * 256)
    }

    fun decode(rgb: Int): Double {
        val r = rgb shr 16 and 0xff
        val g = rgb shr 8 and 0xff
        val b = rgb and 0xff
        return r * 256.0 + g + b / 256.0 - 32768
    }

    /**
     * Height at a pixel position, bilinear between the four nearest pixels of one tile. [rgb] reads a pixel
     * (0..255, 0..255) of the tile. Below sea level reads as sea level: the tiles include sea-floor depths,
     * which would make a paddle bob up and down with the bottom.
     */
    fun sample(p: Pixel, rgb: (Int, Int) -> Int): Double {
        val x = (p.px - .5).coerceIn(0.0, 255.0)
        val y = (p.py - .5).coerceIn(0.0, 255.0)
        val x0 = floor(x).toInt().coerceAtMost(254)
        val y0 = floor(y).toInt().coerceAtMost(254)
        val fx = x - x0
        val fy = y - y0
        val h = (1 - fx) * (1 - fy) * decode(rgb(x0, y0)) + fx * (1 - fy) * decode(rgb(x0 + 1, y0)) +
            (1 - fx) * fy * decode(rgb(x0, y0 + 1)) + fx * fy * decode(rgb(x0 + 1, y0 + 1))
        return h.coerceAtLeast(0.0)
    }

    /** How long a window the barometer is levelled to the terrain over, seconds. */
    const val BARO_WINDOW_S = 600.0

    /**
     * Elevation profile from terrain heights. With barometer readings (and their times [t]), the barometer
     * keeps the short-term shape (it catches what the terrain model smooths over, like a bridge or a cliff
     * edge) and the terrain sets the level, matched over a rolling ±10 minutes so the barometer's slow
     * weather drift is removed. Otherwise the terrain heights, lightly smoothed over ±2 points.
     */
    fun profile(terrain: List<Double>, baro: List<Double?>? = null, t: List<Double>? = null): List<Double> {
        val b = baro
        if (b != null && b.size == terrain.size && b.count { it != null } >= b.size / 2 && b.any { it != null }) {
            var last = b.first { it != null }!!
            val filled = b.map { v -> (v ?: last).also { last = it } }
            val diff = terrain.indices.map { terrain[it] - filled[it] }
            // Without times, one level for the whole outing (every point in every window).
            val times = t?.takeIf { it.size == terrain.size } ?: List(terrain.size) { 0.0 }
            var lo = 0
            var hi = 0
            return filled.indices.map { i ->
                while (times[i] - times[lo] > BARO_WINDOW_S) lo++
                while (hi + 1 < times.size && times[hi + 1] - times[i] <= BARO_WINDOW_S) hi++
                val w = (lo..hi).map { diff[it] }.sorted()
                filled[i] + w[w.size / 2]
            }
        }
        return terrain.indices.map { i -> (maxOf(0, i - 2)..minOf(terrain.size - 1, i + 2)).map { terrain[it] }.average() }
    }

    /**
     * The water surface a paddle sits on: the low end of the terrain heights along it (the 5th percentile),
     * since the track hugs mangroves and banks whose cells read higher. Sea level reads 0; a lake its level.
     */
    fun waterLevel(terrain: List<Double>): Double {
        if (terrain.isEmpty()) return 0.0
        val s = terrain.sorted()
        return s[(s.size * .05).toInt().coerceIn(0, s.size - 1)]
    }
}

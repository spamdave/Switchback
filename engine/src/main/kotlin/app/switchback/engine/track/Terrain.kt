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

    /**
     * Elevation profile from terrain heights. With barometer readings, the barometer keeps the shape (it
     * catches what the terrain model smooths over, like a bridge or a cliff edge) and the terrain model sets
     * the level. Otherwise the terrain heights, lightly smoothed over ±2 points.
     */
    fun profile(terrain: List<Double>, baro: List<Double?>? = null): List<Double> {
        val b = baro
        if (b != null && b.size == terrain.size && b.count { it != null } >= b.size / 2 && b.any { it != null }) {
            val diffs = terrain.indices.mapNotNull { i -> b[i]?.let { terrain[i] - it } }.sorted()
            val offset = diffs[diffs.size / 2]
            var last = b.first { it != null }!!
            return b.map { v -> ((v ?: last).also { last = it }) + offset }
        }
        return terrain.indices.map { i -> (maxOf(0, i - 2)..minOf(terrain.size - 1, i + 2)).map { terrain[it] }.average() }
    }
}

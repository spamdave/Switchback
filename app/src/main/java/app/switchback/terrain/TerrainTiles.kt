package app.switchback.terrain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import app.switchback.engine.track.Terrain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Terrain heights from the open terrarium tiles hosted on AWS (no key needed). Tiles are cached on the
 * phone, so a trail you hike again needs no download.
 */
class TerrainTiles(context: Context, private val baseUrl: String = BASE_URL) {
    private val dir = File(context.cacheDir, "terrain").apply { mkdirs() }
    private val memory = LruCache<String, IntArray>(12)

    /** Heights for each point, or throws IOException when a tile can't be fetched (offline). */
    suspend fun heights(points: List<Pair<Double, Double>>): List<Double> = withContext(Dispatchers.IO) {
        points.map { (lat, lon) ->
            val p = Terrain.pixel(lat, lon)
            val px = tile(p.tileX, p.tileY)
            Terrain.sample(p) { x, y -> px[y * 256 + x] }
        }
    }

    private fun tile(x: Int, y: Int): IntArray {
        val key = "${Terrain.ZOOM}_${x}_$y"
        memory.get(key)?.let { return it }
        val file = File(dir, "$key.png")
        if (!file.exists()) {
            val c = URL("$baseUrl/${Terrain.ZOOM}/$x/$y.png").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                if (c.responseCode != 200) throw IOException("Terrain tile $key: HTTP ${c.responseCode}")
                val bytes = c.inputStream.use { it.readBytes() }
                File(dir, "$key.part").apply { writeBytes(bytes); renameTo(file) }
            } finally {
                c.disconnect()
            }
        }
        val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
            ?: run { file.delete(); throw IOException("Terrain tile $key unreadable") }
        val px = IntArray(256 * 256)
        bmp.getPixels(px, 0, 256, 0, 0, 256, 256)
        bmp.recycle()
        for (i in px.indices) px[i] = px[i] and 0xffffff
        memory.put(key, px)
        return px
    }

    companion object {
        const val BASE_URL = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium"
    }
}

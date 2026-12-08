package app.switchback.online

import android.content.Context
import app.switchback.data.SwitchbackDatabase
import app.switchback.engine.sea.TideExtreme
import app.switchback.engine.sea.TideSummary
import app.switchback.engine.sea.Tides
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.hypot

/** What the water did during a paddle. */
data class Conditions(
    val tideStation: String?,
    val tideStationKm: Double?,
    val tide: TideSummary?,
    /** Highest modelled wave height on nearby open water during the outing, metres. */
    val wavesM: Double?,
) {
    fun toJson(): String = JSONObject().apply {
        tideStation?.let { put("tideStation", it) }
        tideStationKm?.let { put("tideStationKm", it) }
        tide?.let { t ->
            put("tide", JSONObject().put("start", t.startFt).put("end", t.endFt).put("min", t.minFt).put("max", t.maxFt)
                .put("turns", JSONArray().apply { t.turns.forEach { put(JSONObject().put("t", it.t).put("ft", it.ft).put("high", it.high)) } }))
        }
        wavesM?.let { put("wavesM", it) }
    }.toString()

    companion object {
        fun fromJson(s: String?): Conditions? = s?.let {
            runCatching {
                val o = JSONObject(it)
                val tide = o.optJSONObject("tide")?.let { t ->
                    val turns = t.optJSONArray("turns") ?: JSONArray()
                    TideSummary(
                        t.getDouble("start"), t.getDouble("end"), t.getDouble("min"), t.getDouble("max"),
                        (0 until turns.length()).map { i -> turns.getJSONObject(i).let { x -> TideExtreme(x.getLong("t"), x.getDouble("ft"), x.getBoolean("high")) } },
                    )
                }
                Conditions(
                    o.optString("tideStation").ifEmpty { null }, if (o.has("tideStationKm")) o.getDouble("tideStationKm") else null,
                    tide, if (o.has("wavesM")) o.getDouble("wavesM") else null,
                )
            }.getOrNull()
        }
    }
}

/**
 * Tide and wave conditions for paddles: NOAA tide predictions from the nearest station (US coasts) and
 * Open-Meteo's marine model for waves. Both are free and need no key. Fetched when online, once per paddle.
 */
class SeaConditions(
    context: Context,
    private val db: SwitchbackDatabase,
    private val noaa: String = "https://api.tidesandcurrents.noaa.gov",
    private val marine: String = "https://marine-api.open-meteo.com",
) {
    private val stationsFile = File(context.filesDir, "tide-stations.json")
    private val dao = db.hikeDao()

    /** Fills in conditions for paddles that don't have them. Throws IOException when offline. */
    suspend fun fill(): Int {
        var n = 0
        for (h in dao.paddlesWithoutConditions()) {
            val pts = dao.points(h.id)
            if (pts.size < 2) continue
            val lat = pts.map { it.lat }.average()
            val lon = pts.map { it.lon }.average()
            val start = h.startedAt
            val end = h.startedAt + (pts.last().tSeconds * 1000).toLong()
            val station = nearestStation(lat, lon)
            val tide = station?.let { (id, _, _) -> runCatching { Tides.summarize(turns(id, start, end), start, end) }.getOrNull() }
            val waves = runCatching { waves(lat, lon, start, end) }.getOrNull()
            dao.setConditions(h.id, Conditions(station?.second, station?.third, tide, waves).toJson())
            n++
        }
        return n
    }

    /** Nearest NOAA tide-prediction station within 30 km: (id, name, km). The list is cached for a month. */
    private suspend fun nearestStation(lat: Double, lon: Double): Triple<String, String, Double>? {
        if (!stationsFile.exists() || System.currentTimeMillis() - stationsFile.lastModified() > 30L * 86_400_000) {
            stationsFile.writeText(get("$noaa/mdapi/prod/webapi/stations.json?type=tidepredictions"))
        }
        val st = JSONObject(stationsFile.readText()).getJSONArray("stations")
        var best: Triple<String, String, Double>? = null
        for (i in 0 until st.length()) {
            val s = st.getJSONObject(i)
            val km = hypot((s.getDouble("lat") - lat) * 110.54, (s.getDouble("lng") - lon) * 111.32 * cos(Math.toRadians(lat)))
            if (km <= 30 && (best == null || km < best.third)) best = Triple(s.getString("id"), s.getString("name"), km)
        }
        return best
    }

    /** NOAA's predicted highs and lows from a day before to a day after. Works for subordinate stations too. */
    private suspend fun turns(station: String, start: Long, end: Long): List<TideExtreme> {
        val f = SimpleDateFormat("yyyyMMdd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }
        val p = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }
        val q = "product=predictions&application=switchback&station=$station&datum=MLLW&units=english&time_zone=gmt&interval=hilo&format=json" +
            "&begin_date=${enc(f.format(Date(start - 86_400_000)))}&end_date=${enc(f.format(Date(end + 86_400_000)))}"
        val a = JSONObject(get("$noaa/api/prod/datagetter?$q")).optJSONArray("predictions") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { TideExtreme(p.parse(it.getString("t"))!!.time, it.getString("v").toDouble(), it.getString("type") == "H") }
    }

    /** Highest hourly modelled wave height while out, or null where the model has no sea. */
    private suspend fun waves(lat: Double, lon: Double, start: Long, end: Long): Double? {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }
        val o = JSONObject(get("$marine/v1/marine?latitude=$lat&longitude=$lon&hourly=wave_height&timezone=GMT&start_date=${d.format(Date(start))}&end_date=${d.format(Date(end))}"))
        val h = o.optJSONObject("hourly") ?: return null
        val times = h.getJSONArray("time")
        val v = h.getJSONArray("wave_height")
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }
        return (0 until times.length()).filter { i ->
            val t = iso.parse(times.getString(i))!!.time
            t + 3_600_000 > start && t < end && !v.isNull(i)
        }.maxOfOrNull { v.getDouble(it) }
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode} from ${URL(url).host}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}

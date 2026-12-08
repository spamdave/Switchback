package app.switchback.online

import org.json.JSONArray

/** A hike someone shared to the community map. Points are [lat, lon, seconds, elevation, bushwhack]. */
class CommunityHike(
    val id: String,
    val startedAt: Long,
    val hasAlt: Boolean,
    val points: List<DoubleArray>,
    val marks: List<DoubleArray>,
    val stubs: List<DoubleArray>,
    /** "hike" or "paddle". */
    val activity: String = "hike",
)

/** Reads the community trail map for an area. Anyone can read it, with or without sharing their own hikes. */
class Community(private val api: Supabase) {
    suspend fun inArea(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double): List<CommunityHike> {
        if (!api.configured) return emptyList()
        val rows = api.rpc(
            "community_hikes",
            org.json.JSONObject().put("min_lat", minLat).put("max_lat", maxLat).put("min_lon", minLon).put("max_lon", maxLon),
        ) as? JSONArray ?: return emptyList()
        return (0 until rows.length()).map { rows.getJSONObject(it) }.map { r ->
            CommunityHike(
                r.getString("id"),
                runCatching { java.time.Instant.parse(r.getString("started_at")).toEpochMilli() }.getOrDefault(0L),
                r.optBoolean("has_alt"),
                arrays(r.getJSONArray("points")),
                arrays(r.optJSONArray("marks") ?: JSONArray()),
                arrays(r.optJSONArray("stubs") ?: JSONArray()),
                r.optString("activity", "hike").ifEmpty { "hike" },
            )
        }
    }

    private fun arrays(a: JSONArray) = (0 until a.length()).map { i -> a.getJSONArray(i).let { r -> DoubleArray(r.length()) { r.optDouble(it, 0.0) } } }
}

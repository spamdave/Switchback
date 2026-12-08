package app.switchback

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** Small settings store. Keys match the prototype's localStorage keys. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("switchback", Context.MODE_PRIVATE)

    var theme: String
        get() = sp.getString("theme", "auto") ?: "auto"
        set(v) = sp.edit { putString("theme", v) }

    var target: Double
        get() = sp.getFloat("target", 210f).toDouble()
        set(v) = sp.edit { putFloat("target", v.toFloat()) }

    var locked: Boolean
        get() = sp.getBoolean("locked", false)
        set(v) = sp.edit { putBoolean("locked", v) }

    /** "mag" or "true". */
    var north: String
        get() = sp.getString("north", "mag") ?: "mag"
        set(v) = sp.edit { putString("north", v) }

    var declination: Double
        get() = sp.getFloat("decl", 0f).toDouble()
        set(v) = sp.edit { putFloat("decl", v.toFloat()) }

    /** Map tile layer: "topo", "satellite" or "street". */
    var layer: String
        get() = sp.getString("layer", "topo") ?: "topo"
        set(v) = sp.edit { putString("layer", v) }

    /** Last known position, so the map opens where you were. NaN until the first fix. */
    var lastLat: Double
        get() = sp.getFloat("lastLat", Float.NaN).toDouble()
        set(v) = sp.edit { putFloat("lastLat", v.toFloat()) }

    var lastLon: Double
        get() = sp.getFloat("lastLon", Float.NaN).toDouble()
        set(v) = sp.edit { putFloat("lastLon", v.toFloat()) }

    /** Origin of the local metre grid the trail network is built in (the prototype's geoOrigin). */
    var origin: app.switchback.engine.trailnet.LatLon?
        get() {
            val lat = sp.getString("originLat", null)?.toDoubleOrNull() ?: return null
            val lon = sp.getString("originLon", null)?.toDoubleOrNull() ?: return null
            return app.switchback.engine.trailnet.LatLon(lat, lon)
        }
        set(v) = sp.edit { putString("originLat", v?.lat?.toString()); putString("originLon", v?.lon?.toString()) }

    /** Hikes saved before elevation filtering have been cleaned up. */
    var elevationRefiltered: Boolean
        get() = sp.getBoolean("elevationRefiltered", false)
        set(v) = sp.edit { putBoolean("elevationRefiltered", v) }

    /** Sharing choice: "unset" until the first-launch privacy screen, then "none", "all" or "ask". */
    var sharing: String
        get() = sp.getString("sharing", "unset") ?: "unset"
        set(v) = sp.edit { putString("sharing", v) }

    /** Opted in to development research: full hikes are uploaded for review. Off unless chosen. */
    var research: Boolean
        get() = sp.getBoolean("research", false)
        set(v) = sp.edit { putBoolean("research", v) }

    /** Anonymous usage counts (no locations). On unless turned off. */
    var usageStats: Boolean
        get() = sp.getBoolean("usageStats", true)
        set(v) = sp.edit { putBoolean("usageStats", v) }

    /** Random id for anonymous usage counts; not tied to any account. */
    val installId: String
        get() = sp.getString("installId", null) ?: java.util.UUID.randomUUID().toString().also { id -> sp.edit { putString("installId", id) } }

    /** Research hikes may be on the server (cleared after opting out and deleting them). */
    var researchUploaded: Boolean
        get() = sp.getBoolean("researchUploaded", false)
        set(v) = sp.edit { putBoolean("researchUploaded", v) }

    /** The activity picked last time a recording was saved, offered first next time: "hike" or "paddle". */
    var lastActivity: String
        get() = sp.getString("lastActivity", "hike") ?: "hike"
        set(v) = sp.edit { putString("lastActivity", v) }

    /** Which outings the trail map shows: "all", "hike" or "paddle". */
    var mapFilter: String
        get() = sp.getString("mapFilter", "all") ?: "all"
        set(v) = sp.edit { putString("mapFilter", v) }
}

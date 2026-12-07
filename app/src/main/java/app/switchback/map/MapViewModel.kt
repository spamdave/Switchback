package app.switchback.map

import android.app.Application
import android.hardware.GeomagneticField
import android.location.Location
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import app.switchback.Prefs
import app.switchback.compass.CompassReading
import app.switchback.compass.CompassSensor
import app.switchback.engine.Angles
import app.switchback.engine.compass.CompassMath

enum class LocationStatus { Finding, Found, Blocked }

data class Fix(val lat: Double, val lon: Double, val accuracyM: Float)

class MapViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    val tracker = LocationTracker(app)
    val sensor = CompassSensor(app)

    var layer by mutableStateOf(MapLayer.from(prefs.layer))
        private set
    var fix by mutableStateOf<Fix?>(null)
        private set
    var status by mutableStateOf(LocationStatus.Finding)
        private set

    /** True heading for the cone on the location dot, or null without compass data. */
    var heading by mutableStateOf<Double?>(null)
        private set

    /** The camera jumps to the first fix once, then leaves the view to the hiker. */
    var centeredOnce = false

    private var declination = 0.0
    private var lastReadingNanos = 0L

    val lastKnown: Fix?
        get() = prefs.lastLat.takeUnless { it.isNaN() }?.let { Fix(it, prefs.lastLon, 0f) }

    fun selectLayer(l: MapLayer) {
        if (l != layer) (getApplication<android.app.Application>() as app.switchback.SwitchbackApp).usage.count("layer_${l.key}")
        layer = l
        prefs.layer = l.key
    }

    fun onFix(loc: Location) {
        fix = Fix(loc.latitude, loc.longitude, loc.accuracy)
        status = LocationStatus.Found
        // The map is drawn to true north, so the cone always gets this spot's declination.
        declination = GeomagneticField(
            loc.latitude.toFloat(), loc.longitude.toFloat(), loc.altitude.toFloat(), loc.time,
        ).declination.toDouble()
        prefs.lastLat = loc.latitude
        prefs.lastLon = loc.longitude
    }

    fun onPermissionDenied() {
        status = LocationStatus.Blocked
    }

    fun onPermissionGranted() {
        if (status == LocationStatus.Blocked) status = LocationStatus.Finding
    }

    /** Latest compass calibration status (SensorManager.SENSOR_STATUS_*), null without compass data. */
    var compassAccuracy by mutableStateOf<Int?>(null)
        private set

    /** Android reports the compass as poorly calibrated, so a figure-8 is worth doing first. */
    val compassNeedsCalibration: Boolean
        get() = compassAccuracy?.let { it <= android.hardware.SensorManager.SENSOR_STATUS_ACCURACY_LOW } ?: false

    fun onReading(r: CompassReading, nowNanos: Long) {
        if (compassAccuracy != r.accuracy) compassAccuracy = r.accuracy
        val raw = Angles.norm(r.magneticHeading + declination)
        val dt = if (lastReadingNanos == 0L) 1.0 else (nowNanos - lastReadingNanos) / 1e9
        lastReadingNanos = nowNanos
        heading = heading?.let { CompassMath.smooth(it, raw, dt) } ?: raw
    }
}

package app.switchback.record

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.location.altitude.AltitudeConverter

/**
 * Height above sea level. Phones report GPS height above the WGS84 ellipsoid, a mathematical model of the
 * Earth's shape, which can sit tens of metres from sea level (about 24 m below it on the Gulf coast, which
 * showed up as a -78 ft high point on a paddle). Android 14 and later convert with a built-in geoid model.
 */
class SeaLevel(private val context: Context) {
    private val converter = if (Build.VERSION.SDK_INT >= 34) AltitudeConverter() else null

    /** Blocking on first use while the geoid model loads; call off the main thread. */
    fun altitude(loc: Location): Double? {
        if (Build.VERSION.SDK_INT >= 34 && loc.hasMslAltitude()) return loc.mslAltitudeMeters
        if (!loc.hasAltitude()) return null
        val c = converter
        if (Build.VERSION.SDK_INT >= 34 && c != null) {
            runCatching {
                val copy = Location(loc)
                c.addMslAltitudeToLocation(context, copy)
                if (copy.hasMslAltitude()) return copy.mslAltitudeMeters
            }
        }
        return loc.altitude
    }

    /** Sea-level height for a stored ellipsoid height, or null if this phone can't convert. */
    fun convert(lat: Double, lon: Double, ellipsoidAlt: Double): Double? {
        val c = converter
        if (Build.VERSION.SDK_INT < 34 || c == null) return null
        val l = Location("stored").apply { latitude = lat; longitude = lon; altitude = ellipsoidAlt }
        return runCatching { c.addMslAltitudeToLocation(context, l); if (l.hasMslAltitude()) l.mslAltitudeMeters else null }.getOrNull()
    }

    val canConvert: Boolean get() = converter != null
}

/** Barometric height from the pressure sensor, averaged over the last few readings. Null without a barometer. */
class Barometer(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = manager.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private val readings = ArrayDeque<Float>()

    val available: Boolean get() = sensor != null

    @get:Synchronized
    val altitude: Double?
        get() = if (readings.isEmpty()) null
        else SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, readings.average().toFloat()).toDouble()

    fun start() {
        sensor?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    fun stop() = manager.unregisterListener(this)

    @Synchronized
    override fun onSensorChanged(e: SensorEvent) {
        readings.addLast(e.values[0])
        while (readings.size > 10) readings.removeFirst()
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}

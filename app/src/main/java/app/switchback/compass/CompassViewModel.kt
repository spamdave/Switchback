package app.switchback.compass

import android.app.Application
import android.hardware.SensorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import app.switchback.Prefs
import app.switchback.engine.Angles
import app.switchback.engine.compass.CompassMath

enum class SensorStatus { Searching, Live, NeedsCalibration, Missing }

/** Compass state, ported from the prototype's `comp` object and `compLoop`. */
class CompassViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    val sensor = CompassSensor(app)

    /** Smoothed heading shown on the dial. */
    var heading by mutableDoubleStateOf(0.0)
        private set
    var target by mutableDoubleStateOf(prefs.target)
        private set
    var locked by mutableStateOf(prefs.locked)
        private set
    var trueNorth by mutableStateOf(prefs.north == "true")
        private set
    var declination by mutableDoubleStateOf(prefs.declination)
        private set
    var status by mutableStateOf(if (sensor.available) SensorStatus.Searching else SensorStatus.Missing)
        private set
    var upright by mutableStateOf(false)
        private set

    /** True once a real reading has arrived; until then the centre of the dial turns it by hand. */
    var hasSensorData by mutableStateOf(false)
        private set
    private var rawMagnetic = 0.0
    private var simHeading = 0.0

    fun onReading(r: CompassReading) {
        rawMagnetic = r.magneticHeading
        upright = r.upright
        if (!hasSensorData) {
            hasSensorData = true
            heading = rawHeading()
        }
        status = when (r.accuracy) {
            SensorManager.SENSOR_STATUS_UNRELIABLE, SensorManager.SENSOR_STATUS_ACCURACY_LOW -> SensorStatus.NeedsCalibration
            else -> SensorStatus.Live
        }
    }

    /** No reading within the prototype's 2.5 s grace period. */
    fun onNoData() {
        if (!hasSensorData) status = SensorStatus.Missing
    }

    private fun rawHeading(): Double =
        if (hasSensorData) CompassMath.applyNorth(rawMagnetic, trueNorth, declination) else simHeading

    /** Called once per frame. Returns the steer state so the caller can buzz on arrival. */
    fun tick(frameSeconds: Double): CompassMath.Steer {
        heading = CompassMath.smooth(heading, rawHeading(), frameSeconds)
        return CompassMath.steer(heading, target)
    }

    fun rotateTarget(delta: Double) { target = Angles.norm(target + delta) }
    fun rotateSim(delta: Double) { simHeading = Angles.norm(simHeading - delta) }
    fun commitTarget() { prefs.target = target }

    fun setToCurrent() {
        target = heading
        prefs.target = target
    }

    fun toggleLock(): Boolean {
        (getApplication<android.app.Application>() as app.switchback.SwitchbackApp).usage.count("compass_lock")
        locked = !locked
        prefs.locked = locked
        prefs.target = target
        return locked
    }

    fun selectTrueNorth(on: Boolean) {
        trueNorth = on
        prefs.north = if (on) "true" else "mag"
    }

    fun stepDeclination(steps: Int) = updateDeclination(CompassMath.stepDeclination(declination, steps))

    fun updateDeclination(d: Double) {
        declination = d
        prefs.declination = d
    }
}

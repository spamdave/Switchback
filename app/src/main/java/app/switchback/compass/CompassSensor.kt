package app.switchback.compass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import app.switchback.engine.compass.HeadingResolver
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow

/** One magnetic heading reading. */
data class CompassReading(
    val magneticHeading: Double,
    val upright: Boolean,
    /** SensorManager.SENSOR_STATUS_* for the magnetometer behind the reading. */
    val accuracy: Int,
)

/**
 * Wraps the rotation-vector sensor. Android fuses magnetometer, accelerometer and gyro for us, which
 * is what the prototype got from `deviceorientationabsolute`. Falls back to the geomagnetic rotation
 * vector (no gyro) on phones without the full one.
 */
class CompassSensor(context: Context) {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: manager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)

    val available: Boolean get() = sensor != null

    fun readings(): Flow<CompassReading> {
        val s = sensor ?: return emptyFlow()
        return callbackFlow {
            val resolver = HeadingResolver()
            val r = FloatArray(9)
            var accuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
            val listener = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(r, e.values)
                    val h = resolver.headingFrom(r)
                    trySend(CompassReading(h, resolver.upright, accuracy))
                }

                override fun onAccuracyChanged(sensor: Sensor, acc: Int) {
                    accuracy = acc
                }
            }
            manager.registerListener(listener, s, SensorManager.SENSOR_DELAY_GAME)
            awaitClose { manager.unregisterListener(listener) }
        }
    }
}

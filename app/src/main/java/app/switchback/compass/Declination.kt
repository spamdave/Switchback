package app.switchback.compass

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.GeomagneticField
import android.location.Location
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Magnetic declination for where the phone is, from the World Magnetic Model built into Android. */
object Declination {
    /** Caller must hold a location permission. Returns null when no fix is available. */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): Double? {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val location: Location = suspendCancellableCoroutine { cont ->
            val cts = CancellationTokenSource()
            // A coarse, possibly cached fix is plenty: declination changes little over many kilometres.
            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
            cont.invokeOnCancellation { cts.cancel() }
        } ?: return null
        val field = GeomagneticField(
            location.latitude.toFloat(), location.longitude.toFloat(),
            location.altitude.toFloat(), System.currentTimeMillis(),
        )
        return (field.declination * 10).roundToInt() / 10.0
    }
}

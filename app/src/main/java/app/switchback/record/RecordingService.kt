package app.switchback.record

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.switchback.MainActivity
import app.switchback.R
import app.switchback.SwitchbackApp
import app.switchback.map.LocationTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps GPS running while a hike records, including with the screen off or the app in the background.
 * Android requires a visible notification for this.
 */
class RecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val barometer by lazy { Barometer(this) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Hike recording", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while Switchback records a hike"
            },
        )
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
        )
        val recorder = (application as SwitchbackApp).recorder
        barometer.start()
        val seaLevel = SeaLevel(this)
        scope.launch {
            LocationTracker(this@RecordingService).fixes().collect { loc ->
                // The geoid conversion reads a model from disk, so do it off the main thread.
                val alt = withContext(Dispatchers.IO) { seaLevel.altitude(loc) }
                recorder.onFix(loc, alt, barometer.altitude)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        barometer.stop()
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Recording your hike")
            .setContentText("Switchback is tracking your route.")
            .setOngoing(true)
            .setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL = "recording"
        private const val NOTIFICATION_ID = 1

        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java))
        fun stop(context: Context) = context.stopService(Intent(context, RecordingService::class.java))
    }
}

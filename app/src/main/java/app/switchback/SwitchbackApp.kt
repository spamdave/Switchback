package app.switchback

import android.app.Application
import app.switchback.data.SwitchbackDatabase
import app.switchback.data.TrailRepository
import app.switchback.record.Recorder
import app.switchback.record.SeaLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SwitchbackApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database: SwitchbackDatabase by lazy { SwitchbackDatabase.build(this) }
    val prefs by lazy { Prefs(this) }
    val repository by lazy { TrailRepository(database, prefs, scope) }
    val recorder by lazy { Recorder(database.recordingDao(), repository, scope) }
    val privacy by lazy { app.switchback.settings.Privacy(prefs) }
    val supabase by lazy { app.switchback.online.Supabase(this) }
    val usage by lazy { app.switchback.online.Usage(this) { prefs.usageStats } }
    val terrain by lazy { app.switchback.terrain.TerrainElevation(database, app.switchback.terrain.TerrainTiles(this)) }
    val sync by lazy {
        app.switchback.online.Sync(database, supabase, prefs, usage, terrain, app.switchback.online.SeaConditions(this, database))
    }

    private val _restored = MutableStateFlow(false)

    /** True once an unfinished recording, if any, has been loaded back. */
    val restored: StateFlow<Boolean> = _restored

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            recorder.restore()
            _restored.value = true
            usage.count("app_open")
            // Runs when online: terrain elevation for saved hikes, then sharing, research and usage counts.
            app.switchback.online.Sync.schedule(this@SwitchbackApp)
            app.switchback.online.Sync.request(this@SwitchbackApp)
            if (!prefs.elevationRefiltered) {
                val seaLevel = SeaLevel(this@SwitchbackApp)
                runCatching { repository.refilterElevation(seaLevel::convert) }
                    .onSuccess { prefs.elevationRefiltered = true }
                    .onFailure { android.util.Log.e("Switchback", "elevation clean-up failed", it) }
            }
        }
    }
}

package app.switchback.online

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.switchback.BuildConfig
import app.switchback.Prefs
import app.switchback.SwitchbackApp
import app.switchback.data.HikeEntity
import app.switchback.data.SwitchbackDatabase
import app.switchback.data.TrackPointEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Brings the server in line with the phone: shared hikes up (or down when unshared), research hikes up
 * while opted in (and deleted after opting out), and finished days of anonymous usage counts.
 * Everything is idempotent, so a retry after a dropped connection is safe.
 */
class Sync(
    private val db: SwitchbackDatabase,
    private val api: Supabase,
    private val prefs: Prefs,
    private val usage: Usage,
    private val terrain: app.switchback.terrain.TerrainElevation? = null,
    private val sea: SeaConditions? = null,
) {
    private val dao = db.hikeDao()

    suspend fun run() {
        // Terrain elevation and sea conditions first, so shared and research copies carry them. If either
        // fails (offline, a service down), sharing still syncs and the job is retried soon after.
        val enrich = listOf(runCatching { terrain?.fixHikes() }, runCatching { sea?.fill() })
        upload()
        enrich.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw IOException("Retry: ${it.message}", it) }
    }

    private suspend fun upload() {
        if (!api.configured) return
        syncUsage()
        // Only make an account once there's something to upload or take down.
        val hikes = dao.hikes()
        val pending = hikes.any { !it.shareSynced && (it.shared || it.remoteId != null) } ||
            (prefs.research && hikes.any { !it.researchSynced }) || (!prefs.research && prefs.researchUploaded)
        if (!pending) return
        val account = api.account.value ?: api.ensureAccount()
        syncShares()
        syncResearch(account)
    }

    /**
     * "Delete my online data": stops sharing and research, then deletes this phone's account and with it
     * everything it uploaded. Hikes on the phone are untouched.
     */
    suspend fun deleteEverything() {
        prefs.sharing = "none"
        prefs.research = false
        dao.setAllShared(false)
        if (api.account.value != null) api.deleteAccount()
        // Nothing is on the server any more.
        dao.hikes().forEach { dao.markShareSynced(it.id, false, null) }
        dao.resetResearchSynced()
        prefs.researchUploaded = false
    }

    private suspend fun syncUsage() {
        if (!prefs.usageStats) { usage.clear(); return }
        val days = usage.finishedDays()
        if (days.isEmpty()) return
        val rows = JSONArray()
        for ((day, counts) in days) {
            rows.put(JSONObject().put("install_id", prefs.installId).put("day", day).put("app_version", BuildConfig.VERSION_NAME).put("counts", counts))
        }
        api.insertIgnoringDuplicates("usage_daily", rows)
        usage.forget(days.keys)
    }

    private suspend fun syncShares() {
        for (h in dao.hikes().filter { !it.shareSynced }) {
            if (h.shared) {
                val id = h.remoteId ?: UUID.randomUUID().toString().also { dao.setRemoteId(h.id, it) }
                api.upsert("shared_hikes", JSONArray().put(sharedRow(id, h, dao.points(h.id))), "id")
                dao.markShareSynced(h.id, true, id)
            } else {
                h.remoteId?.let { api.delete("shared_hikes", "id=eq.$it") }
                dao.markShareSynced(h.id, false, h.remoteId)
            }
        }
    }

    private suspend fun syncResearch(account: Account) {
        if (!prefs.research) {
            if (prefs.researchUploaded) {
                api.delete("research_hikes", "user_id=eq.${account.userId}")
                dao.resetResearchSynced()
                prefs.researchUploaded = false
            }
            return
        }
        for (h in dao.hikes().filter { !it.researchSynced }) {
            prefs.researchUploaded = true
            api.upsert("research_hikes", JSONArray().put(researchRow(account, h)), "user_id,local_id")
            dao.markResearchSynced(h.id)
        }
    }

    private fun pointsJson(pts: List<TrackPointEntity>) = JSONArray().apply {
        pts.forEach { put(JSONArray().put(it.lat).put(it.lon).put(it.tSeconds).put(it.elevationM ?: 0.0).put(if (it.bushwhack) 1 else 0)) }
    }

    private suspend fun marksJson(h: HikeEntity) = JSONArray().apply {
        dao.marks(h.id).forEach { put(JSONArray().put(it.lat).put(it.lon).put(it.accuracyM)) }
    }

    private suspend fun stubsJson(h: HikeEntity) = JSONArray().apply {
        dao.stubs(h.id).forEach { put(JSONArray().put(it.lat).put(it.lon).put(it.bearingDeg)) }
    }

    private suspend fun sharedRow(id: String, h: HikeEntity, pts: List<TrackPointEntity>) = JSONObject()
        .put("id", id)
        .put("started_at", iso(h.startedAt))
        .put("has_alt", h.hasAltitude)
        .put("points", pointsJson(pts))
        .put("marks", marksJson(h))
        .put("stubs", stubsJson(h))
        .put("min_lat", pts.minOf { it.lat }).put("max_lat", pts.maxOf { it.lat })
        .put("min_lon", pts.minOf { it.lon }).put("max_lon", pts.maxOf { it.lon })
        .put("activity", h.activity)
        .put("updated_at", iso(System.currentTimeMillis()))

    private suspend fun researchRow(account: Account, h: HikeEntity) = JSONObject()
        .put("user_id", account.userId)
        .put("local_id", h.id)
        .put("name", h.name)
        .put("note", h.note)
        .put("started_at", iso(h.startedAt))
        .put("has_alt", h.hasAltitude)
        .put(
            "stats",
            JSONObject().put("dist", h.distanceM).put("total", h.totalS).put("moving", h.movingS).put("gain", h.gainM)
                .put("loss", h.lossM).put("high", h.highM).put("top", h.topSpeedMs).put("bw", h.bushwhackM).put("shared", h.shared)
                .put("activity", h.activity).put("elevationSource", h.elevationSource ?: "gps")
                .put("conditions", h.conditions?.let { JSONObject(it) } ?: JSONObject.NULL),
        )
        .put("points", pointsJson(dao.points(h.id)))
        .put("marks", marksJson(h))
        .put("stubs", stubsJson(h))
        .put("app_version", BuildConfig.VERSION_NAME)
        .put("device", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        .put("updated_at", iso(System.currentTimeMillis()))

    private fun iso(t: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(t))

    companion object {
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Sync soon, once there's a connection. Called after saving, sharing changes, settings and sign-in. */
        fun request(context: Context) {
            // Never let a scheduling problem break saving or settings; the twice-daily sync catches up.
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    "sync", ExistingWorkPolicy.APPEND_OR_REPLACE,
                    OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build(),
                )
            }
        }

        /** A background sync twice a day, for usage counts of finished days. */
        fun schedule(context: Context) {
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    "sync-periodic", ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<SyncWorker>(12, TimeUnit.HOURS).setConstraints(online).build(),
                )
            }
        }
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        (applicationContext as SwitchbackApp).sync.run()
        Result.success()
    } catch (e: IOException) {
        if (runAttemptCount < 5) Result.retry() else Result.failure()
    }
}

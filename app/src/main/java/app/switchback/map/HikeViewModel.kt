package app.switchback.map

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.switchback.SwitchbackApp
import app.switchback.online.Community
import app.switchback.online.Sync
import app.switchback.data.NewHike
import app.switchback.data.TrailState
import app.switchback.engine.Angles
import app.switchback.engine.Units
import app.switchback.engine.trailnet.Edge
import app.switchback.engine.trailnet.Node
import app.switchback.engine.trailnet.TrailNetwork
import app.switchback.engine.trailnet.XY
import app.switchback.engine.track.Track
import app.switchback.record.RecState
import app.switchback.record.RecordingService
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.hypot

/** What the bottom sheet shows. */
sealed interface Sheet {
    data object None : Sheet
    data object Review : Sheet
    data class HikeDetail(val id: Long) : Sheet
    data class EdgeDetail(val edge: Edge) : Sheet
    data class Planner(val route: Route) : Sheet
}

class Route(val start: Node, val legs: List<TrailNetwork.Leg>) {
    val end: Node get() = legs.lastOrNull()?.to ?: start
    fun plus(leg: TrailNetwork.Leg) = Route(start, legs + leg)
}

/** Trim range and drive hint for the hike-finished sheet. */
data class Review(val a: Int, val b: Int, val drive: Track.Drive?)

/** A guided sequence: figure-8 calibration, hold still, walk the side trail. */
data class Flow(val steps: List<FlowStep>, val onDone: () -> Unit, val onCancel: () -> Unit = {})

data class FlowStep(
    val kind: Kind,
    val title: String,
    val body: String,
    val durationMs: Long,
    val auto: Boolean = false,
    val skippable: Boolean = false,
    val cta: String = "Continue",
    val step: Pair<Int, Int>? = null,
    /** Checked when the step comes up: true skips it (the GPS is already good enough). */
    val skipIf: (() -> Boolean)? = null,
) {
    enum class Kind { Figure8, Still, Walk }

    companion object {
        fun figure8() = FlowStep(
            Kind.Figure8, "Calibrate the compass",
            "Wave your phone in a figure-8, like an infinity sign, three or four times. This resets the compass so headings stay true.",
            4000, skippable = true, cta = "Done",
        )

        fun still(title: String) = FlowStep(
            Kind.Still, title,
            "Stay put while the app averages GPS fixes. Your position gets more precise the longer you hold.",
            20000, auto = true,
        )
    }
}

class HikeViewModel(app: Application) : AndroidViewModel(app) {
    private val sb = app as SwitchbackApp
    val repo = sb.repository
    val recorder = sb.recorder
    val trail: StateFlow<TrailState> = repo.state
    val rec: StateFlow<RecState> = recorder.state
    val restored: StateFlow<Boolean> = sb.restored

    var sheet by mutableStateOf<Sheet>(Sheet.None)
    var review by mutableStateOf<Review?>(null)
        private set
    var flow by mutableStateOf<Flow?>(null)

    /** Keep the map on you while recording, until you pan it yourself. */
    var follow by mutableStateOf(true)

    /** The junction card the hiker closed, so it stays hidden until they walk away. */
    var aheadHidden: Node? = null

    /** Bumped to ask the map to fit the current hike or review track. */
    var fitRequest by mutableStateOf(0)
        private set

    // ------------------------------------------------------------------ recording

    fun startHike() {
        sb.usage.count("recordings_started")
        sheet = Sheet.None
        follow = true
        recorder.start()
        RecordingService.start(getApplication())
    }

    /** Resumes the GPS service for a recording restored after the app was killed. */
    fun resumeIfRecording() {
        val r = rec.value
        if (r.active) RecordingService.start(getApplication())
        if (r.reviewing && review == null) openReview()
    }

    fun stopHike(): Boolean {
        RecordingService.stop(getApplication())
        flow = null
        if (!recorder.stop()) return false
        openReview()
        return true
    }

    private fun openReview() {
        val pts = rec.value.points
        review = Review(0, pts.size - 1, Track.detectDrive(pts))
        sheet = Sheet.Review
        fitRequest++
    }

    fun trimRange(a: Int, b: Int) {
        val r = review ?: return
        val n = rec.value.points.size - 1
        val na = a.coerceIn(0, n)
        val nb = b.coerceIn(0, n)
        review = when {
            na != r.a -> r.copy(a = na.coerceAtMost(r.b - 3))
            nb != r.b -> r.copy(b = nb.coerceAtLeast(r.a + 3))
            else -> r
        }
    }

    fun trimDrive() {
        val r = review ?: return
        review = r.copy(b = r.drive?.at ?: r.b)
    }

    fun discardHike() {
        recorder.discard()
        review = null
        sheet = Sheet.None
    }

    /** Saves and reports how much new trail it unlocked, as the prototype's toast did. */
    fun saveHike(name: String, note: String, share: Boolean, activity: String, onSaved: (String) -> Unit) {
        sb.prefs.lastActivity = activity
        val r = review ?: return
        val s = rec.value
        val t0 = s.t0 ?: return
        val before = trail.value.ownLength
        val finalName = name.ifBlank { defaultName(t0 + (s.points[r.a].t * 1000).toLong()) }
        viewModelScope.launch {
            repo.save(
                NewHike(
                    finalName, note.trim(), t0, s.hasAlt, s.points, r.a, r.b,
                    s.marks.map(recorder::markLatLon), s.stubs.map(recorder::stubLatLon), s.elevStep, share, s.elevSource, activity,
                ),
            )
            recorder.saved()
            review = null
            sheet = Sheet.None
            sb.usage.count("hikes")
            sb.usage.count("distance_m", Track.stats(s.points, r.a, r.b).dist)
            sb.usage.count("moving_s", Track.stats(s.points, r.a, r.b).moving)
            if (share) sb.usage.count("hikes_shared")
            Sync.request(getApplication())
            val gained = trail.value.ownLength - before
            onSaved(if (gained > 20) "Saved. Unlocked ${Units.distance(gained)} of new trail" else "Saved “$finalName”")
        }
    }

    // ------------------------------------------------------------------ guided steps

    /** The last few seconds of GPS, if they're all good enough to mark without holding still. */
    private fun goodFixes() = recorder.goodRecentFixes(System.currentTimeMillis(), QUICK_MARK_ACC_M)

    /**
     * Mark the intersection you're standing at. Calibrates the compass only if Android says it needs it,
     * and holds still to average fixes only if the last few seconds of GPS weren't all within ±5 m.
     * With a good compass and signal it marks straight away.
     */
    fun markIntersection(compassNeedsCalibration: Boolean, toast: (String) -> Unit) {
        val s = rec.value
        if (!s.active) return
        val cur = s.cur ?: run { toast("Wait for a GPS fix first."); return }
        fun done(a: Track.Averaged?) {
            if (a != null) sb.usage.count("intersections")
            if (a != null) toast("Intersection marked from ${a.n} fixes, about ±${"%.1f".format(a.acc)} m")
        }
        val good = goodFixes()
        if (!compassNeedsCalibration && good != null) {
            done(recorder.markIntersection(cur, good))
            return
        }
        val steps = buildList {
            if (compassNeedsCalibration) add(FlowStep.figure8())
            // Re-checked after calibrating: the signal may have settled while waving the phone.
            if (good == null || compassNeedsCalibration) add(FlowStep.still("Hold still at the intersection").copy(skipIf = { goodFixes() != null }))
        }
        recorder.beginFlow()
        flow = Flow(
            steps.mapIndexed { i, st -> if (steps.size > 1) st.copy(step = i + 1 to steps.size) else st },
            onDone = {
                // Held still: average what was gathered. Skipped the wait: use the good recent fixes.
                val held = rec.value.flowFixes.orEmpty().size >= 3 && goodFixes() == null
                done(recorder.markIntersection(cur, if (held) null else goodFixes()))
            },
            onCancel = { recorder.endFlow() },
        )
    }

    /** Stub a side trail you're not taking: walk 20 ft down it and back, then hold still. */
    fun stubTrail(heading: () -> Double?, toast: (String) -> Unit) {
        val s = rec.value
        if (!s.active) return
        val cur = s.cur
        val last = s.marks.lastOrNull()
        if (cur == null || last == null || hypot(last.x - cur.x, last.y - cur.y) > 40) {
            toast("Mark the intersection first, then stub its side trails.")
            return
        }
        recorder.beginFlow()
        flow = Flow(
            listOf(
                FlowStep(
                    FlowStep.Kind.Walk, "Walk 20 ft down the side trail",
                    "Walk about 20 feet down the trail you’re skipping, turn around, and come back to the intersection. Then tap I’m back.",
                    1, cta = "I’m back", step = 1 to 2,
                ),
                FlowStep.still("Hold still back at the intersection").copy(step = 2 to 2, skipIf = { goodFixes() != null }),
            ),
            onDone = {
                val r = recorder.stubTrail(heading())
                if (r == null) toast("Couldn’t tell which way the trail goes. Try again.")
                else {
                    val (b, walked) = r
                    val dir = "${Angles.cardinal(b)} (${Math.round(b)}°)"
                    sb.usage.count("stubs")
                    toast(if (walked) "Stub saved, heading $dir" else "Stub saved using the compass, heading $dir")
                }
            },
            onCancel = { recorder.endFlow() },
        )
    }

    fun calibrate(toast: (String) -> Unit) {
        flow = Flow(listOf(FlowStep.figure8()), onDone = { toast("Calibration complete") })
    }

    fun setBushwhack(on: Boolean) = recorder.setBushwhack(on)

    // ------------------------------------------------------------------ hikes, trails, routes

    private val community = Community(sb.supabase)
    private var communityBox: DoubleArray? = null
    private var communityJob: kotlinx.coroutines.Job? = null

    /**
     * Loads community trails for the area on screen, padded by half a screen each way so small pans don't
     * refetch. Skipped while the view is still inside the last area loaded.
     */
    fun loadCommunity(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double) {
        if (!sb.supabase.configured) return
        val b = communityBox
        if (b != null && minLat >= b[0] && maxLat <= b[1] && minLon >= b[2] && maxLon <= b[3]) return
        val dLat = (maxLat - minLat) / 2
        val dLon = (maxLon - minLon) / 2
        val box = doubleArrayOf(minLat - dLat, maxLat + dLat, minLon - dLon, maxLon + dLon)
        communityJob?.cancel()
        communityJob = viewModelScope.launch {
            kotlinx.coroutines.delay(600) // let the map settle
            runCatching { community.inArea(box[0], box[1], box[2], box[3]) }.onSuccess {
                communityBox = box
                repo.setCommunity(it)
            }
        }
    }

    fun requestFit() {
        fitRequest++
    }

    fun openHike(id: Long) {
        sheet = Sheet.HikeDetail(id)
        fitRequest++
    }

    fun setShared(id: Long, shared: Boolean) = viewModelScope.launch {
        repo.setShared(id, shared)
        Sync.request(getApplication())
    }

    /** Switching hike/paddle redoes elevation (and fetches tide and waves for paddles) on the next sync. */
    fun setActivity(id: Long, activity: String) = viewModelScope.launch {
        repo.setActivity(id, activity)
        Sync.request(getApplication())
    }

    var mapFilter by mutableStateOf(sb.prefs.mapFilter)
        private set

    fun chooseMapFilter(f: String) {
        mapFilter = f
        repo.setFilter(f)
    }

    val lastActivity: String get() = sb.prefs.lastActivity

    fun deleteHike(id: Long) = viewModelScope.launch {
        repo.delete(id)
        sheet = Sheet.None
    }

    fun showEdge(e: Edge) {
        sheet = Sheet.EdgeDetail(e)
    }

    fun nameEdge(e: Edge, name: String, onDone: (Edge?) -> Unit) = viewModelScope.launch {
        val net0 = trail.value.net
        val mid = net0.pointAlong(e, e.len / 2)
        repo.nameEdge(e, name)
        // The network rebuilds with new objects; find the same trail again by its midpoint.
        val next = trail.value.let { s -> s.net.nearestOnNet(mid.x, mid.y, 5.0)?.e }
        onDone(next)
    }

    fun openPlanner(n: Node) {
        sb.usage.count("planner_opened")
        sheet = Sheet.Planner(Route(n, emptyList()))
    }

    fun extendRoute(r: Route, leg: TrailNetwork.Leg) {
        sheet = Sheet.Planner(r.plus(leg))
    }

    fun closeSheet() {
        if (sheet == Sheet.Review) return
        sheet = Sheet.None
    }

    /** Where you are: the live recording position, else the last GPS fix. */
    fun meXY(fix: Fix?): XY? = rec.value.cur ?: fix?.let { f -> repo.projection()?.toXY(f.lat, f.lon) }

    /** Compass heading if there is one, else the direction of the last few recorded points (`myHeading`). */
    fun myHeading(compass: Double?): Double? {
        if (compass != null) return compass
        val p = rec.value.points
        if (rec.value.active && p.size > 3) {
            val a = p[maxOf(0, p.size - 8)]
            val b = p.last()
            if (hypot(b.x - a.x, b.y - a.y) > 5) return Angles.bearing(b.x - a.x, b.y - a.y)
        }
        return null
    }

    companion object {
        /** Marking without holding still needs every fix in the last 5 s within this many metres. */
        const val QUICK_MARK_ACC_M = 5.0

        /** "Saturday morning hike" (`defaultName`). */
        fun defaultName(t: Long): String {
            val c = Calendar.getInstance().apply { timeInMillis = t }
            val h = c.get(Calendar.HOUR_OF_DAY)
            val part = if (h < 12) "morning" else if (h < 17) "afternoon" else "evening"
            return "${SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(t))} $part hike"
        }
    }
}

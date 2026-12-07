package app.switchback.record

import android.location.Location
import android.os.Build
import app.switchback.data.RecordingDao
import app.switchback.data.RecordingMarkEntity
import app.switchback.data.RecordingPointEntity
import app.switchback.data.RecordingStateEntity
import app.switchback.data.RecordingStubEntity
import app.switchback.data.TrailRepository
import app.switchback.engine.trailnet.LatLon
import app.switchback.engine.trailnet.LocalProjection
import app.switchback.engine.trailnet.TrailNetwork
import app.switchback.engine.trailnet.XY
import app.switchback.engine.track.Elevation
import app.switchback.engine.track.Track
import app.switchback.engine.track.TrackPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlin.math.hypot

class RecMark(val x: Double, val y: Double, val lat: Double, val lon: Double, val acc: Double)
class RecStub(val x: Double, val y: Double, val lat: Double, val lon: Double, val bearing: Double)

/** The hike being recorded, as the prototype's `rec` object. Coordinates are in the repository's grid. */
data class RecState(
    val active: Boolean = false,
    /** Stopped and waiting to be saved or discarded. */
    val reviewing: Boolean = false,
    val t0: Long? = null,
    val points: List<TrackPoint> = emptyList(),
    val marks: List<RecMark> = emptyList(),
    val stubs: List<RecStub> = emptyList(),
    val cur: XY? = null,
    val acc: Double? = null,
    val hasAlt: Boolean = false,
    val bw: Boolean = false,
    val newDist: Double = 0.0,
    /** Fixes gathered while a guided step (hold still, walk the side trail) is open, else null. */
    val flowFixes: List<Track.Fix>? = null,
    /** Climb threshold for the filtered elevation profile, set when the hike stops. */
    val elevStep: Double = Track.ELEV_STEP_M,
    /** "baro", "gps" or "none", set with [elevStep]. */
    val elevSource: String = "gps",
) {
    val exists get() = active || reviewing
}

/**
 * Records hikes. Every kept point is written to the database straight away, so a killed app or a phone
 * restart loses nothing; [restore] picks the hike back up. Fixes arrive from [RecordingService].
 */
class Recorder(
    private val dao: RecordingDao,
    private val repo: TrailRepository,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(RecState())
    val state: StateFlow<RecState> = _state
    /** Database writes run one at a time, in order, so a discard can't be overtaken by a late point. */
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (w in writes) {
                // One failed write must not stop the queue; the next state write repairs the row.
                runCatching { w() }.onFailure { android.util.Log.e("Recorder", "write failed", it) }
            }
        }
    }

    private fun write(block: suspend () -> Unit) {
        writes.trySend(block)
    }

    /** Waits until every queued write has reached the database. */
    suspend fun flush() {
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        writes.send { done.complete(Unit) }
        done.await()
    }

    private val proj: LocalProjection? get() = repo.projection()
    private val net: TrailNetwork get() = repo.state.value.net

    /** Loads an unfinished recording left in the database. */
    suspend fun restore() {
        val st = dao.state() ?: return
        val pts = dao.points()
        val first = pts.firstOrNull()
        first?.let { repo.ensureOrigin(it.lat, it.lon, allowMove = false) }
        val p = proj
        fun xy(lat: Double, lon: Double) = p?.toXY(lat, lon) ?: XY(0.0, 0.0)
        _state.value = RecState(
            active = st.active,
            reviewing = !st.active,
            t0 = st.startedAt,
            points = pts.map { r ->
                xy(r.lat, r.lon).let { TrackPoint(it.x, it.y, r.tSeconds, r.elevationM, r.bushwhack, r.lat, r.lon, r.known, r.gpsAltM, r.vaccM, r.baroM) }
            },
            marks = dao.marks().map { m -> xy(m.lat, m.lon).let { RecMark(it.x, it.y, m.lat, m.lon, m.accuracyM) } },
            stubs = dao.stubs().map { s -> xy(s.lat, s.lon).let { RecStub(it.x, it.y, s.lat, s.lon, s.bearingDeg) } },
            cur = pts.lastOrNull()?.let { xy(it.lat, it.lon) },
            hasAlt = st.hasAltitude,
            bw = st.bushwhack,
            newDist = st.newDistanceM,
        )
        if (!st.active) _state.update { withProfile(it) }
    }

    /** Replaces raw elevations with the filtered profile (see [Elevation]). */
    private fun withProfile(s: RecState): RecState {
        val prof = Elevation.profile(s.points.map { Elevation.Sample(it.t, it.gps ?: if (it.baro == null) it.e else null, it.vacc, it.baro) })
        if (prof.e.size != s.points.size) return s
        return s.copy(
            points = s.points.mapIndexed { i, p -> p.copy(e = prof.e[i]) },
            hasAlt = prof.hasAlt,
            elevStep = prof.step,
            elevSource = when (prof.source) {
                Elevation.Source.Barometer -> "baro"
                Elevation.Source.Gps -> "gps"
                Elevation.Source.None -> "none"
            },
        )
    }

    /** Current elevation from the filtered profile of the last few minutes, for the live panel. */
    fun liveElevation(): Double? {
        val pts = _state.value.points.takeLast(300)
        if (pts.isEmpty()) return null
        val prof = Elevation.profile(pts.map { Elevation.Sample(it.t, it.gps, it.vacc, it.baro) })
        return if (prof.hasAlt) prof.e.last() else null
    }

    fun start() {
        _state.value = RecState(active = true)
        persistState()
    }

    fun setBushwhack(on: Boolean) {
        _state.update { it.copy(bw = on) }
        persistState()
    }

    /** Fixes from the last few seconds, kept for marking an intersection without waiting. */
    private val recent = ArrayDeque<Pair<Long, Track.Fix>>()

    /**
     * Ports the prototype's `onFix`: at most one point a second, and none worse than ±50 m.
     * [gpsAlt] is height above sea level (the service converts it), [baro] barometric height if the phone has one.
     */
    fun onFix(loc: Location, gpsAlt: Double? = altitude(loc), baro: Double? = null) {
        val s0 = _state.value
        if (!s0.active) return
        repo.ensureOrigin(loc.latitude, loc.longitude, allowMove = false)
        val p = proj ?: return
        val t0 = s0.t0 ?: loc.time
        val q = p.toXY(loc.latitude, loc.longitude)
        val t = (loc.time - t0) / 1000.0
        val acc = if (loc.hasAccuracy()) loc.accuracy.toDouble() else 10.0
        val alt = gpsAlt
        val vacc = if (loc.hasVerticalAccuracy()) loc.verticalAccuracyMeters.toDouble() else null
        recent.addLast(loc.time to Track.Fix(q.x, q.y, acc))
        while (recent.size > 20) recent.removeFirst()
        var s = s0.copy(
            t0 = t0, cur = q, acc = acc, hasAlt = s0.hasAlt || alt != null || baro != null,
            flowFixes = s0.flowFixes?.plus(Track.Fix(q.x, q.y, acc)),
        )
        val last = s.points.lastOrNull()
        if ((last != null && t - last.t < 1) || (last != null && acc > 50)) {
            _state.value = s
            if (s0.t0 == null) persistState()
            return
        }
        val known = net.nearestOnNet(q.x, q.y, TrailNetwork.MATCH) != null
        if (last != null && !known && !s.bw) s = s.copy(newDist = s.newDist + hypot(q.x - last.x, q.y - last.y))
        val pt = TrackPoint(q.x, q.y, t, alt ?: last?.e ?: 0.0, s.bw, loc.latitude, loc.longitude, known, alt, vacc, baro)
        s = s.copy(points = s.points + pt)
        _state.value = s
        val seq = s.points.size - 1
        write {
            dao.addPoint(RecordingPointEntity(seq, pt.lat, pt.lon, pt.t, pt.e, pt.bw, pt.known, pt.gps, pt.vacc, pt.baro))
            dao.putState(stateEntity(s))
        }
    }

    private fun altitude(loc: Location): Double? = when {
        Build.VERSION.SDK_INT >= 34 && loc.hasMslAltitude() -> loc.mslAltitudeMeters
        loc.hasAltitude() -> loc.altitude
        else -> null
    }

    /**
     * Fixes from the last [windowMs] if there are at least [minCount] and every one is within [maxAcc] metres:
     * a signal good enough to mark an intersection without holding still.
     */
    fun goodRecentFixes(nowMs: Long, maxAcc: Double, windowMs: Long = 5000, minCount: Int = 3): List<Track.Fix>? {
        val r = recent.filter { nowMs - it.first <= windowMs }.map { it.second }
        return r.takeIf { it.size >= minCount && it.all { f -> f.acc <= maxAcc } }
    }

    fun latestFixTime(): Long? = recent.lastOrNull()?.first

    fun beginFlow() = _state.update { it.copy(flowFixes = emptyList()) }
    fun endFlow() = _state.update { it.copy(flowFixes = null) }

    /** Marks the intersection at the average of the fixes taken while holding still. */
    fun markIntersection(fallback: XY, fixes: List<Track.Fix>? = null): Track.Averaged? {
        val s = _state.value
        val p = proj ?: return null
        val a = Track.averageFixes(fixes ?: s.flowFixes.orEmpty(), Track.Fix(fallback.x, fallback.y, s.acc ?: 10.0))
        val ll = p.toLatLon(a.x, a.y)
        _state.update { it.copy(marks = it.marks + RecMark(a.x, a.y, ll.lat, ll.lon, a.acc), flowFixes = null) }
        write { dao.addMark(RecordingMarkEntity(lat = ll.lat, lon = ll.lon, accuracyM = a.acc)) }
        return a
    }

    /** Stubs a side trail from the last mark toward the farthest fix walked, or the compass if you didn't move. */
    fun stubTrail(compassHeading: Double?): Pair<Double, Boolean>? {
        val s = _state.value
        val mark = s.marks.lastOrNull() ?: return null
        var far: Track.Fix? = null
        var fd = 0.0
        for (q in s.flowFixes.orEmpty()) {
            val d = hypot(q.x - mark.x, q.y - mark.y)
            if (d > fd) { fd = d; far = q }
        }
        val walked = fd > 3 && far != null
        val bearing = if (walked) app.switchback.engine.Angles.bearing(far!!.x - mark.x, far.y - mark.y) else compassHeading ?: return null
        _state.update { it.copy(stubs = it.stubs + RecStub(mark.x, mark.y, mark.lat, mark.lon, bearing), flowFixes = null) }
        write { dao.addStub(RecordingStubEntity(lat = mark.lat, lon = mark.lon, bearingDeg = bearing)) }
        return bearing to walked
    }

    /** Stops recording. Returns false (and clears it) if the hike was too short to keep. */
    fun stop(): Boolean {
        val s = _state.value
        if (s.points.size < 5) {
            discard()
            return false
        }
        _state.value = withProfile(s.copy(active = false, reviewing = true, bw = false, flowFixes = null))
        persistState()
        return true
    }

    fun discard() {
        _state.value = RecState()
        write { dao.clear() }
    }

    /** After saving. The repository cleared the tables; clear again behind any write still queued. */
    fun saved() {
        _state.value = RecState()
        write { dao.clear() }
    }

    fun markLatLon(m: RecMark) = LatLon(m.lat, m.lon) to m.acc
    fun stubLatLon(s: RecStub) = LatLon(s.lat, s.lon) to s.bearing

    private fun stateEntity(s: RecState) =
        RecordingStateEntity(startedAt = s.t0, active = s.active, hasAltitude = s.hasAlt, bushwhack = s.bw, newDistanceM = s.newDist)

    private fun persistState() {
        val s = _state.value
        write { if (s.exists) dao.putState(stateEntity(s)) }
    }
}

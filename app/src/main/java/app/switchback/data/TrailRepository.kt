package app.switchback.data

import app.switchback.Prefs
import app.switchback.engine.trailnet.Edge
import app.switchback.engine.trailnet.LatLon
import app.switchback.engine.trailnet.LocalProjection
import app.switchback.engine.trailnet.NamedPoint
import app.switchback.engine.trailnet.NetHike
import app.switchback.engine.trailnet.TrailNetwork
import app.switchback.engine.trailnet.XY
import app.switchback.engine.track.HikeStats
import app.switchback.engine.track.Track
import app.switchback.engine.track.TrackPoint
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlin.math.abs
import kotlin.math.roundToInt

/** A saved hike with its track in lat/lon, as stored. */
data class Hike(
    val id: Long,
    val name: String,
    val note: String,
    val date: Long,
    val hasAlt: Boolean,
    val stats: HikeStats,
    val points: List<TrackPointEntity>,
    val marks: List<IntersectionMarkEntity>,
    val stubs: List<TrailStubEntity>,
    /** On the community trail map. */
    val shared: Boolean = false,
    /** "hike" or "paddle". */
    val activity: String = "hike",
    /** Paddles: tide and waves while out (see SeaConditions), or null until fetched. */
    val conditions: String? = null,
)

/** A hike projected into the network's local metres, for drawing. */
class HikeXY(val pts: List<TrackPoint>, val marks: List<XY>, val stubs: List<Pair<XY, Double>>)

/**
 * Everything derived from saved hikes, plus community hikes shared by others in the area on screen.
 * [proj] is null until there's an origin (first hike or first fix).
 */
class TrailState(
    val proj: LocalProjection?,
    val hikes: List<Hike>,
    val net: TrailNetwork,
    val names: List<TrailNameEntity>,
    private val xy: Map<Long, HikeXY>,
) {
    fun xy(id: Long): HikeXY? = xy[id]

    /** Walked on at least one of your own hikes, as opposed to only by the community. */
    fun isMine(e: app.switchback.engine.trailnet.Edge): Boolean = e.walked.any { !it.startsWith(COMMUNITY_PREFIX) }

    /** Length of trail you've walked yourself. */
    val ownLength: Double get() = net.edges.filter(::isMine).sumOf { it.len }

    companion object {
        val EMPTY = TrailState(null, emptyList(), TrailNetwork.build(emptyList()), emptyList(), emptyMap())

        /** Network hike ids from the community map start with this. */
        const val COMMUNITY_PREFIX = "c:"
    }
}

/** Input for saving a recorded hike. Points carry lat/lon; [a]..[b] is the trimmed range. */
class NewHike(
    val name: String,
    val note: String,
    val t0: Long,
    val hasAlt: Boolean,
    val points: List<TrackPoint>,
    val a: Int,
    val b: Int,
    val marks: List<Pair<LatLon, Double>>,
    val stubs: List<Pair<LatLon, Double>>,
    /** Climb threshold for the points' filtered elevation (see Elevation). */
    val elevStep: Double = Track.ELEV_STEP_M,
    /** Share to the community trail map. */
    val shared: Boolean = false,
    /** Where the points' elevation came from ("baro", "gps", "none"); terrain is added later when online. */
    val elevSource: String = "gps",
    /** "hike" or "paddle". */
    val activity: String = "hike",
)

@OptIn(ExperimentalCoroutinesApi::class)
class TrailRepository(private val db: SwitchbackDatabase, private val prefs: Prefs, scope: CoroutineScope) {
    private val dao = db.hikeDao()

    /**
     * Origin of the local metre grid, kept in settings like the prototype's geoOrigin. Moves to where you are
     * when you're more than 0.3° away and not recording, so the flat projection stays accurate.
     */
    private val origin = MutableStateFlow(prefs.origin)

    /** Community hikes for the area on screen (see [setCommunity]). */
    private val community = MutableStateFlow<List<app.switchback.online.CommunityHike>>(emptyList())

    fun setCommunity(hikes: List<app.switchback.online.CommunityHike>) {
        community.value = hikes
    }

    /** Which outings make up the trail map: "all", "hike" or "paddle". */
    private val filter = MutableStateFlow(prefs.mapFilter)

    fun setFilter(f: String) {
        prefs.mapFilter = f
        filter.value = f
    }

    suspend fun setActivity(id: Long, activity: String) = dao.setActivity(id, activity)

    val state: StateFlow<TrailState> = combine(dao.observeHikes(), dao.observeTrailNames(), origin, community, filter) { _, _, o, c, f -> Triple(o, c, f) }
        .mapLatest { (o, c, f) -> load(o, c, f) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, TrailState.EMPTY)

    /** The grid as of now, without waiting for the network to rebuild after an origin change. */
    fun projection(): LocalProjection? = origin.value?.let { o ->
        cachedProj?.takeIf { it.origin == o } ?: LocalProjection(o).also { cachedProj = it }
    }

    @Volatile private var cachedProj: LocalProjection? = null

    fun ensureOrigin(lat: Double, lon: Double, allowMove: Boolean) {
        val o = origin.value
        if (o == null || (allowMove && (abs(lat - o.lat) > .3 || abs(lon - o.lon) > .3))) {
            val n = LatLon(lat, lon)
            prefs.origin = n
            origin.value = n
        }
    }

    private suspend fun load(o: LatLon?, community: List<app.switchback.online.CommunityHike> = emptyList(), filter: String = "all"): TrailState {
        fun shown(activity: String) = filter == "all" || filter == activity
        val hikes = dao.hikes()
        val points = dao.allPoints().groupBy { it.hikeId }
        val marks = dao.allMarks().groupBy { it.hikeId }
        val stubs = dao.allStubs().groupBy { it.hikeId }
        val names = dao.trailNames()
        val list = hikes.map { h ->
            Hike(
                h.id, h.name, h.note, h.startedAt, h.hasAltitude,
                HikeStats(
                    dist = h.distanceM, total = h.totalS, moving = h.movingS, breaks = h.totalS - h.movingS,
                    gain = h.gainM, loss = h.lossM, high = h.highM, top = h.topSpeedMs,
                    avg = if (h.totalS > 0) h.distanceM / h.totalS else 0.0,
                    mov = if (h.movingS > 0) h.distanceM / h.movingS else 0.0, bw = h.bushwhackM,
                ),
                points[h.id].orEmpty(), marks[h.id].orEmpty(), stubs[h.id].orEmpty(),
                h.shared, h.activity, h.conditions,
            )
        }
        val origin = o ?: list.lastOrNull()?.points?.firstOrNull()?.let { LatLon(it.lat, it.lon) }?.also {
            prefs.origin = it
            this.origin.value = it
        } ?: return TrailState(null, list, TrailNetwork.build(emptyList()), names, emptyMap())
        val proj = LocalProjection(origin)
        val xy = list.associate { h ->
            h.id to HikeXY(
                h.points.map { p ->
                    val q = proj.toXY(p.lat, p.lon)
                    TrackPoint(q.x, q.y, p.tSeconds, p.elevationM ?: 0.0, p.bushwhack, p.lat, p.lon)
                },
                h.marks.map { proj.toXY(it.lat, it.lon) },
                h.stubs.map { proj.toXY(it.lat, it.lon) to it.bearingDeg.toDouble() },
            )
        }
        // Others' hikes join the network, minus the copies of your own shared hikes.
        val mine = hikes.mapNotNull { it.remoteId }.toSet()
        val others = community.filter { it.id !in mine && it.points.size > 1 && shown(it.activity) }.map { c ->
            NetHike(
                TrailState.COMMUNITY_PREFIX + c.id, c.startedAt, c.hasAlt,
                c.points.map { p -> proj.toXY(p[0], p[1]).let { TrackPoint(it.x, it.y, p[2], p.getOrElse(3) { 0.0 }, p.getOrElse(4) { 0.0 } > 0) } },
                c.marks.map { m -> proj.toXY(m[0], m[1]) },
                c.stubs.map { s -> proj.toXY(s[0], s[1]) to s.getOrElse(2) { 0.0 } },
            )
        }
        val net = TrailNetwork.build(
            list.filter { shown(it.activity) }.map { h -> xy.getValue(h.id).let { NetHike(h.id.toString(), h.date, h.hasAlt, it.pts, it.marks, it.stubs) } } + others,
            names.map { n -> proj.toXY(n.lat, n.lon).let { NamedPoint(it.x, it.y, n.name) } },
        )
        return TrailState(proj, list, net, names, xy)
    }

    /** Saves the trimmed hike and returns its id once the network has been rebuilt with it. */
    suspend fun save(h: NewHike): Long {
        val full = h.points.subList(h.a, h.b + 1)
        var st = Track.stats(full, elevStep = h.elevStep)
        // On the water there's no climbing; the water level is set from the terrain model once online.
        val paddle = h.activity == "paddle"
        if (!h.hasAlt || paddle) st = st.copy(gain = 0.0, loss = 0.0, high = 0.0)
        val t0 = full[0].t
        val simplified = Track.simplify(full)
        val id = db.withTransaction {
            dao.saveHike(
                HikeEntity(
                    name = h.name, note = h.note, startedAt = h.t0 + (t0 * 1000).toLong(), hasAltitude = h.hasAlt,
                    distanceM = st.dist, totalS = st.total, movingS = st.moving, gainM = st.gain, lossM = st.loss,
                    highM = st.high, topSpeedMs = st.top, bushwhackM = st.bw, shared = h.shared, elevationSource = h.elevSource, activity = h.activity,
                ),
                simplified.mapIndexed { i, q ->
                    TrackPointEntity(0, i, r6(q.lat), r6(q.lon), ((q.t - t0) * 10).roundToInt() / 10.0, if (paddle) 0.0 else (q.e * 10).roundToInt() / 10.0, q.bw)
                },
                h.marks.map { (ll, acc) -> IntersectionMarkEntity(hikeId = 0, lat = r6(ll.lat), lon = r6(ll.lon), accuracyM = (acc * 10).roundToInt() / 10.0) },
                h.stubs.map { (ll, b) -> TrailStubEntity(hikeId = 0, lat = r6(ll.lat), lon = r6(ll.lon), bearingDeg = b.roundToInt()) },
            ).also { db.recordingDao().clear() }
        }
        state.first { s -> s.hikes.any { it.id == id } }
        return id
    }

    suspend fun delete(id: Long) = dao.deleteHike(id)

    suspend fun setShared(id: Long, shared: Boolean) = dao.setShared(id, shared)

    /** "Share all hikes" shares every saved hike; "Share nothing" takes them all off the map. */
    suspend fun setAllShared(shared: Boolean) = dao.setAllShared(shared)

    /**
     * One-time clean-up of hikes saved before elevation filtering: their stored heights were raw GPS
     * heights above the ellipsoid. Converts them to sea level where the phone can ([toSeaLevel] returns null
     * otherwise), filters them like a GPS-only recording, and recomputes climb, descent and high point.
     */
    suspend fun refilterElevation(toSeaLevel: (Double, Double, Double) -> Double?) {
        val hikes = dao.hikes()
        val points = dao.allPoints().groupBy { it.hikeId }
        db.withTransaction {
            for (h in hikes) {
                if (!h.hasAltitude) continue
                val ps = points[h.id]?.takeIf { it.size > 1 } ?: continue
                val prof = app.switchback.engine.track.Elevation.profile(
                    ps.map { p -> app.switchback.engine.track.Elevation.Sample(p.tSeconds, p.elevationM?.let { e -> toSeaLevel(p.lat, p.lon, e) ?: e }) },
                )
                if (!prof.hasAlt) continue
                val updated = ps.mapIndexed { i, p -> p.copy(elevationM = (prof.e[i] * 10).roundToInt() / 10.0) }
                dao.updatePoints(updated)
                // Climb and high point don't depend on position, so a stand-in track is enough.
                val st = Track.stats(updated.map { TrackPoint(0.0, 0.0, it.tSeconds, it.elevationM ?: 0.0) }, elevStep = prof.step)
                dao.updateHike(h.copy(gainM = st.gain, lossM = st.loss, highM = st.high))
            }
        }
    }

    /** Names a trail: drops names that pointed at it and anchors the new one at its middle (`nameEdge`). */
    suspend fun nameEdge(e: Edge, name: String) {
        val s = state.value
        val proj = s.proj ?: return
        val stale = s.names.filter { n ->
            val q = proj.toXY(n.lat, n.lon)
            s.net.nearestOnNet(q.x, q.y, 15.0)?.e === e
        }.map { it.id }
        db.withTransaction {
            if (stale.isNotEmpty()) dao.deleteTrailNames(stale)
            if (name.isNotEmpty()) {
                val mid = s.net.pointAlong(e, e.len / 2)
                val ll = proj.toLatLon(mid.x, mid.y)
                dao.insertTrailName(TrailNameEntity(lat = r6(ll.lat), lon = r6(ll.lon), name = name))
            }
        }
    }

    private fun r6(v: Double) = Math.round(v * 1e6) / 1e6
}

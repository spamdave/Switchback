package app.switchback.engine.trailnet

import app.switchback.engine.Angles
import app.switchback.engine.Units
import app.switchback.engine.track.Track
import app.switchback.engine.track.TrackPoint
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * The trail network, ported from the prototype's "trail network" section. Every saved hike is replayed
 * in date order: stretches that follow mapped trail strengthen it, stretches off the network become new
 * edges, and junctions appear where tracks leave, rejoin or cross. Coordinates are local metres
 * (x east, y south). Thresholds are the prototype's and were tuned on real tracks; keep them.
 */

enum class EdgeKind { Trail, Bushwhack }

/** A point on an edge. [e] is averaged elevation over [n] passes, or null without elevation data. */
class NetPt(val x: Double, val y: Double, var e: Double?, var n: Int) {
    fun moved(x: Double, y: Double) = NetPt(x, y, e, n)
    fun copy() = NetPt(x, y, e, n)
}

class Node internal constructor(val id: Int, x: Double, y: Double, marked: Boolean) {
    var x = x; internal set
    var y = y; internal set

    /** Marked on the trail with the intersection tool, so it survives merging. */
    var marked = marked; internal set

    /** 1-based number shown on the map. */
    var label = 0; internal set
}

class Edge internal constructor(
    val id: Int,
    val a: Node,
    val b: Node,
    val pts: MutableList<NetPt>,
    val walked: MutableSet<String>,
    val first: Long,
    val kind: EdgeKind,
) {
    var name: String = ""
    var cum: DoubleArray = DoubleArray(0); internal set
    var len = 0.0; internal set
    var hasElev = false; internal set

    /** Metres climbed travelling a→b and b→a. */
    var upAB = 0.0; internal set
    var upBA = 0.0; internal set

    internal fun finalizeLength() {
        cum = DoubleArray(pts.size)
        for (i in 1 until pts.size) cum[i] = cum[i - 1] + hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        len = cum.last()
    }
}

class Stub internal constructor(val node: Node, val bearing: Double)

/** Nearest point on the network: edge, segment index [i] (pts[i-1]..pts[i]), fraction [t], distance [d]. */
class Match(val e: Edge, val i: Int, val t: Double, val d: Double, val x: Double, val y: Double)

/** One way out of a node. [up] and [down] are metres of climb and descent heading out along it. */
class Branch(val e: Edge, val from: Node, val to: Node, val bearing: Double, val up: Double, val down: Double, val difficulty: Int)

/** A saved hike in local metres. Elevations are ignored when [hasAlt] is false. */
class NetHike(
    val id: String,
    val date: Long,
    val hasAlt: Boolean,
    val pts: List<TrackPoint>,
    val marks: List<XY> = emptyList(),
    val stubs: List<Pair<XY, Double>> = emptyList(),
)

class NamedPoint(val x: Double, val y: Double, val name: String)

class TrailNetwork private constructor() {
    val nodes = mutableListOf<Node>()
    val edges = mutableListOf<Edge>()
    val stubs = mutableListOf<Stub>()

    /** Stubs that turned out to be trails already mapped. */
    var explored = 0; private set

    private val index = HashMap<Long, MutableList<SegRef>>()
    private var nid = 0
    private var eid = 0
    private var curKind = EdgeKind.Trail

    private class SegRef(val e: Edge, val i: Int)

    private class SPt(val x: Double, val y: Double, var e: Double?)

    companion object {
        const val CELL = 30.0
        const val MATCH = 14.0
        const val SNAP = 20.0

        val DIFFICULTY = listOf("No elevation data", "Easy", "Moderate", "Hard", "Very hard")

        /** Builds the whole network from scratch (`buildNetwork`). */
        fun build(hikes: List<NetHike>, names: List<NamedPoint> = emptyList()): TrailNetwork {
            val net = TrailNetwork()
            if (hikes.isEmpty()) return net
            val ord = hikes.sortedBy { it.date }
            for (h in ord) net.addHike(h)
            for (h in ord) for (m in h.marks) net.addMark(m.x, m.y)
            val pend = mutableListOf<Pair<Node, Double>>()
            for (h in ord) for ((s, bearing) in h.stubs) {
                val n = net.nodeNear(s.x, s.y, 30.0) ?: net.splitAt(s.x, s.y, SNAP)
                if (n != null) pend.add(n to bearing)
            }
            net.mergeDeg2(pend.map { it.first }.toSet())
            for ((n, b) in pend) net.addStub(n, b)
            net.nodes.retainAll { n -> n.marked || net.edges.any { it.a === n || it.b === n } }
            net.nodes.forEachIndexed { i, n -> n.label = i + 1 }
            for (e in net.edges) net.edgeStats(e)
            for (a in names) net.nearestOnNet(a.x, a.y, 15.0)?.let { it.e.name = a.name }
            return net
        }

        private fun cellKey(cx: Int, cy: Int): Long = (cx.toLong() shl 32) or (cy.toLong() and 0xffffffffL)

        private fun dSeg(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double) =
            Geometry.distToSegment(px, py, ax, ay, bx, by)

        private fun lerpE(a: Double?, b: Double?, t: Double): Double? = if (a == null || b == null) null else a + (b - a) * t

        private fun brg(ax: Double, ay: Double, bx: Double, by: Double) = Angles.bearing(bx - ax, by - ay)
    }

    // ---------------------------------------------------------------- queries

    val totalLength: Double get() = edges.sumOf { it.len }
    val bushwhackLength: Double get() = edges.filter { it.kind == EdgeKind.Bushwhack }.sumOf { it.len }

    fun degree(n: Node): Int = edges.sumOf { (if (it.a === n) 1 else 0) + (if (it.b === n) 1 else 0) }

    fun nodeName(n: Node): String = when {
        n.marked -> "Intersection ${n.label}"
        degree(n) == 1 -> "Trail end ${n.label}"
        else -> "Junction ${n.label}"
    }

    fun edgeName(e: Edge): String = e.name.ifEmpty { if (e.kind == EdgeKind.Bushwhack) "bushwhack path" else "unnamed trail" }

    fun stubsAt(n: Node): List<Stub> = stubs.filter { it.node === n }

    /** Difficulty heading away from [n]: 0 without elevation, then Easy to Very hard by feet climbed per mile. */
    fun difficulty(e: Edge, n: Node): Int {
        if (!e.hasElev) return 0
        val climb = if (n === e.a) e.upAB else e.upBA
        val fpm = climb * Units.M2FT / max(.1, e.len * Units.M2MI)
        return if (fpm < 250) 1 else if (fpm < 500) 2 else if (fpm < 800) 3 else 4
    }

    /** The end you'd start from: nearest to [me], or without a position the harder way up (`awayFrom`). */
    fun awayFrom(e: Edge, me: XY?): Node {
        if (me == null) return if (difficulty(e, e.a) >= difficulty(e, e.b)) e.a else e.b
        return if (hypot(e.a.x - me.x, e.a.y - me.y) <= hypot(e.b.x - me.x, e.b.y - me.y)) e.a else e.b
    }

    fun pointAlong(e: Edge, d: Double): XY {
        var i = 1
        while (i < e.cum.size - 1 && e.cum[i] < d) i++
        val span = (e.cum[i] - e.cum[i - 1]).let { if (it == 0.0) 1.0 else it }
        val t = (d - e.cum[i - 1]) / span
        return XY(e.pts[i - 1].x + (e.pts[i].x - e.pts[i - 1].x) * t, e.pts[i - 1].y + (e.pts[i].y - e.pts[i - 1].y) * t)
    }

    /** Bearing of the first 25 m of [e] leaving [n]; [fromEnd] measures from the b end. */
    private fun branchBearing(e: Edge, n: Node, fromEnd: Boolean): Double {
        val p = if (!fromEnd) pointAlong(e, min(25.0, e.len)) else pointAlong(e, max(0.0, e.len - 25))
        return Angles.bearing(p.x - n.x, p.y - n.y)
    }

    /** Every way out of [n], sorted by bearing. A loop edge appears twice, once each way. */
    fun branches(n: Node): List<Branch> {
        val out = mutableListOf<Branch>()
        for (e in edges) {
            if (e.a === n) out.add(Branch(e, n, e.b, branchBearing(e, n, false), e.upAB, e.upBA, difficulty(e, n)))
            if (e.b === n) out.add(Branch(e, n, e.a, branchBearing(e, n, true), e.upBA, e.upAB, difficulty(e, n)))
        }
        return out.sortedBy { it.bearing }
    }

    /** A junction within 30 m with at least two ways (mapped or stubbed) to choose from. */
    fun nearNode(me: XY): Node? {
        var best: Node? = null
        var bd = 30.0
        for (n in nodes) {
            val d = hypot(n.x - me.x, n.y - me.y)
            if (d < bd && branches(n).size + stubsAt(n).size >= 2) { bd = d; best = n }
        }
        return best
    }

    class Leg(val e: Edge, val from: Node, val to: Node, val up: Double, val down: Double)

    /** Shortest mapped way from [from] to [to] by distance, or null if they aren't connected. */
    fun shortestPath(from: Node, to: Node): List<Leg>? {
        val dist = HashMap<Node, Double>().apply { nodes.forEach { put(it, Double.POSITIVE_INFINITY) }; put(from, 0.0) }
        val prev = HashMap<Node, Pair<Node, Branch>>()
        val done = HashSet<Node>()
        while (true) {
            var u: Node? = null
            for (n in nodes) if (n !in done && (u == null || dist.getValue(n) < dist.getValue(u))) u = n
            if (u == null || dist.getValue(u) == Double.POSITIVE_INFINITY) break
            done.add(u)
            for (br in branches(u)) {
                val nd = dist.getValue(u) + br.e.len
                if (nd < (dist[br.to] ?: Double.POSITIVE_INFINITY)) { dist[br.to] = nd; prev[br.to] = u to br }
            }
        }
        val legs = mutableListOf<Leg>()
        var n = to
        while (true) {
            val (f, br) = prev[n] ?: break
            legs.add(0, Leg(br.e, f, n, br.up, br.down))
            n = f
        }
        return if (n === from && legs.isNotEmpty()) legs else null
    }

    /** Nearest network point within [r] (`nearestOnNet`). With [dir], skips segments crossing it at over ~53°. */
    fun nearestOnNet(x: Double, y: Double, r: Double, dir: XY? = null, skip: Edge? = null): Match? {
        var best: Match? = null
        val seen = HashSet<Long>()
        val x0 = floor((x - r) / CELL).toInt(); val x1 = floor((x + r) / CELL).toInt()
        val y0 = floor((y - r) / CELL).toInt(); val y1 = floor((y + r) / CELL).toInt()
        for (cx in x0..x1) for (cy in y0..y1) {
            val c = index[cellKey(cx, cy)] ?: continue
            for (ref in c) {
                val key = ref.e.id * 1_000_000L + ref.i
                if (ref.e === skip || !seen.add(key)) continue
                val a = ref.e.pts[ref.i - 1]; val b = ref.e.pts[ref.i]
                val dx = b.x - a.x; val dy = b.y - a.y; val l2 = dx * dx + dy * dy
                val t = (if (l2 != 0.0) ((x - a.x) * dx + (y - a.y) * dy) / l2 else 0.0).coerceIn(0.0, 1.0)
                val px = a.x + t * dx; val py = a.y + t * dy
                val d = hypot(x - px, y - py)
                if (d > r || (best != null && d >= best.d)) continue
                if (dir != null && l2 > 1 && abs((dx * dir.x + dy * dir.y) / sqrt(l2)) < .6) continue
                best = Match(ref.e, ref.i, t, d, px, py)
            }
        }
        return best
    }

    fun nodeNear(x: Double, y: Double, r: Double): Node? {
        var best: Node? = null
        var bd = r
        for (n in nodes) {
            val d = hypot(n.x - x, n.y - y)
            if (d < bd) { bd = d; best = n }
        }
        return best
    }

    // ---------------------------------------------------------------- building blocks

    private fun segCells(ax: Double, ay: Double, bx: Double, by: Double, f: (Long) -> Unit) {
        val x0 = floor(min(ax, bx) / CELL).toInt(); val x1 = floor(max(ax, bx) / CELL).toInt()
        val y0 = floor(min(ay, by) / CELL).toInt(); val y1 = floor(max(ay, by) / CELL).toInt()
        for (cx in x0..x1) for (cy in y0..y1) f(cellKey(cx, cy))
    }

    private fun indexEdge(e: Edge) {
        for (i in 1 until e.pts.size) {
            segCells(e.pts[i - 1].x, e.pts[i - 1].y, e.pts[i].x, e.pts[i].y) { k -> index.getOrPut(k) { mutableListOf() }.add(SegRef(e, i)) }
        }
    }

    private fun unindexEdge(e: Edge) {
        for (i in 1 until e.pts.size) {
            segCells(e.pts[i - 1].x, e.pts[i - 1].y, e.pts[i].x, e.pts[i].y) { k -> index[k]?.removeAll { it.e === e } }
        }
    }

    private fun newNode(x: Double, y: Double, marked: Boolean = false) = Node(++nid, x, y, marked).also { nodes.add(it) }

    private fun newEdge(a: Node, b: Node, pts: MutableList<NetPt>, walked: Collection<String>, first: Long, kind: EdgeKind = curKind): Edge {
        pts[0] = pts[0].moved(a.x, a.y)
        pts[pts.size - 1] = pts[pts.size - 1].moved(b.x, b.y)
        val e = Edge(++eid, a, b, pts, walked.toMutableSet(), first, kind)
        e.finalizeLength()
        edges.add(e)
        indexEdge(e)
        return e
    }

    private fun removeEdge(e: Edge) {
        unindexEdge(e)
        edges.remove(e)
    }

    /** Splits [e] at fraction [t] of segment [i]; snaps to an end or nearby node unless [force]d onto a node. */
    private fun splitEdge(e: Edge, i: Int, t: Double, force: Node? = null): Node {
        val p0 = e.pts[i - 1]; val p1 = e.pts[i]
        val x = p0.x + (p1.x - p0.x) * t
        val y = p0.y + (p1.y - p0.y) * t
        val along = e.cum[i - 1] + t * (e.cum[i] - e.cum[i - 1])
        if (force == null) {
            if (along < SNAP) return e.a
            if (e.len - along < SNAP) return e.b
        }
        val near = force ?: nodeNear(x, y, SNAP)
        val n = if (near != null && near !== e.a && near !== e.b) near else (force ?: newNode(x, y))
        if (n === e.a || n === e.b) return n
        val p = NetPt(x, y, lerpE(p0.e, p1.e, t), 1)
        removeEdge(e)
        val e1 = newEdge(e.a, n, (e.pts.subList(0, i) + p.copy()).toMutableList(), e.walked, e.first, e.kind)
        val e2 = newEdge(n, e.b, (listOf(p.copy()) + e.pts.subList(i, e.pts.size)).toMutableList(), e.walked, e.first, e.kind)
        e1.name = e.name
        e2.name = e.name
        return n
    }

    /** Splits the network at the nearest point within [r] (prototype's `splitAt` uses 3 m, `splitAt2` [SNAP]). */
    private fun splitAt(x: Double, y: Double, r: Double): Node? = nearestOnNet(x, y, r)?.let { splitEdge(it.e, it.i, it.t) }

    private fun attach(m: Match?, px: Double, py: Double): Node {
        if (m != null) splitAt(m.x, m.y, 3.0)?.let { return it }
        return nodeNear(px, py, SNAP) ?: newNode(px, py)
    }

    private fun polyDist(xs: List<Double>, ys: List<Double>, i0: Int, i1: Int, x: Double, y: Double): Double {
        var m = Double.POSITIVE_INFINITY
        for (i in max(1, i0 + 1)..i1) m = min(m, dSeg(x, y, xs[i - 1], ys[i - 1], xs[i], ys[i]))
        return m
    }

    private fun polyDistRun(run: List<SPt>, i0: Int, i1: Int, x: Double, y: Double) =
        polyDist(run.map { it.x }, run.map { it.y }, i0, i1, x, y)

    private fun polyDistEdge(e: Edge, x: Double, y: Double) =
        polyDist(e.pts.map { it.x }, e.pts.map { it.y }, 0, e.pts.size - 1, x, y)

    private fun runLen(run: List<SPt>): Double {
        var l = 0.0
        for (i in 1 until run.size) l += hypot(run[i].x - run[i - 1].x, run[i].y - run[i - 1].y)
        return l
    }

    /** Turns a stretch off the network into an edge between where it left ([sm]) and rejoined ([em]). */
    private fun commitRun(run: List<SPt>, sm: Match?, em: Match?, h: NetHike): Edge? {
        if (run.isEmpty()) return null
        var len = runLen(run)
        if (sm != null) len += hypot(run[0].x - sm.x, run[0].y - sm.y)
        if (em != null) len += hypot(run.last().x - em.x, run.last().y - em.y)
        if (len < (if (sm != null && em != null) 40.0 else 30.0)) return null
        // A wobble beside one edge that rejoins it is GPS drift, not a new trail.
        if (sm != null && em != null && sm.e === em.e && run.maxOf { polyDistEdge(sm.e, it.x, it.y) } < 30) return null
        val a = attach(sm, run[0].x, run[0].y)
        val b = attach(em, run.last().x, run.last().y)
        if (a === b && len < 80) return null
        val pts = mutableListOf(NetPt(a.x, a.y, run[0].e, 1))
        run.mapTo(pts) { NetPt(it.x, it.y, it.e, 1) }
        pts.add(NetPt(b.x, b.y, run.last().e, 1))
        val e = newEdge(a, b, pts, listOf(h.id), h.date)
        splitCrossings(e)
        return e
    }

    private class Crossing(val i: Int, val t: Double, val o: Edge, val oi: Int, val ou: Double)

    private fun segX(a: NetPt, b: NetPt, c: NetPt, d: NetPt): Pair<Double, Double>? {
        val r1 = b.x - a.x; val r2 = b.y - a.y; val s1 = d.x - c.x; val s2 = d.y - c.y
        val den = r1 * s2 - r2 * s1
        if (abs(den) < 1e-9) return null
        val t = ((c.x - a.x) * s2 - (c.y - a.y) * s1) / den
        val u = ((c.x - a.x) * r2 - (c.y - a.y) * r1) / den
        return if (t > 0 && t < 1 && u > 0 && u < 1) t to u else null
    }

    private fun findCrossing(e: Edge): Crossing? {
        for (i in 1 until e.pts.size) {
            if (e.cum[i] < SNAP || e.cum[i - 1] > e.len - SNAP) continue
            var hit: Crossing? = null
            segCells(e.pts[i - 1].x, e.pts[i - 1].y, e.pts[i].x, e.pts[i].y) { k ->
                if (hit != null) return@segCells
                val c = index[k] ?: return@segCells
                for (r in c) {
                    if (r.e === e) continue
                    val q = segX(e.pts[i - 1], e.pts[i], r.e.pts[r.i - 1], r.e.pts[r.i])
                    if (q != null) { hit = Crossing(i, q.first, r.e, r.i, q.second); return@segCells }
                }
            }
            if (hit != null) return hit
        }
        return null
    }

    /** Where a new edge crosses existing ones, both get a shared junction. */
    private fun splitCrossings(e0: Edge) {
        val q = ArrayDeque(listOf(e0))
        var guard = 0
        while (q.isNotEmpty() && guard++ < 40) {
            val e = q.removeLast()
            if (e !in edges) continue
            val h = findCrossing(e) ?: continue
            val n = splitEdge(h.o, h.oi, h.ou)
            if (n === e.a || n === e.b) continue
            val before = edges.toHashSet()
            splitEdge(e, h.i, h.t, n)
            q.addAll(edges.filter { it !in before })
        }
    }

    private fun commitLoop(j: Node, pts: List<SPt>, h: NetHike) {
        if (runLen(pts) < 80) return
        val list = mutableListOf(NetPt(j.x, j.y, pts[0].e, 1))
        pts.mapTo(list) { NetPt(it.x, it.y, it.e, 1) }
        list.add(NetPt(j.x, j.y, pts.last().e, 1))
        newEdge(j, j, list, listOf(h.id), h.date)
    }

    /** Walking known trail: record the hike on it and fold this pass's elevation into its average. */
    private fun touch(m: Match, s: SPt, h: NetHike, hasE: Boolean) {
        m.e.walked.add(h.id)
        val se = s.e
        if (hasE && se != null) {
            val v = m.e.pts[if (m.t < .5) m.i - 1 else m.i]
            val ve = v.e
            v.e = if (ve == null) se else (ve * v.n + se) / (v.n + 1)
            v.n++
        }
    }

    private fun resample(pts: List<TrackPoint>, step: Double, hasE: Boolean): MutableList<SPt> {
        fun el(p: TrackPoint): Double? = if (hasE) p.e else null
        val out = mutableListOf(SPt(pts[0].x, pts[0].y, el(pts[0])))
        var acc = 0.0
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            val seg = hypot(b.x - a.x, b.y - a.y)
            if (seg == 0.0) continue
            var t0 = 0.0
            while (acc + seg * (1 - t0) >= step) {
                val t = t0 + (step - acc) / seg
                out.add(SPt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, lerpE(el(a), el(b), t)))
                t0 = t
                acc = 0.0
            }
            acc += seg * (1 - t0)
        }
        return out
    }

    private fun smoothXY(s: List<SPt>): MutableList<SPt> = s.mapIndexed { i, p ->
        if (i < 2 || i > s.size - 3) SPt(p.x, p.y, p.e)
        else {
            var x = 0.0; var y = 0.0
            for (k in i - 2..i + 2) { x += s[k].x; y += s[k].y }
            SPt(x / 5, y / 5, p.e)
        }
    }.toMutableList()

    private fun smoothE(s: List<SPt>, hasE: Boolean) {
        if (!hasE) { s.forEach { it.e = null }; return }
        val v = s.map { it.e }
        for (i in s.indices) {
            var a = 0.0; var n = 0
            for (k in i - 2..i + 2) { val e = v.getOrNull(k); if (e != null) { a += e; n++ } }
            s[i].e = if (n > 0) a / n else null
        }
    }

    private fun unit(dx: Double, dy: Double): XY {
        val l = hypot(dx, dy).let { if (it == 0.0) 1.0 else it }
        return XY(dx / l, dy / l)
    }

    /** Replays one hike onto the network (`addHike`). */
    private fun addHike(h: NetHike) {
        val pts = h.pts
        val hasE = h.hasAlt
        if (pts.size < 2) return
        // Only moving points: standing still smears GPS noise into fake side trails.
        val mv = pts.filterIndexed { i, _ -> i == 0 || i == pts.size - 1 || Track.speedOver(pts, i, 10.0) > Track.MOVING_MS }
        // Split into trail and bushwhack pieces; each new piece starts at the previous piece's last point.
        val pieces = mutableListOf<Pair<List<TrackPoint>, Boolean>>()
        var pc = mutableListOf<TrackPoint>()
        var pb: Boolean? = null
        for (p in mv) {
            if (pb != null && p.bw != pb) {
                if (pc.size > 1) pieces.add(pc to pb)
                pc = mutableListOf(pc.last())
            }
            pc.add(p)
            pb = p.bw
        }
        if (pc.size > 1 && pb != null) pieces.add(pc to pb)

        for ((piece, bw) in pieces) {
            curKind = if (bw) EdgeKind.Bushwhack else EdgeKind.Trail
            val s = smoothXY(resample(piece, 5.0, hasE))
            smoothE(s, hasE)
            var run = mutableListOf<SPt>()
            var sm: Match? = null
            var pendTurn = -1
            var pendC = 0
            for (k in s.indices) {
                val p = s[k]
                val pv = s[max(0, k - 3)]
                val dir = if (k > 0) unit(p.x - pv.x, p.y - pv.y) else null
                val m = nearestOnNet(p.x, p.y, MATCH, dir)
                if (m != null) {
                    if (run.isNotEmpty()) { commitRun(run, sm, m, h); run = mutableListOf(); pendTurn = -1 }
                    val mm = nearestOnNet(p.x, p.y, MATCH, dir) ?: nearestOnNet(p.x, p.y, MATCH)
                    if (mm != null) { touch(mm, p, h, hasE); sm = mm }
                    continue
                }
                run.add(p)
                val l = run.size
                if (pendTurn >= 0) {
                    // After a hairpin, coming back along our own new track means out-and-back: keep one copy.
                    if (polyDistRun(run, 0, pendTurn, p.x, p.y) < MATCH) {
                        if (++pendC >= 3) {
                            val e = commitRun(run.subList(0, pendTurn + 1).toList(), sm, null, h)
                            pendTurn = -1
                            if (e != null) {
                                run = mutableListOf()
                                sm = nearestOnNet(p.x, p.y, MATCH)
                                sm?.let { touch(it, p, h, hasE) }
                            }
                            continue
                        }
                    } else if (l - pendTurn > 8) {
                        pendTurn = -1
                    }
                } else if (l >= 7 && abs(Angles.diff(
                        brg(run[l - 7].x, run[l - 7].y, run[l - 4].x, run[l - 4].y),
                        brg(run[l - 4].x, run[l - 4].y, run[l - 1].x, run[l - 1].y),
                    )) > 135
                ) {
                    pendTurn = l - 4
                    pendC = 0
                }
                // Crossing our own new track closes a loop.
                if (pendTurn < 0 && l > 14) {
                    for (j in 0 until l - 10) {
                        if (hypot(run[j].x - p.x, run[j].y - p.y) < MATCH) {
                            commitRun(run.subList(0, j + 1).toList(), sm, null, h)
                            // Deliberate fix over the prototype: it needed an existing node here, so a loop walked
                            // where nothing was mapped yet (or with a short lead-in) was dropped entirely.
                            val loopNode = nodeNear(run[j].x, run[j].y, SNAP)
                                ?: if (sm != null) attach(sm, run[0].x, run[0].y) else newNode(run[j].x, run[j].y)
                            commitLoop(loopNode, run.subList(j, run.size).toList(), h)
                            run = mutableListOf()
                            sm = nearestOnNet(p.x, p.y, MATCH)
                            pendTurn = -1
                            break
                        }
                    }
                }
            }
            if (run.isNotEmpty()) commitRun(run, sm, null, h)
        }
        curKind = EdgeKind.Trail
    }

    private fun moveNode(n: Node, x: Double, y: Double) {
        n.x = x
        n.y = y
        for (e in edges) {
            if (e.a !== n && e.b !== n) continue
            unindexEdge(e)
            if (e.a === n) e.pts[0] = e.pts[0].moved(x, y)
            if (e.b === n) e.pts[e.pts.size - 1] = e.pts[e.pts.size - 1].moved(x, y)
            e.finalizeLength()
            indexEdge(e)
        }
    }

    /** An intersection marked on the trail pins a junction to its averaged position. */
    private fun addMark(x: Double, y: Double) {
        val n = nodeNear(x, y, SNAP)
        if (n != null) {
            if (!n.marked) { moveNode(n, x, y); n.marked = true }
            return
        }
        val nn = splitAt(x, y, SNAP)
        if (nn != null) { moveNode(nn, x, y); nn.marked = true } else newNode(x, y, true)
    }

    /** Joins edges through unmarked nodes with only two ways, so trails aren't chopped up needlessly. */
    private fun mergeDeg2(keep: Set<Node>) {
        var changed = true
        var g = 0
        while (changed && g++ < 500) {
            changed = false
            for (n in nodes) {
                if (n.marked || n in keep || degree(n) != 2) continue
                val es = edges.filter { it.a === n || it.b === n }
                if (es.size != 2 || es[0].kind != es[1].kind) continue
                val (e1, e2) = es
                val p1 = if (e1.b === n) e1.pts else e1.pts.asReversed()
                val a1 = if (e1.b === n) e1.a else e1.b
                val p2 = if (e2.a === n) e2.pts else e2.pts.asReversed()
                val b2 = if (e2.a === n) e2.b else e2.a
                val merged = (p1 + p2.drop(1)).toMutableList()
                removeEdge(e1)
                removeEdge(e2)
                val ne = newEdge(a1, b2, merged, e1.walked + e2.walked, min(e1.first, e2.first), e1.kind)
                ne.name = e1.name.ifEmpty { e2.name }
                nodes.remove(n)
                changed = true
                break
            }
        }
    }

    /** A stubbed side trail, unless it points down a trail already mapped from that node. */
    private fun addStub(n: Node, sb: Double) {
        val mapped = edges.any {
            (it.a === n && abs(Angles.diff(branchBearing(it, n, false), sb)) < 35) ||
                (it.b === n && abs(Angles.diff(branchBearing(it, n, true), sb)) < 35)
        }
        if (mapped) { explored++; return }
        if (stubs.none { it.node === n && abs(Angles.diff(it.bearing, sb)) < 25 }) stubs.add(Stub(n, sb))
    }

    /** Climb each way along an edge from lightly smoothed elevation (`edgeStats`). */
    private fun edgeStats(e: Edge) {
        e.hasElev = e.pts.all { it.e != null }
        e.upAB = 0.0
        e.upBA = 0.0
        if (!e.hasElev) return
        val v = e.pts.indices.map { i ->
            var a = 0.0; var n = 0
            for (k in i - 3..i + 3) { val p = e.pts.getOrNull(k) ?: continue; a += p.e!!; n++ }
            a / n
        }
        var ref = v[0]
        for (x in v) {
            val d = x - ref
            if (d > 2) { e.upAB += d; ref = x } else if (d < -2) { e.upBA -= d; ref = x }
        }
    }
}

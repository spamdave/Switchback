package app.switchback.engine.trailnet

import app.switchback.engine.track.TrackPoint
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The port must build the same network as the prototype. Fixtures come from running
 * tools/gen_parity_scenarios.py through the real prototype with tools/proto_net.js.
 */
class PrototypeParityTest {
    private fun res(name: String) = JSONObject(javaClass.getResource("/parity/$name")!!.readText())

    // The prototype stores hikes as lat/lon and projects them back, as the app does; do the same round trip.
    private val proj = LocalProjection(LatLon(45.0, -122.0))
    private val toLL = { x: Double, y: Double -> LatLon(proj.origin.lat - y / LocalProjection.M_PER_DEG_LAT, proj.origin.lon + x / (Math.cos(proj.origin.lat / app.switchback.engine.Angles.R2D) * LocalProjection.M_PER_DEG_LON_EQUATOR)) }
    private fun rt(x: Double, y: Double): XY = toLL(x, y).let { proj.toXY(it.lat, it.lon) }

    private fun hikes(s: JSONObject): List<NetHike> {
        val arr = s.getJSONArray("hikes")
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map { h ->
            val pts = h.getJSONArray("pts").let { a ->
                (0 until a.length()).map { a.getJSONArray(it) }.map {
                    val p = rt(it.getDouble(0), it.getDouble(1))
                    TrackPoint(p.x, p.y, it.getDouble(2), it.getDouble(3), it.getBoolean(4))
                }
            }
            NetHike(
                h.getString("id"), h.getLong("date"), h.getBoolean("hasAlt"), pts,
                h.getJSONArray("marks").rows().map { rt(it.getDouble(0), it.getDouble(1)) },
                h.getJSONArray("stubs").rows().map { rt(it.getDouble(0), it.getDouble(1)) to it.getDouble(2) },
            )
        }
    }

    private fun JSONArray.rows() = (0 until length()).map { getJSONArray(it) }
    private fun JSONArray.objs() = (0 until length()).map { getJSONObject(it) }
    private fun r(v: Double) = Math.round(v * 10) / 10.0

    private fun describe(net: TrailNetwork): Map<String, Any> = mapOf(
        "nodes" to net.nodes.map { "${r(it.x)},${r(it.y)} marked=${it.marked} deg=${net.degree(it)}" },
        "edges" to net.edges.map { "${it.a.label}-${it.b.label} ${r(it.len)} ${if (it.kind == EdgeKind.Bushwhack) "bw" else "trail"} walked=${it.walked.size} up=${r(it.upAB)}/${r(it.upBA)}" },
        "stubs" to net.stubs.map { "${it.node.label}@${r(it.bearing)}" },
        "explored" to net.explored,
    )

    private fun describe(p: JSONObject): Map<String, Any> = mapOf(
        "nodes" to p.getJSONArray("nodes").objs().map { "${it.getDouble("x")},${it.getDouble("y")} marked=${it.getBoolean("marked")} deg=${it.getInt("deg")}" },
        "edges" to p.getJSONArray("edges").objs().map { "${it.getInt("a")}-${it.getInt("b")} ${it.getDouble("len")} ${it.getString("kind")} walked=${it.getInt("walked")} up=${it.getDouble("upAB")}/${it.getDouble("upBA")}" },
        "stubs" to p.getJSONArray("stubs").objs().map { "${it.getInt("node")}@${it.getDouble("bearing")}" },
        "explored" to p.getInt("explored"),
    )

    /**
     * Scenarios where the port deliberately differs: the prototype drops a loop walked where nothing is
     * mapped yet (see addHike). TrailNetworkTest.walkingALoopClosesIt covers the fixed behaviour.
     */
    private val knownDifferences = setOf("loop", "area")

    @Test fun matchesThePrototype() {
        val scenarios = res("scenarios.json")
        val expected = res("expected.json")
        val failures = mutableListOf<String>()
        for (name in scenarios.keys()) {
            if (name in knownDifferences) continue
            val got = describe(TrailNetwork.build(hikes(scenarios.getJSONObject(name))))
            val want = describe(expected.getJSONObject(name))
            for (k in want.keys) if (got[k] != want[k]) failures += "$name.$k\n  prototype: ${want[k]}\n  port:      ${got[k]}"
        }
        assertEquals("Differences from the prototype:\n" + failures.joinToString("\n"), 0, failures.size)
    }
}

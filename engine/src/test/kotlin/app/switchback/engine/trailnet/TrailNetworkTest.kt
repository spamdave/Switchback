package app.switchback.engine.trailnet

import app.switchback.engine.track.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class TrailNetworkTest {
    private var day = 0L

    /** Walks through [waypoints] at 1.2 m/s with one fix a second. [elev] gives elevation by distance walked. */
    private fun hike(
        vararg waypoints: Pair<Double, Double>,
        bw: (Double) -> Boolean = { false },
        elev: (Double) -> Double = { 100.0 },
        hasAlt: Boolean = true,
        marks: List<XY> = emptyList(),
        stubs: List<Pair<XY, Double>> = emptyList(),
    ): NetHike {
        val pts = mutableListOf<TrackPoint>()
        var t = 0.0
        var walked = 0.0
        for (k in 1 until waypoints.size) {
            val (ax, ay) = waypoints[k - 1]
            val (bx, by) = waypoints[k]
            val len = hypot(bx - ax, by - ay)
            val steps = (len / 1.2).toInt()
            for (s in 0 until steps) {
                val f = s / steps.toDouble()
                val d = walked + f * len
                pts.add(TrackPoint(ax + (bx - ax) * f, ay + (by - ay) * f, t, elev(d), bw(d)))
                t += 1
            }
            walked += len
        }
        val (lx, ly) = waypoints.last()
        pts.add(TrackPoint(lx, ly, t, elev(walked), bw(walked)))
        day += 86_400_000L
        return NetHike("h$day", day, hasAlt, pts, marks, stubs)
    }

    private fun TrailNetwork.nodeAt(x: Double, y: Double, r: Double = 25.0) = nodes.firstOrNull { hypot(it.x - x, it.y - y) < r }

    @Test fun oneHikeMakesOneTrail() {
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 500.0 to 0.0)))
        assertEquals(1, net.edges.size)
        assertEquals(2, net.nodes.size)
        assertEquals(500.0, net.totalLength, 15.0)
        assertTrue(net.nodes.all { net.nodeName(it).startsWith("Trail end") })
    }

    @Test fun repeatingAHikeStrengthensTheSameTrail() {
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 500.0 to 0.0), hike(0.0 to 3.0, 500.0 to 3.0)))
        assertEquals(1, net.edges.size)
        assertEquals(2, net.edges[0].walked.size)
    }

    @Test fun branchingOffMakesAJunction() {
        val net = TrailNetwork.build(
            listOf(
                hike(0.0 to 0.0, 600.0 to 0.0),
                hike(0.0 to 0.0, 300.0 to 0.0, 300.0 to -400.0),
            ),
        )
        assertEquals(3, net.edges.size)
        val j = net.nodeAt(300.0, 0.0)
        assertNotNull("junction at the fork", j)
        assertEquals(3, net.degree(j!!))
        assertEquals("Junction ${j.label}", net.nodeName(j))
        assertEquals(3, net.branches(j).size)
    }

    @Test fun crossingTrailsShareAJunction() {
        val net = TrailNetwork.build(
            listOf(
                hike(0.0 to 0.0, 600.0 to 0.0),
                hike(302.5 to 302.5, 302.5 to -297.5),
            ),
        )
        val j = net.nodeAt(300.0, 0.0)
        assertNotNull("junction at the crossing", j)
        assertEquals(4, net.degree(j!!))
        assertEquals(4, net.edges.size)
    }

    @Test fun outAndBackIsOneTrail() {
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 400.0 to 0.0, 400.0 to 2.0, 0.0 to 2.0)))
        assertEquals(1, net.edges.size)
        assertEquals(400.0, net.totalLength, 20.0)
    }

    @Test fun walkingALoopClosesIt() {
        // An 800 m square walked as a first hike. The prototype lost all but a 53 m stub of this.
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 200.0 to 0.0, 200.0 to 200.0, 0.0 to 200.0, 0.0 to 5.0, 60.0 to 5.0)))
        val loop = net.edges.singleOrNull { it.a === it.b }
        assertNotNull("the loop is kept as an edge", loop)
        assertEquals(780.0, loop!!.len, 40.0)
        assertEquals(2, net.branches(loop.a).count { it.e === loop })
    }

    @Test fun loopOffAMappedTrailHangsOffAJunction() {
        val net = TrailNetwork.build(
            listOf(
                hike(0.0 to 0.0, 400.0 to 0.0),
                hike(0.0 to 0.0, 200.0 to 0.0, 200.0 to -200.0, 400.0 to -200.0, 400.0 to -400.0, 200.0 to -400.0, 200.0 to -205.0, 260.0 to -205.0),
            ),
        )
        assertNotNull(net.edges.singleOrNull { it.a === it.b })
        assertTrue(net.nodes.any { net.degree(it) >= 3 })
    }

    @Test fun bushwhackStretchesAreTheirOwnKind() {
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 600.0 to 0.0, bw = { it > 300 })))
        assertEquals(1, net.edges.count { it.kind == EdgeKind.Bushwhack })
        assertEquals(1, net.edges.count { it.kind == EdgeKind.Trail })
        assertEquals(300.0, net.bushwhackLength, 20.0)
        assertEquals("bushwhack path", net.edgeName(net.edges.first { it.kind == EdgeKind.Bushwhack }))
    }

    @Test fun markedIntersectionIsPinnedAndKept() {
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 600.0 to 0.0, marks = listOf(XY(250.0, 1.0)))))
        val n = net.nodes.single { it.marked }
        assertEquals(250.0, n.x, 1e-9)
        assertEquals(1.0, n.y, 1e-9)
        assertEquals("Intersection ${n.label}", net.nodeName(n))
        assertEquals(2, net.edges.size) // not merged back together
    }

    @Test fun stubsRecordUnexploredSideTrailsOnly() {
        val stubs = listOf(XY(300.0, 0.0) to 0.0, XY(300.0, 0.0) to 90.0) // north is unmapped, east is the trail
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 600.0 to 0.0, stubs = stubs)))
        assertEquals(1, net.stubs.size)
        assertEquals(0.0, net.stubs[0].bearing, 1e-9)
        assertEquals(1, net.explored)
        val n = net.stubs[0].node
        assertEquals(1, net.stubsAt(n).size)
    }

    @Test fun difficultyDependsOnDirection() {
        // 100 m of climb over 400 m is about 1,300 ft per mile: very hard uphill, easy down.
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 400.0 to 0.0, elev = { 100.0 + it / 4 })))
        val e = net.edges.single()
        assertTrue(e.hasElev)
        val low = if (e.a.x < e.b.x) e.a else e.b
        val high = if (low === e.a) e.b else e.a
        assertEquals(4, net.difficulty(e, low))
        assertEquals(1, net.difficulty(e, high))
        assertEquals(100.0, if (low === e.a) e.upAB else e.upBA, 10.0)
    }

    @Test fun noAltitudeMeansNoDifficulty() {
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 400.0 to 0.0, elev = { it }, hasAlt = false)))
        val e = net.edges.single()
        assertEquals(false, e.hasElev)
        assertEquals(0, net.difficulty(e, e.a))
    }

    @Test fun shortestPathAcrossTheNetwork() {
        val net = TrailNetwork.build(
            listOf(
                hike(0.0 to 0.0, 600.0 to 0.0),
                hike(0.0 to 0.0, 300.0 to 0.0, 300.0 to -400.0),
            ),
        )
        val west = net.nodeAt(0.0, 0.0)!!
        val north = net.nodeAt(300.0, -400.0)!!
        val legs = net.shortestPath(north, west)
        assertNotNull(legs)
        assertEquals(2, legs!!.size)
        assertEquals(700.0, legs.sumOf { it.e.len }, 30.0)
        val east = net.nodeAt(600.0, 0.0)!!
        assertEquals(east, net.shortestPath(west, east)!!.last().to)
    }

    @Test fun disconnectedTrailsHaveNoPath() {
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 300.0 to 0.0), hike(0.0 to 500.0, 300.0 to 500.0)))
        assertNull(net.shortestPath(net.nodeAt(0.0, 0.0)!!, net.nodeAt(0.0, 500.0)!!))
    }

    @Test fun namesStickToTheNearestTrail() {
        val net = TrailNetwork.build(listOf(hike(0.0 to 0.0, 500.0 to 0.0)), listOf(NamedPoint(250.0, 5.0, "Ridge Trail")))
        assertEquals("Ridge Trail", net.edges.single().name)
    }

    @Test fun nearNodeNeedsAChoice() {
        val net = TrailNetwork.build(
            listOf(hike(0.0 to 0.0, 600.0 to 0.0), hike(0.0 to 0.0, 300.0 to 0.0, 300.0 to -400.0)),
        )
        assertNotNull(net.nearNode(XY(305.0, 5.0)))
        assertNull(net.nearNode(XY(450.0, 0.0)))
    }

    @Test fun emptyHistoryIsAnEmptyNetwork() {
        val net = TrailNetwork.build(emptyList())
        assertTrue(net.edges.isEmpty() && net.nodes.isEmpty())
    }
}

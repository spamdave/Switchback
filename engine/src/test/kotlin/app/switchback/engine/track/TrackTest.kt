package app.switchback.engine.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackTest {
    /** Walk east at [speed] m/s, one point per second, with elevation from [elev]. */
    private fun walk(seconds: Int, speed: Double = 1.2, elev: (Int) -> Double = { 100.0 }, from: Double = 0.0, t0: Double = 0.0) =
        (0..seconds).map { TrackPoint(from + it * speed, 0.0, t0 + it.toDouble(), elev(it)) }

    @Test fun steadyWalk() {
        val s = Track.stats(walk(600))
        assertEquals(600.0, s.total, 1e-9)
        assertEquals(600.0, s.moving, 1e-9)
        assertEquals(0.0, s.breaks, 1e-9)
        assertEquals(720.0, s.dist, 6.0) // 5 m steps lose at most one step
        assertEquals(1.2, s.top, 1e-9)
    }

    @Test fun standingStillIsABreakAndAddsNoDistance() {
        val walk1 = walk(100)
        val last = walk1.last()
        val still = (1..120).map { TrackPoint(last.x + (it % 2) * 1.5, 0.0, last.t + it, 100.0) } // GPS jitter
        val s = Track.stats(walk1 + still)
        assertTrue(s.breaks > 100)
        assertEquals(120.0, s.dist, 6.0)
    }

    @Test fun elevationIgnoresSmallNoise() {
        val s = Track.stats(walk(100, elev = { 100.0 + if (it % 2 == 0) 3.0 else 0.0 }))
        assertEquals(0.0, s.gain, 1e-9)
        val climb = Track.stats(walk(100, elev = { 100.0 + it * 0.5 }))
        assertEquals(50.0, climb.gain, 5.0)
        assertEquals(150.0, climb.high, 1e-9)
    }

    @Test fun bushwhackDistanceIsCounted() {
        val pts = walk(100).map { it.copy(bw = it.t >= 50) }
        val s = Track.stats(pts)
        assertEquals(60.0, s.bw, 6.0)
    }

    @Test fun detectsADriveAtTheEnd() {
        val hike = walk(600)
        val drive = (1..120).map { TrackPoint(hike.last().x + it * 20.0, 0.0, hike.last().t + it, 100.0) }
        val d = Track.detectDrive(hike + drive)
        assertNotNull(d)
        assertTrue("trim point ${d!!.at} should be near the end of the walk", d.at in 590..612)
        assertEquals(20.0, d.top, 0.5)
        assertNull(Track.detectDrive(hike))
    }

    @Test fun simplifyKeepsEndsAndBushwhackChanges() {
        val pts = (0..100).map { TrackPoint(it * 1.0, 0.0, it.toDouble(), 0.0, bw = it == 50) }
        val s = Track.simplify(pts)
        assertEquals(pts.first(), s.first())
        assertEquals(pts.last(), s.last())
        assertTrue(s.any { it.bw })
        assertTrue(s.size < 40)
    }

    @Test fun averagingImprovesAccuracy() {
        val fixes = (0 until 16).map { Track.Fix(it % 2 * 2.0, 0.0, 8.0) }
        val a = Track.averageFixes(fixes, Track.Fix(0.0, 0.0, 10.0))
        assertEquals(1.0, a.x, 1e-9)
        assertEquals(2.0, a.acc, 1e-9)
        assertEquals(16, a.n)
        assertEquals(1, Track.averageFixes(emptyList(), Track.Fix(5.0, 5.0, 10.0)).n)
    }
}

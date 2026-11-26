package app.switchback.engine.trailnet

import org.junit.Assert.assertEquals
import org.junit.Test

class GeometryTest {
    @Test fun projectionRoundTrips() {
        val p = LocalProjection(LatLon(45.0, -122.0))
        val xy = p.toXY(45.001, -121.999)
        assertEquals(110.54, -xy.y, 1e-6) // north is negative y
        assertEquals(111320.0 * Math.cos(Math.toRadians(45.0)) * 0.001, xy.x, 1e-6)
        val back = p.toLatLon(xy.x, xy.y)
        assertEquals(45.001, back.lat, 1e-12)
        assertEquals(-121.999, back.lon, 1e-12)
    }

    @Test fun distanceToSegmentClampsToEnds() {
        assertEquals(5.0, Geometry.distToSegment(5.0, 5.0, 0.0, 0.0, 10.0, 0.0), 1e-9)
        assertEquals(5.0, Geometry.distToSegment(-3.0, 4.0, 0.0, 0.0, 10.0, 0.0), 1e-9)
        assertEquals(5.0, Geometry.distToSegment(3.0, 4.0, 0.0, 0.0, 0.0, 0.0), 1e-9) // degenerate segment
    }
}

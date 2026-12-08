package app.switchback.terrain

import androidx.room.withTransaction
import app.switchback.data.SwitchbackDatabase
import app.switchback.engine.track.Terrain
import app.switchback.engine.track.Track
import app.switchback.engine.track.TrackPoint
import kotlin.math.roundToInt

/**
 * Moves saved hikes onto terrain-model elevation: every hike not yet on it, the first time the phone is
 * online. Hikes recorded with a barometer keep its shape, levelled to the terrain. Climb, descent and high
 * point are recomputed; shared and research copies are re-sent with the new numbers.
 */
class TerrainElevation(private val db: SwitchbackDatabase, private val tiles: TerrainTiles) {
    private val dao = db.hikeDao()

    /** Returns how many hikes were updated. Throws IOException if offline; the rest wait for next time. */
    suspend fun fixHikes(): Int {
        var n = 0
        for (h in dao.hikesWithoutTerrain()) {
            val pts = dao.points(h.id)
            if (pts.size < 2) continue
            val terrain = tiles.heights(pts.map { it.lat to it.lon })
            val paddle = h.activity == "paddle"
            // Paddles sit flat on the water. Stored barometric elevations keep their shape, levelled to the
            // terrain; everything else takes the terrain heights.
            val baro = if (!paddle && h.elevationSource == "baro") pts.map { it.elevationM } else null
            val e = if (paddle) List(pts.size) { Terrain.waterLevel(terrain) } else Terrain.profile(terrain, baro, pts.map { it.tSeconds })
            val updated = pts.mapIndexed { i, p -> p.copy(elevationM = (e[i] * 10).roundToInt() / 10.0) }
            val st = Track.stats(updated.map { TrackPoint(0.0, 0.0, it.tSeconds, it.elevationM ?: 0.0) }, elevStep = Terrain.STEP_M)
            db.withTransaction {
                dao.updatePoints(updated)
                dao.updateHike(
                    h.copy(
                        hasAltitude = true, gainM = st.gain, lossM = st.loss, highM = st.high,
                        elevationSource = when {
                            paddle -> "terrain-water"
                            baro != null -> "terrain+baro"
                            else -> "terrain"
                        },
                        shareSynced = false, researchSynced = false,
                    ),
                )
            }
            n++
        }
        return n
    }
}

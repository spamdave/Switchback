package app.switchback.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.switchback.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.sin

/** The one-time clean-up of hikes saved with raw GPS heights, like the bay paddle that read -78 ft and 1,700 ft of climb. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ElevationCleanupTest {
    private lateinit var db: SwitchbackDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var repo: TrailRepository

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("switchback", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(ctx, SwitchbackDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        repo = TrailRepository(db, Prefs(ctx), scope)
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
    }

    @Test fun noisyPaddleIsCleanedUpAndNothingElseChanges() = runBlocking {
        val dao = db.hikeDao()
        // Stored the old way: every 30 s for 3.5 h, ellipsoid heights ~24 m below sea level plus GPS wander.
        var seed = 7L
        fun noise(): Double { seed = (seed * 1103515245 + 12345) % 2147483648L; return seed / 2147483648.0 * 2 - 1 }
        val points = (0 until 420).map { i ->
            val t = i * 30.0
            TrackPointEntity(0, i, 27.0 + i * 1e-4, -82.5, t, -24.0 + 12 * sin(t / 900) + 8 * noise(), false)
        }
        val id = dao.saveHike(
            HikeEntity(name = "paddle with martin", note = "calm", startedAt = 1L, hasAltitude = true, distanceM = 5986.0, totalS = 12660.0, gainM = 518.0, lossM = 518.0, highM = -23.8),
            points, emptyList(), emptyList(),
        )
        val dry = dao.saveHike(HikeEntity(name = "no altitude", note = "", startedAt = 2L, hasAltitude = false), points.take(3), emptyList(), emptyList())

        // The phone's geoid model puts sea level 24 m above the ellipsoid here.
        repo.refilterElevation { _, _, e -> e + 24.0 }

        val h = dao.hikes().first { it.id == id }
        assertEquals("paddle with martin", h.name)
        assertEquals("calm", h.note)
        assertEquals(5986.0, h.distanceM, 0.0) // distance and times untouched
        assertEquals(12660.0, h.totalS, 0.0)
        assertTrue("gain was 518 m, now ${h.gainM} m", h.gainM < 518.0 / 4)
        assertTrue("high point ${h.highM} m should be near sea level", h.highM in -5.0..20.0)
        assertEquals(420, dao.points(id).size)
        assertEquals(3, dao.points(dry).size)
        assertEquals(0.0, dao.hikes().first { it.id == dry }.gainM, 0.0)
    }
}

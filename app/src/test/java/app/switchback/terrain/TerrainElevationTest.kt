package app.switchback.terrain

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.switchback.data.HikeEntity
import app.switchback.data.SwitchbackDatabase
import app.switchback.data.TrackPointEntity
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import kotlin.math.sin

/** Saved hikes moved onto terrain elevation, served from a real Key Largo tile. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TerrainElevationTest {
    private lateinit var server: MockWebServer
    private lateinit var db: SwitchbackDatabase
    private var online = true
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() {
        File(ctx.cacheDir, "terrain").deleteRecursively()
        val tile = javaClass.getResource("/terrain/13_2265_3505.png")!!.readBytes()
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = when {
                    !online -> MockResponse().setResponseCode(503)
                    request.path == "/13/2265/3505.png" -> MockResponse().setBody(Buffer().write(tile))
                    else -> MockResponse().setResponseCode(404)
                }
            }
            start()
        }
        db = Room.inMemoryDatabaseBuilder(ctx, SwitchbackDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        server.shutdown()
        db.close()
    }

    private fun fixer() = TerrainElevation(db, TerrainTiles(ctx, server.url("/").toString().trimEnd('/')))

    /** A Blackwater Sound paddle saved the old way: GPS heights ~24 m below sea level, wandering ±15 m. */
    private suspend fun savePaddle(source: String?, elev: (Int) -> Double): Long = db.hikeDao().saveHike(
        HikeEntity(name = "paddle with martin", note = "", startedAt = 1L, hasAltitude = true, gainM = 139.0, highM = -24.7, shared = true, shareSynced = true, elevationSource = source),
        (0 until 300).map { i -> TrackPointEntity(0, i, 25.12, -80.445 - i * 0.00002, i * 30.0, elev(i), false) },
        emptyList(), emptyList(),
    )

    @Test fun paddleBecomesFlatAtSeaLevel() = runBlocking {
        val id = savePaddle(null) { i -> -24.0 + 15 * sin(i / 20.0) }
        assertEquals(1, fixer().fixHikes())
        val h = db.hikeDao().hike(id)!!
        assertEquals(0.0, h.gainM, 0.0)
        assertEquals(0.0, h.lossM, 0.0)
        assertEquals(0.0, h.highM, 0.5)
        assertEquals("terrain", h.elevationSource)
        assertFalse("shared copy is re-sent with the new numbers", h.shareSynced)
        assertTrue(db.hikeDao().points(id).all { (it.elevationM ?: 99.0) < 1.0 })
        assertEquals("done once", 0, fixer().fixHikes())
    }

    @Test fun barometerShapeIsKeptAndLevelled() = runBlocking {
        // A barometric profile reading 30 m high (weather) with a one-minute, 6 m bridge the terrain model misses.
        // (Longer rises are in the terrain model itself; the barometer is levelled to it over ±10 minutes.)
        val id = savePaddle("baro") { i -> 30.0 + if (i in 150..151) 6.0 else 0.0 }
        fixer().fixHikes()
        val pts = db.hikeDao().points(id)
        assertEquals(0.0, pts.first().elevationM!!, 0.6)
        assertEquals(6.0, pts[150].elevationM!! - pts.first().elevationM!!, 0.2)
        assertEquals("terrain+baro", db.hikeDao().hike(id)!!.elevationSource)
    }

    @Test fun offlineLeavesHikesForLater() = runBlocking {
        online = false
        val id = savePaddle(null) { -24.0 }
        try {
            fixer().fixHikes()
            error("expected to fail offline")
        } catch (_: IOException) {
        }
        assertEquals(-24.7, db.hikeDao().hike(id)!!.highM, 0.0)
        online = true
        assertEquals(1, fixer().fixHikes())
    }

    @Test fun paddleAlongTheBanksIsFlatAtSeaLevel() = runBlocking {
        // A track hugging Key Largo's shore: terrain cells along it read up to 7 m from the land.
        val id = db.hikeDao().saveHike(
            HikeEntity(name = "paddled mangrove tunnels", note = "", startedAt = 1L, hasAltitude = true, activity = "paddle"),
            (0 until 300).map { i -> TrackPointEntity(0, i, 25.115 + i * 0.00002, -80.432 + i * 0.00002, i * 30.0, -24.0 + i % 7, false) },
            emptyList(), emptyList(),
        )
        fixer().fixHikes()
        val h = db.hikeDao().hike(id)!!
        assertEquals(0.0, h.gainM, 0.0)
        assertEquals(0.0, h.highM, 0.5)
        assertEquals("terrain-water", h.elevationSource)
        assertTrue(db.hikeDao().points(id).all { it.elevationM == db.hikeDao().points(id).first().elevationM })
    }
}

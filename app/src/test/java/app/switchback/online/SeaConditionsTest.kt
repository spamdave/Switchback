package app.switchback.online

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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Tide and waves for the Sugarloaf paddle, from responses NOAA and Open-Meteo actually gave for it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SeaConditionsTest {
    private lateinit var server: MockWebServer
    private lateinit var db: SwitchbackDatabase
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    private val stations = """{"stations":[
        {"id":"8724378","name":"Perky","lat":24.6533,"lng":-81.57},
        {"id":"8723970","name":"Vaca Key, Florida Bay","lat":24.711,"lng":-81.105}]}"""
    private val hilo = """{"predictions":[{"t":"2026-12-08 07:00","v":"0.554","type":"H"},{"t":"2026-12-08 16:38","v":"-0.012","type":"L"},
        {"t":"2026-12-08 20:45","v":"0.315","type":"H"},{"t":"2026-12-09 03:49","v":"0.048","type":"L"}]}"""
    private val marine = """{"hourly":{"time":["2026-12-08T16:00","2026-12-08T17:00","2026-12-08T18:00","2026-12-08T19:00"],"wave_height":[0.34,0.32,0.32,0.32]}}"""

    @Before fun setUp() {
        File(ctx.filesDir, "tide-stations.json").delete()
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl!!.encodedPath
                    return when {
                        path.endsWith("stations.json") -> MockResponse().setBody(stations)
                        path.endsWith("datagetter") && request.requestUrl!!.queryParameter("station") == "8724378" -> MockResponse().setBody(hilo)
                        path.endsWith("marine") -> MockResponse().setBody(marine)
                        else -> MockResponse().setResponseCode(404)
                    }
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

    private fun sea() = SeaConditions(ctx, db, server.url("/").toString().trimEnd('/'), server.url("/").toString().trimEnd('/'))

    private suspend fun paddle(lat: Double, lon: Double, activity: String = "paddle") = db.hikeDao().saveHike(
        // 12:04 PM EST = 17:04 GMT, 87 minutes.
        HikeEntity(name = "paddle behind the sugarloaf lodge", note = "", startedAt = 1_796_749_444_000L, hasAltitude = true, activity = activity),
        (0..87).map { TrackPointEntity(0, it, lat, lon + it * 1e-5, it * 60.0, 0.0, false) },
        emptyList(), emptyList(),
    )

    @Test fun sugarloafPaddleGetsTideAndWaves() = runBlocking {
        val id = paddle(24.648, -81.578)
        assertEquals(1, sea().fill())
        val c = Conditions.fromJson(db.hikeDao().hike(id)!!.conditions)!!
        assertEquals("Perky", c.tideStation)
        assertEquals("Rising 0.1 ft", c.tide!!.describe())
        assertEquals(0.32, c.wavesM!!, 1e-9)
        assertEquals("filled once", 0, sea().fill())
    }

    @Test fun inlandPaddleHasNoTideStation() = runBlocking {
        val id = paddle(33.55, -86.70) // Birmingham
        sea().fill()
        val c = Conditions.fromJson(db.hikeDao().hike(id)!!.conditions)!!
        assertNull(c.tideStation)
        assertNull(c.tide)
    }

    @Test fun hikesAreLeftAlone() = runBlocking {
        val id = paddle(24.648, -81.578, activity = "hike")
        assertEquals(0, sea().fill())
        assertNull(db.hikeDao().hike(id)!!.conditions)
    }
}

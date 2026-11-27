package app.switchback.record

import android.content.Context
import android.location.Location
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.switchback.Prefs
import app.switchback.data.SwitchbackDatabase
import app.switchback.data.TrailRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RecorderTest {
    private lateinit var db: SwitchbackDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var repo: TrailRepository
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() {
        ctx.getSharedPreferences("switchback", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(ctx, SwitchbackDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        repo = TrailRepository(db, Prefs(ctx), scope)
    }

    /** Every recorder a test makes, so teardown can wait for their writes before closing the database. */
    private val recorders = mutableListOf<Recorder>()

    private fun recorder() = Recorder(db.recordingDao(), repo, scope).also { recorders += it }

    @After fun tearDown() {
        runBlocking { recorders.forEach { it.flush() } }
        scope.cancel()
        db.close()
    }

    private fun fix(i: Int, acc: Float = 5f, t0: Long = 1_700_000_000_000L, metresPerFix: Double = 1.2) = Location("gps").apply {
        latitude = 45.0
        longitude = -122.0 + i * metresPerFix / (Math.cos(Math.toRadians(45.0)) * 111320)
        accuracy = acc
        altitude = 300.0 + i * 0.1
        time = t0 + i * 1000L
    }


    @Test fun keepsOnePointASecondAndDropsPoorFixes() = runBlocking {
        val r = recorder()
        r.start()
        for (i in 0 until 10) r.onFix(fix(i))
        r.onFix(fix(10).apply { time -= 500 }) // half a second after the last kept point
        r.onFix(fix(11, acc = 80f)) // worse than ±50 m
        val s = r.state.value
        assertEquals(10, s.points.size)
        assertTrue(s.hasAlt)
        assertEquals(9 * 1.2, s.points.last().x - s.points.first().x, 0.05)
        assertEquals(80.0, s.acc!!, 1e-9) // but the latest accuracy still shows
    }

    @Test fun tooShortToKeep() = runBlocking {
        val r = recorder()
        r.start()
        for (i in 0 until 3) r.onFix(fix(i))
        assertFalse(r.stop())
        r.flush()
        assertNull(db.recordingDao().state())
    }

    @Test fun survivesTheAppBeingKilled() = runBlocking {
        val r = recorder()
        r.start()
        r.setBushwhack(true)
        for (i in 0 until 20) r.onFix(fix(i))
        r.flush()

        val again = recorder() // fresh process
        again.restore()
        val s = again.state.value
        assertTrue(s.active)
        assertTrue(s.bw)
        assertEquals(20, s.points.size)
        assertEquals(r.state.value.points.last().x, s.points.last().x, 1e-6)

        assertTrue(again.stop())
        again.flush()
        val third = recorder()
        third.restore()
        assertTrue("stopped hike comes back in review", third.state.value.reviewing)
    }

    @Test fun marksAverageTheHeldFixes() = runBlocking {
        val r = recorder()
        r.start()
        r.onFix(fix(0))
        r.beginFlow()
        for (i in 1..16) r.onFix(fix(0, acc = 8f).apply { time += i * 1000L })
        val a = r.markIntersection(r.state.value.cur!!)!!
        assertEquals(16, a.n)
        assertEquals(2.0, a.acc, 1e-9)
        assertNull(r.state.value.flowFixes)
        assertEquals(1, r.state.value.marks.size)
    }
}

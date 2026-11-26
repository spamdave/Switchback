package app.switchback.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HikeDaoTest {
    private lateinit var db: SwitchbackDatabase

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), SwitchbackDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun close() = db.close()

    @Test fun saveAndDeleteCascades() = runBlocking {
        val dao = db.hikeDao()
        val id = dao.saveHike(
            HikeEntity(name = "Saturday morning hike", note = "", startedAt = 1L, hasAltitude = true),
            points = listOf(
                TrackPointEntity(0, 0, 45.0, -122.0, 0.0, 100.0, false),
                TrackPointEntity(0, 1, 45.0001, -122.0, 5.0, 101.0, false),
            ),
            marks = listOf(IntersectionMarkEntity(hikeId = 0, lat = 45.0, lon = -122.0, accuracyM = 3.1)),
            stubs = listOf(TrailStubEntity(hikeId = 0, lat = 45.0, lon = -122.0, bearingDeg = 270)),
        )
        assertEquals(2, dao.points(id).size)
        assertEquals(1, dao.marks(id).size)
        assertEquals("Saturday morning hike", dao.observeHikes().first().single().name)

        dao.deleteHike(id)
        assertEquals(0, dao.points(id).size)
        assertEquals(0, dao.stubs(id).size)
    }
}

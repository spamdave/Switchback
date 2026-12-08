package app.switchback.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Guards the database against data loss:
 *  - every exported schema version can migrate, step by step, to the current version and match its schema;
 *  - the current version's schema is exported and committed;
 *  - no code anywhere enables destructive migration.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationTest {
    private val schemaDir = File("schemas/${SwitchbackDatabase::class.java.name}")

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        SwitchbackDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    private fun exportedVersions(): List<Int> =
        schemaDir.listFiles().orEmpty().mapNotNull { it.name.removeSuffix(".json").toIntOrNull() }.sorted()

    @Test
    fun currentSchemaIsExportedAndVersionsAreContiguous() {
        val versions = exportedVersions()
        assertEquals("Commit app/schemas after changing the database", SwitchbackDatabase.VERSION, versions.lastOrNull())
        assertEquals("Schema files must run 1..current with no gaps", (1..SwitchbackDatabase.VERSION).toList(), versions)
    }

    @Test
    fun everyMigrationStepExists() {
        val steps = SwitchbackDatabase.MIGRATIONS.map { it.startVersion to it.endVersion }.toSet()
        for (v in 1 until SwitchbackDatabase.VERSION) {
            assertTrue("Missing Migration($v, ${v + 1})", (v to v + 1) in steps)
        }
    }

    @Test
    fun everyPastVersionMigratesToCurrent() {
        for (v in exportedVersions()) {
            val name = "migration-from-$v.db"
            helper.createDatabase(name, v).close()
            helper.runMigrationsAndValidate(name, SwitchbackDatabase.VERSION, true, *SwitchbackDatabase.MIGRATIONS).close()
        }
    }

    @Test
    fun dataSurvivesOpeningThroughRoom() = runBlocking {
        val name = "room-open.db"
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO hikes (id, name, note, started_at, has_altitude) VALUES (1, 'Kept', '', 1700000000000, 1)")
            execSQL("INSERT INTO track_points (hike_id, seq, lat, lon, t_seconds, elevation_m, bushwhack) VALUES (1, 0, 45.0, -122.0, 0.0, 100.0, 0)")
            close()
        }
        val db = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext(), SwitchbackDatabase::class.java, name,
        ).addMigrations(*SwitchbackDatabase.MIGRATIONS).allowMainThreadQueries().build()
        helper.closeWhenFinished(db)
        assertEquals(1, db.hikeDao().points(1).size)
    }

    @Test
    fun v1HikesKeepEverythingWhenMovingToV2() {
        val name = "v1-to-v2.db"
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO hikes (id, name, note, started_at, has_altitude) VALUES (7, 'Ridge loop', 'windy', 1700000000000, 1)")
            for (i in 0 until 3) {
                execSQL("INSERT INTO track_points (hike_id, seq, lat, lon, t_seconds, elevation_m, bushwhack) VALUES (7, $i, 45.0, -122.0, $i.0, 100.0, 0)")
            }
            execSQL("INSERT INTO intersection_marks (hike_id, lat, lon, accuracy_m) VALUES (7, 45.0, -122.0, 2.5)")
            execSQL("INSERT INTO trail_stubs (hike_id, lat, lon, bearing_deg) VALUES (7, 45.0, -122.0, 90)")
            execSQL("INSERT INTO trail_names (lat, lon, name) VALUES (45.0, -122.0, 'Ridge Trail')")
            close()
        }
        helper.runMigrationsAndValidate(name, 2, true, Migrations.MIGRATION_1_2).use { db ->
            db.query("SELECT name, note, started_at, distance_m, total_s FROM hikes WHERE id = 7").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Ridge loop", c.getString(0))
                assertEquals("windy", c.getString(1))
                assertEquals(1700000000000L, c.getLong(2))
                assertEquals(0.0, c.getDouble(3), 0.0)
                assertEquals(0.0, c.getDouble(4), 0.0)
            }
            fun count(table: String) = db.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }
            assertEquals(3, count("track_points"))
            assertEquals(1, count("intersection_marks"))
            assertEquals(1, count("trail_stubs"))
            assertEquals(1, count("trail_names"))
            assertEquals(0, count("recording_points"))
        }
    }

    @Test
    fun v2HikesAndAnUnfinishedRecordingSurviveV3() {
        val name = "v2-to-v3.db"
        helper.createDatabase(name, 2).apply {
            execSQL("INSERT INTO hikes (id, name, note, started_at, has_altitude, distance_m, gain_m) VALUES (3, 'paddle with martin', '', 1700000000000, 1, 5986.0, 518.0)")
            for (i in 0 until 5) execSQL("INSERT INTO track_points (hike_id, seq, lat, lon, t_seconds, elevation_m, bushwhack) VALUES (3, $i, 27.0, -82.5, $i.0, -24.0, 0)")
            execSQL("INSERT INTO recording_state (id, started_at, active, has_altitude, bushwhack, new_distance_m) VALUES (1, 1700000000000, 1, 1, 0, 0)")
            execSQL("INSERT INTO recording_points (seq, lat, lon, t_seconds, elevation_m, bushwhack, known) VALUES (0, 27.0, -82.5, 0.0, -24.0, 0, 0)")
            close()
        }
        helper.runMigrationsAndValidate(name, 3, true, *SwitchbackDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, distance_m, gain_m FROM hikes WHERE id = 3").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("paddle with martin", c.getString(0))
                assertEquals(5986.0, c.getDouble(1), 0.0)
                assertEquals(518.0, c.getDouble(2), 0.0)
            }
            db.query("SELECT COUNT(*) FROM track_points").use { it.moveToFirst(); assertEquals(5, it.getInt(0)) }
            db.query("SELECT elevation_m, gps_alt_m, baro_m FROM recording_points").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(-24.0, c.getDouble(0), 0.0)
                assertTrue(c.isNull(1) && c.isNull(2))
            }
        }
    }

    @Test
    fun v3HikesStartUnsharedInV4() {
        val name = "v3-to-v4.db"
        helper.createDatabase(name, 3).apply {
            execSQL("INSERT INTO hikes (id, name, note, started_at, has_altitude, distance_m) VALUES (9, 'Ridge loop', '', 1700000000000, 1, 4200.0)")
            execSQL("INSERT INTO track_points (hike_id, seq, lat, lon, t_seconds, elevation_m, bushwhack) VALUES (9, 0, 45.0, -122.0, 0.0, 100.0, 0)")
            close()
        }
        helper.runMigrationsAndValidate(name, 4, true, *SwitchbackDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, distance_m, shared, share_synced, research_synced, remote_id FROM hikes WHERE id = 9").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Ridge loop", c.getString(0))
                assertEquals(4200.0, c.getDouble(1), 0.0)
                assertEquals(0, c.getInt(2))
                assertEquals(0, c.getInt(3))
                assertEquals(0, c.getInt(4))
                assertTrue(c.isNull(5))
            }
            db.query("SELECT COUNT(*) FROM track_points").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        }
    }

    @Test
    fun v4HikesKeepEverythingInV5() {
        val name = "v4-to-v5.db"
        helper.createDatabase(name, 4).apply {
            execSQL("INSERT INTO hikes (id, name, note, started_at, has_altitude, gain_m, shared, remote_id) VALUES (5, 'paddled mangrove tunnels', '', 1700000000000, 1, 0.0, 1, 'abc')")
            close()
        }
        helper.runMigrationsAndValidate(name, 5, true, *SwitchbackDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, shared, remote_id, elevation_source FROM hikes WHERE id = 5").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("paddled mangrove tunnels", c.getString(0))
                assertEquals(1, c.getInt(1))
                assertEquals("abc", c.getString(2))
                assertTrue(c.isNull(3))
            }
        }
    }

    @Test
    fun v5HikesBecomeHikesInV6() {
        val name = "v5-to-v6.db"
        helper.createDatabase(name, 5).apply {
            execSQL("INSERT INTO hikes (id, name, note, started_at, has_altitude, elevation_source) VALUES (6, 'paddle behind the sugarloaf lodge', '', 1700000000000, 1, 'baro')")
            close()
        }
        helper.runMigrationsAndValidate(name, 6, true, *SwitchbackDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, elevation_source, activity, conditions FROM hikes WHERE id = 6").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("paddle behind the sugarloaf lodge", c.getString(0))
                assertEquals("baro", c.getString(1))
                assertEquals("hike", c.getString(2))
                assertTrue(c.isNull(3))
            }
        }
    }

    @Test
    fun destructiveMigrationIsNeverEnabled() {
        val offenders = File("src").walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java") && it.name != "MigrationTest.kt" }
            .filter { it.readText().contains("fallbackToDestructive") }
            .toList()
        assertTrue("Destructive migration is not allowed: $offenders", offenders.isEmpty())
    }
}

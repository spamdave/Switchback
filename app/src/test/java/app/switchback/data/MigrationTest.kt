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
    fun destructiveMigrationIsNeverEnabled() {
        val offenders = File("src").walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java") && it.name != "MigrationTest.kt" }
            .filter { it.readText().contains("fallbackToDestructive") }
            .toList()
        assertTrue("Destructive migration is not allowed: $offenders", offenders.isEmpty())
    }
}

package app.switchback.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        HikeEntity::class,
        TrackPointEntity::class,
        IntersectionMarkEntity::class,
        TrailStubEntity::class,
        TrailNameEntity::class,
        RecordingStateEntity::class,
        RecordingPointEntity::class,
        RecordingMarkEntity::class,
        RecordingStubEntity::class,
    ],
    version = SwitchbackDatabase.VERSION,
    exportSchema = true,
)
abstract class SwitchbackDatabase : RoomDatabase() {
    abstract fun hikeDao(): HikeDao
    abstract fun recordingDao(): RecordingDao

    companion object {
        const val VERSION = 6
        const val NAME = "switchback.db"

        /**
         * Every schema change ships a Migration here, from each version to the next.
         * Destructive migration is never allowed: a missing migration must crash in tests, not wipe hikes.
         * MigrationTest enforces both.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(Migrations.MIGRATION_1_2, Migrations.MIGRATION_2_3, Migrations.MIGRATION_3_4, Migrations.MIGRATION_4_5, Migrations.MIGRATION_5_6)

        fun build(context: Context): SwitchbackDatabase =
            Room.databaseBuilder(context, SwitchbackDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}

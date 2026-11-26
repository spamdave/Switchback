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
    ],
    version = SwitchbackDatabase.VERSION,
    exportSchema = true,
)
abstract class SwitchbackDatabase : RoomDatabase() {
    abstract fun hikeDao(): HikeDao

    companion object {
        const val VERSION = 1
        const val NAME = "switchback.db"

        /**
         * Every schema change ships a Migration here, from each version to the next.
         * Destructive migration is never allowed: a missing migration must crash in tests, not wipe hikes.
         * MigrationTest enforces both.
         */
        val MIGRATIONS: Array<Migration> = arrayOf()

        fun build(context: Context): SwitchbackDatabase =
            Room.databaseBuilder(context, SwitchbackDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}

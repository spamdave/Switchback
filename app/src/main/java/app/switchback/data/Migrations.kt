package app.switchback.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Hand-written migrations. SQL matches the exported schema in app/schemas exactly. */
object Migrations {
    /** v2: hike stats columns and the in-progress recording tables. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (col in listOf("distance_m", "total_s", "moving_s", "gain_m", "loss_m", "high_m", "top_speed_ms", "bushwhack_m")) {
                db.execSQL("ALTER TABLE `hikes` ADD COLUMN `$col` REAL NOT NULL DEFAULT 0")
            }
            CREATE_V2.forEach(db::execSQL)
        }
    }

    /** v3: raw altitude readings per recorded point, for elevation filtering. */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (col in listOf("gps_alt_m", "vacc_m", "baro_m")) {
                db.execSQL("ALTER TABLE `recording_points` ADD COLUMN `$col` REAL")
            }
        }
    }

    /** v4: per-hike sharing state and server sync flags. */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (col in listOf("shared", "share_synced", "research_synced")) {
                db.execSQL("ALTER TABLE `hikes` ADD COLUMN `$col` INTEGER NOT NULL DEFAULT 0")
            }
            db.execSQL("ALTER TABLE `hikes` ADD COLUMN `remote_id` TEXT")
        }
    }

    /** v5: where each hike's elevation came from. */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `hikes` ADD COLUMN `elevation_source` TEXT")
        }
    }

    /** v6: hike or paddle (saved outings start as hikes), and sea conditions for paddles. */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `hikes` ADD COLUMN `activity` TEXT NOT NULL DEFAULT 'hike'")
            db.execSQL("ALTER TABLE `hikes` ADD COLUMN `conditions` TEXT")
        }
    }

    private val CREATE_V2 = listOf(
        "CREATE TABLE IF NOT EXISTS `recording_state` (`id` INTEGER NOT NULL, `started_at` INTEGER, `active` INTEGER NOT NULL, `has_altitude` INTEGER NOT NULL, `bushwhack` INTEGER NOT NULL, `new_distance_m` REAL NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE IF NOT EXISTS `recording_points` (`seq` INTEGER NOT NULL, `lat` REAL NOT NULL, `lon` REAL NOT NULL, `t_seconds` REAL NOT NULL, `elevation_m` REAL NOT NULL, `bushwhack` INTEGER NOT NULL, `known` INTEGER NOT NULL, PRIMARY KEY(`seq`))",
        "CREATE TABLE IF NOT EXISTS `recording_marks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `lat` REAL NOT NULL, `lon` REAL NOT NULL, `accuracy_m` REAL NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `recording_stubs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `lat` REAL NOT NULL, `lon` REAL NOT NULL, `bearing_deg` REAL NOT NULL)",
    )
}

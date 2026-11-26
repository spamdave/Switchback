package app.switchback.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Schema version 1 stores what the prototype's saveHike() keeps: raw, simplified track points plus the
 * marks and stubs taken on the trail. Stats are derived from points, so they are not stored here.
 * Every change to these classes needs a new database version, an exported schema and a Migration.
 */

@Entity(tableName = "hikes")
data class HikeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val note: String,
    /** Wall-clock time of the first kept point, epoch milliseconds. */
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "has_altitude") val hasAltitude: Boolean,
)

@Entity(
    tableName = "track_points",
    primaryKeys = ["hike_id", "seq"],
    foreignKeys = [ForeignKey(
        entity = HikeEntity::class, parentColumns = ["id"], childColumns = ["hike_id"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class TrackPointEntity(
    @ColumnInfo(name = "hike_id") val hikeId: Long,
    val seq: Int,
    val lat: Double,
    val lon: Double,
    /** Seconds since [HikeEntity.startedAt]. */
    @ColumnInfo(name = "t_seconds") val tSeconds: Double,
    @ColumnInfo(name = "elevation_m") val elevationM: Double?,
    /** Recorded with bushwhack on: off-trail travel that should not become network trail. */
    val bushwhack: Boolean,
)

@Entity(
    tableName = "intersection_marks",
    foreignKeys = [ForeignKey(
        entity = HikeEntity::class, parentColumns = ["id"], childColumns = ["hike_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("hike_id")],
)
data class IntersectionMarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "hike_id") val hikeId: Long,
    val lat: Double,
    val lon: Double,
    @ColumnInfo(name = "accuracy_m") val accuracyM: Double,
)

@Entity(
    tableName = "trail_stubs",
    foreignKeys = [ForeignKey(
        entity = HikeEntity::class, parentColumns = ["id"], childColumns = ["hike_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("hike_id")],
)
data class TrailStubEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "hike_id") val hikeId: Long,
    val lat: Double,
    val lon: Double,
    @ColumnInfo(name = "bearing_deg") val bearingDeg: Int,
)

/** A name the user gave a trail, anchored at a point on it (the prototype's trailNames). */
@Entity(tableName = "trail_names")
data class TrailNameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lat: Double,
    val lon: Double,
    val name: String,
)

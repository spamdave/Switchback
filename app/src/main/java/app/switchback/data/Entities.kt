package app.switchback.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Schema version 1 stored what the prototype's saveHike() keeps: raw, simplified track points plus the
 * marks and stubs taken on the trail. Version 2 adds the hike's stats, computed from the full
 * track before simplifying, as the prototype stores them, and the in-progress recording tables.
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
    @ColumnInfo(name = "distance_m", defaultValue = "0") val distanceM: Double = 0.0,
    @ColumnInfo(name = "total_s", defaultValue = "0") val totalS: Double = 0.0,
    @ColumnInfo(name = "moving_s", defaultValue = "0") val movingS: Double = 0.0,
    @ColumnInfo(name = "gain_m", defaultValue = "0") val gainM: Double = 0.0,
    @ColumnInfo(name = "loss_m", defaultValue = "0") val lossM: Double = 0.0,
    @ColumnInfo(name = "high_m", defaultValue = "0") val highM: Double = 0.0,
    @ColumnInfo(name = "top_speed_ms", defaultValue = "0") val topSpeedMs: Double = 0.0,
    @ColumnInfo(name = "bushwhack_m", defaultValue = "0") val bushwhackM: Double = 0.0,
    /** v4: shared to the community trail map (privacy zone applied before upload). */
    @ColumnInfo(name = "shared", defaultValue = "0") val shared: Boolean = false,
    /** v4: the server has this hike's current sharing state. */
    @ColumnInfo(name = "share_synced", defaultValue = "0") val shareSynced: Boolean = false,
    /** v4: uploaded for development research (only with research opt-in). */
    @ColumnInfo(name = "research_synced", defaultValue = "0") val researchSynced: Boolean = false,
    /** v4: the hike's id on the server, made on first upload. */
    @ColumnInfo(name = "remote_id") val remoteId: String? = null,
    /**
     * v5: where the stored elevations came from: "terrain", "terrain+baro", "baro", "gps" or "none".
     * Null for hikes saved before v5 (GPS). Hikes not yet on terrain elevation are fixed when online.
     */
    @ColumnInfo(name = "elevation_source") val elevationSource: String? = null,
    /** v6: "hike" or "paddle". Paddles sit flat at the water level and stay off the trail map. */
    @ColumnInfo(name = "activity", defaultValue = "'hike'") val activity: String = "hike",
    /** v6: for paddles, sea conditions as JSON (tide and waves), fetched when online. */
    @ColumnInfo(name = "conditions") val conditions: String? = null,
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

/*
 * The hike being recorded, saved as it goes so a killed app or a dead battery doesn't lose it.
 * Cleared when the hike is saved or discarded.
 */

/** Single row (id = 1) while a recording exists. */
@Entity(tableName = "recording_state")
data class RecordingStateEntity(
    @PrimaryKey val id: Int = 1,
    /** Epoch ms of the first fix, or null while waiting for one. */
    @ColumnInfo(name = "started_at") val startedAt: Long?,
    /** True while recording; false once stopped and waiting in review. */
    val active: Boolean,
    @ColumnInfo(name = "has_altitude") val hasAltitude: Boolean,
    val bushwhack: Boolean,
    /** Metres of trail walked that weren't on the map yet. */
    @ColumnInfo(name = "new_distance_m") val newDistanceM: Double,
)

@Entity(tableName = "recording_points")
data class RecordingPointEntity(
    @PrimaryKey val seq: Int,
    val lat: Double,
    val lon: Double,
    @ColumnInfo(name = "t_seconds") val tSeconds: Double,
    @ColumnInfo(name = "elevation_m") val elevationM: Double,
    val bushwhack: Boolean,
    /** On already-mapped trail when recorded. */
    val known: Boolean,
    /** v3: GPS height above sea level, its reported vertical accuracy, and barometric height. */
    @ColumnInfo(name = "gps_alt_m") val gpsAltM: Double? = null,
    @ColumnInfo(name = "vacc_m") val vaccM: Double? = null,
    @ColumnInfo(name = "baro_m") val baroM: Double? = null,
)

@Entity(tableName = "recording_marks")
data class RecordingMarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lat: Double,
    val lon: Double,
    @ColumnInfo(name = "accuracy_m") val accuracyM: Double,
)

@Entity(tableName = "recording_stubs")
data class RecordingStubEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lat: Double,
    val lon: Double,
    @ColumnInfo(name = "bearing_deg") val bearingDeg: Double,
)

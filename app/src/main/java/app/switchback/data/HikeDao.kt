package app.switchback.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface HikeDao {
    @Query("SELECT * FROM hikes ORDER BY started_at DESC")
    fun observeHikes(): Flow<List<HikeEntity>>

    @Query("SELECT * FROM track_points WHERE hike_id = :hikeId ORDER BY seq")
    suspend fun points(hikeId: Long): List<TrackPointEntity>

    @Query("SELECT * FROM intersection_marks WHERE hike_id = :hikeId")
    suspend fun marks(hikeId: Long): List<IntersectionMarkEntity>

    @Query("SELECT * FROM trail_stubs WHERE hike_id = :hikeId")
    suspend fun stubs(hikeId: Long): List<TrailStubEntity>

    @Insert suspend fun insertHike(hike: HikeEntity): Long
    @Insert suspend fun insertPoints(points: List<TrackPointEntity>)
    @Insert suspend fun insertMarks(marks: List<IntersectionMarkEntity>)
    @Insert suspend fun insertStubs(stubs: List<TrailStubEntity>)

    /** Saves a hike and everything recorded with it in one transaction. Returns the new hike id. */
    @Transaction
    suspend fun saveHike(
        hike: HikeEntity,
        points: List<TrackPointEntity>,
        marks: List<IntersectionMarkEntity>,
        stubs: List<TrailStubEntity>,
    ): Long {
        val id = insertHike(hike)
        insertPoints(points.map { it.copy(hikeId = id) })
        insertMarks(marks.map { it.copy(hikeId = id) })
        insertStubs(stubs.map { it.copy(hikeId = id) })
        return id
    }

    @Query("DELETE FROM hikes WHERE id = :hikeId")
    suspend fun deleteHike(hikeId: Long)

    @Query("SELECT * FROM trail_names")
    fun observeTrailNames(): Flow<List<TrailNameEntity>>

    @Query("SELECT * FROM hikes ORDER BY started_at DESC")
    suspend fun hikes(): List<HikeEntity>

    @Query("SELECT * FROM track_points ORDER BY hike_id, seq")
    suspend fun allPoints(): List<TrackPointEntity>

    @Query("SELECT * FROM intersection_marks ORDER BY id")
    suspend fun allMarks(): List<IntersectionMarkEntity>

    @Query("SELECT * FROM trail_stubs ORDER BY id")
    suspend fun allStubs(): List<TrailStubEntity>

    @Query("SELECT * FROM trail_names")
    suspend fun trailNames(): List<TrailNameEntity>

    @Insert suspend fun insertTrailName(n: TrailNameEntity)

    @androidx.room.Update suspend fun updateHike(h: HikeEntity)

    @Query("UPDATE hikes SET shared = :shared, share_synced = 0 WHERE id = :id")
    suspend fun setShared(id: Long, shared: Boolean)

    @Query("UPDATE hikes SET shared = :shared, share_synced = 0 WHERE shared != :shared")
    suspend fun setAllShared(shared: Boolean)

    /** Marks the share upload done, unless the hike's sharing changed while it was uploading. */
    @Query("UPDATE hikes SET share_synced = 1, remote_id = :remoteId WHERE id = :id AND shared = :shared")
    suspend fun markShareSynced(id: Long, shared: Boolean, remoteId: String?)

    @Query("UPDATE hikes SET remote_id = :remoteId WHERE id = :id")
    suspend fun setRemoteId(id: Long, remoteId: String)

    @Query("UPDATE hikes SET research_synced = 1 WHERE id = :id")
    suspend fun markResearchSynced(id: Long)

    @Query("UPDATE hikes SET research_synced = 0")
    suspend fun resetResearchSynced()

    /** Hikes whose elevation isn't from the terrain model yet. */
    @Query("SELECT * FROM hikes WHERE elevation_source IS NULL OR elevation_source NOT LIKE 'terrain%'")
    suspend fun hikesWithoutTerrain(): List<HikeEntity>

    /** Changing hike/paddle redoes the elevation (on next sync) and re-sends shared and research copies. */
    @Query("UPDATE hikes SET activity = :activity, elevation_source = NULL, conditions = NULL, share_synced = 0, research_synced = 0 WHERE id = :id")
    suspend fun setActivity(id: Long, activity: String)

    /** Paddles still waiting for tide and wave conditions. */
    @Query("SELECT * FROM hikes WHERE activity = 'paddle' AND conditions IS NULL")
    suspend fun paddlesWithoutConditions(): List<HikeEntity>

    @Query("UPDATE hikes SET conditions = :json, research_synced = 0 WHERE id = :id")
    suspend fun setConditions(id: Long, json: String)

    @Query("SELECT * FROM hikes WHERE id = :id")
    suspend fun hike(id: Long): HikeEntity?

    @androidx.room.Update suspend fun updatePoints(p: List<TrackPointEntity>)

    @Query("DELETE FROM trail_names WHERE id IN (:ids)")
    suspend fun deleteTrailNames(ids: List<Long>)
}

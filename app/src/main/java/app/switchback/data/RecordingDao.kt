package app.switchback.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
interface RecordingDao {
    @Query("SELECT * FROM recording_state WHERE id = 1")
    suspend fun state(): RecordingStateEntity?

    @Upsert suspend fun putState(state: RecordingStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addPoint(p: RecordingPointEntity)
    @Insert suspend fun addMark(m: RecordingMarkEntity)
    @Insert suspend fun addStub(s: RecordingStubEntity)

    @Query("SELECT * FROM recording_points ORDER BY seq") suspend fun points(): List<RecordingPointEntity>
    @Query("SELECT * FROM recording_marks ORDER BY id") suspend fun marks(): List<RecordingMarkEntity>
    @Query("SELECT * FROM recording_stubs ORDER BY id") suspend fun stubs(): List<RecordingStubEntity>

    @Query("DELETE FROM recording_state") suspend fun clearState()
    @Query("DELETE FROM recording_points") suspend fun clearPoints()
    @Query("DELETE FROM recording_marks") suspend fun clearMarks()
    @Query("DELETE FROM recording_stubs") suspend fun clearStubs()

    @Transaction
    suspend fun clear() {
        clearState(); clearPoints(); clearMarks(); clearStubs()
    }
}

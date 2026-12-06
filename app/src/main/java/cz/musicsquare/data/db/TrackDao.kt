package cz.musicsquare.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class TrackDao {

    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE")
    abstract fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks")
    abstract suspend fun getAll(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id = :id")
    abstract suspend fun getById(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    abstract suspend fun getByIds(ids: List<Long>): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE analyzed = 0 ORDER BY dateModified DESC")
    abstract suspend fun getUnanalyzed(): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM tracks")
    abstract suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM tracks WHERE analyzed = 1")
    abstract fun observeAnalyzedCount(): Flow<Int>

    @Upsert
    abstract suspend fun upsertAll(tracks: List<TrackEntity>)

    @Upsert
    abstract suspend fun upsert(track: TrackEntity)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    abstract suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE tracks SET moodX = :x, moodY = :y WHERE id = :id")
    abstract suspend fun updateMood(id: Long, x: Float, y: Float)

    @Transaction
    open suspend fun updateMoods(coords: Map<Long, Pair<Float, Float>>) {
        coords.forEach { (id, xy) -> updateMood(id, xy.first, xy.second) }
    }
}

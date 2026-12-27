package cz.musicsquare.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Souřadnice skladby ve všech čtvercích (Y je společné: rychlá/pomalá). */
data class SquareCoords(val moodX: Float, val y: Float, val characterX: Float, val complexityX: Float)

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

    @Query(
        "SELECT * FROM tracks " +
            "WHERE LOWER(title) LIKE '%' || :pattern || '%' ESCAPE '\\' " +
            "OR LOWER(artist) LIKE '%' || :pattern || '%' ESCAPE '\\' " +
            "OR LOWER(album) LIKE '%' || :pattern || '%' ESCAPE '\\' " +
            "LIMIT :limit"
    )
    abstract suspend fun search(pattern: String, limit: Int = 500): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE analyzed = 0 OR featuresVersion < $FEATURES_VERSION ORDER BY analyzed ASC, dateModified DESC")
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

    @Query("UPDATE tracks SET moodX = :x, moodY = :y, characterX = :cx, complexityX = :kx WHERE id = :id")
    abstract suspend fun updateCoords(id: Long, x: Float, y: Float, cx: Float, kx: Float)

    @Transaction
    open suspend fun updateAllCoords(coords: Map<Long, SquareCoords>) {
        coords.forEach { (id, c) -> updateCoords(id, c.moodX, c.y, c.characterX, c.complexityX) }
    }
}

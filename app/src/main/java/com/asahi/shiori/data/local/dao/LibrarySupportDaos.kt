package com.asahi.shiori.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.asahi.shiori.data.local.entity.FavoriteEntity
import com.asahi.shiori.data.local.entity.PlayHistoryEntity
import com.asahi.shiori.data.local.entity.QueueItemEntity
import com.asahi.shiori.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {

    @Query("SELECT trackUri FROM favorites")
    fun observeFavoriteUriList(): Flow<List<String>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN favorites f ON f.trackUri = t.uri
        ORDER BY f.addedAtMs DESC
        """
    )
    fun observeFavoriteTracks(): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE trackUri = :trackUri")
    suspend fun removeFavorite(trackUri: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE trackUri = :trackUri)")
    suspend fun isFavorite(trackUri: String): Boolean
}

@Dao
interface HistoryDao {

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN play_history h ON h.trackUri = t.uri
        ORDER BY h.playedAtMs DESC
        LIMIT :limit
        """
    )
    fun observeRecentTracks(limit: Int = 100): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entity: PlayHistoryEntity)

    @Query(
        """
        DELETE FROM play_history WHERE trackUri NOT IN (
            SELECT trackUri FROM play_history ORDER BY playedAtMs DESC LIMIT :limit
        )
        """
    )
    suspend fun trimToLimit(limit: Int = 100)

    @Transaction
    suspend fun recordAndTrim(trackUri: String, playedAtMs: Long, limit: Int = 100) {
        upsertHistory(PlayHistoryEntity(trackUri, playedAtMs))
        trimToLimit(limit)
    }

    @Query("DELETE FROM play_history")
    suspend fun clearHistory()
}

@Dao
interface QueueDao {

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playback_queue q ON q.trackUri = t.uri
        ORDER BY q.position ASC
        """
    )
    suspend fun getQueueTracks(): List<TrackEntity>

    @Query("DELETE FROM playback_queue")
    suspend fun clearQueue()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueueItems(items: List<QueueItemEntity>)

    @Transaction
    suspend fun replaceQueue(trackUris: List<String>) {
        clearQueue()
        if (trackUris.isNotEmpty()) {
            insertQueueItems(trackUris.mapIndexed { idx, uri -> QueueItemEntity(idx, uri) })
        }
    }
}

package com.asahi.shiori.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.asahi.shiori.data.local.entity.HiddenFolderEntity
import com.asahi.shiori.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {

    @Query("SELECT * FROM tracks WHERE folderPath NOT IN (SELECT path FROM hidden_folders) ORDER BY title COLLATE NOCASE ASC")
    fun observeVisibleTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT path FROM hidden_folders")
    fun observeHiddenFolders(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHiddenFolder(entity: HiddenFolderEntity)

    @Query("DELETE FROM hidden_folders WHERE path = :path")
    suspend fun deleteHiddenFolder(path: String)

    @Query("SELECT * FROM tracks")
    suspend fun getAllTracksOnce(): List<TrackEntity>

    @Query("DELETE FROM tracks")
    suspend fun clearTracks()

    @Query("DELETE FROM tracks WHERE mediaId IN (:mediaIds)")
    suspend fun deleteTracksByIds(mediaIds: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTracks(tracks: List<TrackEntity>)

    @Transaction
    suspend fun syncTracksIncremental(
        upserts: List<TrackEntity>,
        removedIds: List<String>
    ) {
        if (removedIds.isNotEmpty()) {
            for (chunk in removedIds.chunked(SQLITE_BIND_CHUNK)) {
                deleteTracksByIds(chunk)
            }
        }
        if (upserts.isNotEmpty()) {
            for (chunk in upserts.chunked(SQLITE_BIND_CHUNK)) {
                insertTracks(chunk)
            }
        }
    }

    @Query("SELECT * FROM tracks WHERE uri IN (:uris)")
    suspend fun getTracksByUris(uris: List<String>): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun countTracks(): Int

    companion object {
        private const val SQLITE_BIND_CHUNK = 500
    }
}

package com.asahi.shiori.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.asahi.shiori.data.local.entity.PlaylistEntity
import com.asahi.shiori.data.local.entity.PlaylistTrackEntity
import com.asahi.shiori.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

data class PlaylistMetaRow(
    val id: Long,
    val name: String,
    val createdAtMs: Long,
    val trackCount: Int,
    val coverUri: String?
)

@Dao
interface PlaylistDao {

    @Query(
        """
        SELECT p.id, p.name, p.createdAtMs,
               COUNT(pt.trackUri) AS trackCount,
               (SELECT t.artworkUri FROM playlist_tracks pt2
                INNER JOIN tracks t ON t.uri = pt2.trackUri
                WHERE pt2.playlistId = p.id
                ORDER BY pt2.position ASC LIMIT 1) AS coverUri
        FROM playlists p
        LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id
        GROUP BY p.id
        ORDER BY p.createdAtMs DESC
        """
    )
    fun observePlaylistsWithMeta(): Flow<List<PlaylistMetaRow>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON pt.trackUri = t.uri
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.position ASC
        """
    )
    fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun createPlaylist(entity: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistTrack(entity: PlaylistTrackEntity): Long

    @Transaction
    suspend fun addTrackToPlaylist(playlistId: Long, trackUri: String, addedAtMs: Long) {
        val pos = nextPosition(playlistId)
        insertPlaylistTrack(
            PlaylistTrackEntity(
                playlistId = playlistId,
                trackUri = trackUri,
                position = pos,
                addedAtMs = addedAtMs
            )
        )
    }

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackUri = :trackUri")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackUri: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTracks(entries: List<PlaylistTrackEntity>)

    @Transaction
    suspend fun reorderPlaylist(playlistId: Long, orderedTrackUris: List<String>, nowMs: Long) {
        clearPlaylistTracks(playlistId)
        val entries = orderedTrackUris.distinct().mapIndexed { idx, uri ->
            PlaylistTrackEntity(
                playlistId = playlistId,
                trackUri = uri,
                position = idx,
                addedAtMs = nowMs
            )
        }
        if (entries.isNotEmpty()) {
            insertPlaylistTracks(entries)
        }
    }
}

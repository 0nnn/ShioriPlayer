package com.asahi.shiori.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "hidden_folders")
data class HiddenFolderEntity(
    @PrimaryKey val path: String
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAtMs: Long
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackUri"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["trackUri"])
    ]
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val trackUri: String,
    val position: Int,
    val addedAtMs: Long
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val trackUri: String,
    val addedAtMs: Long
)

@Entity(
    tableName = "play_history",
    indices = [Index(value = ["playedAtMs"])]
)
data class PlayHistoryEntity(
    @PrimaryKey val trackUri: String,
    val playedAtMs: Long
)

@Entity(tableName = "playback_queue")
data class QueueItemEntity(
    @PrimaryKey val position: Int,
    val trackUri: String
)

package com.asahi.shiori.domain.model

import android.net.Uri
import androidx.compose.runtime.Immutable

@Immutable
data class Album(
    val name: String,
    val artist: String,
    val artworkUri: Uri? = null,
    val trackCount: Int = 0,
    val totalDurationMs: Long = 0L
)

@Immutable
data class Artist(
    val name: String,
    val artworkUri: Uri? = null,
    val trackCount: Int = 0
)

@Immutable
data class Playlist(
    val id: Long,
    val name: String,
    val coverUri: Uri? = null,
    val trackCount: Int = 0,
    val createdAtMs: Long = 0L
)

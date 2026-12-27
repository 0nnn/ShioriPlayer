package com.asahi.shiori.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface AppDestination {
    @Serializable
    data object HomeRoot : AppDestination

    @Serializable
    data object AllSongs : AppDestination

    @Serializable
    data object RecentlyPlayed : AppDestination

    @Serializable
    data object Favorites : AppDestination

    @Serializable
    data object Albums : AppDestination

    @Serializable
    data class AlbumDetail(val albumName: String) : AppDestination

    @Serializable
    data object Artists : AppDestination

    @Serializable
    data class ArtistDetail(val artistName: String) : AppDestination

    @Serializable
    data object Playlists : AppDestination

    @Serializable
    data class PlaylistDetail(
        val playlistId: Long,
        val playlistName: String
    ) : AppDestination

    @Serializable
    data class FolderTracks(
        val folderPath: String,
        val folderName: String
    ) : AppDestination

    @Serializable
    data object SettingsMain : AppDestination

    @Serializable
    data object LibraryOverview : AppDestination

    @Serializable
    data object UiSettings : AppDestination

    @Serializable
    data object LyricSettings : AppDestination

    @Serializable
    data object NotificationSettings : AppDestination

    @Serializable
    data object ExoPlayerSettings : AppDestination

    @Serializable
    data object MediaCodecList : AppDestination

    @Serializable
    data object FfmpegCodecList : AppDestination

    @Serializable
    data object CrossfadeSettings : AppDestination

    @Serializable
    data object ReplayGainSettings : AppDestination

    @Serializable
    data object ListeningHistorySettings : AppDestination

    @Serializable
    data object ColorOsLyricSettings : AppDestination

    @Serializable
    data object LyriconSettings : AppDestination

    @Serializable
    data object FluidShaderSettings : AppDestination

    @Serializable
    data object VocalSeparationSettings : AppDestination

    @Serializable
    data object LandscapePlayerSettings : AppDestination

    @Serializable
    data object AutoFuriganaSettings : AppDestination

    @Serializable
    data object About : AppDestination
}

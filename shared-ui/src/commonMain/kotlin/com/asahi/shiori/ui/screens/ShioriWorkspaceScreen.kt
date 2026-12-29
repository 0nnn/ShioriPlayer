package com.asahi.shiori.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.LibraryAggregator
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.domain.port.LibraryPort
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.domain.port.SettingsPort
import com.asahi.shiori.ui.shell.ShioriAdaptiveShell
import com.asahi.shiori.ui.shell.ShioriNavDestination
import com.asahi.shiori.ui.shell.ShioriShellLabels
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.ShioriWindowMetrics
import kotlinx.coroutines.launch

/**
 * Single unified Shiori workspace screen shared across Samsung DeX, Android Tablets,
 * Windows, and Linux. Driven purely by [PlaybackPort], [LibraryPort], and [SettingsPort].
 */
@Composable
fun ShioriWorkspaceScreen(
    playbackPort: PlaybackPort,
    libraryPort: LibraryPort,
    settingsPort: SettingsPort,
    subtitle: String? = null,
    statusText: String? = null,
    errorBanner: String? = null,
    showVolumeSlider: Boolean = true,
    labels: ShioriShellLabels = ShioriShellLabels(),
    headerActions: (@Composable () -> Unit)? = null,
    emptyState: @Composable () -> Unit = {},
    settingsContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val settings by settingsPort.settings.collectAsState()
    val tracks by libraryPort.tracks.collectAsState()
    val albums by libraryPort.albums.collectAsState()
    val artists by libraryPort.artists.collectAsState()
    val recentlyPlayed by libraryPort.recentlyPlayed.collectAsState()
    val playbackState by playbackPort.state.collectAsState()
    val positionMs by playbackPort.positionMs.collectAsState()

    var selectedDestination by remember { mutableStateOf(ShioriNavDestination.HOME) }
    var selectedAlbum by remember { mutableStateOf<MediaAlbum?>(null) }
    var selectedArtist by remember { mutableStateOf<MediaArtist?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var nowPlayingExpanded by remember { mutableStateOf(false) }

    val sortedAndFilteredSongs = remember(tracks, settings.songSortOrder, settings.sortDescending, searchQuery) {
        val sorted = LibraryAggregator.sortTracks(tracks, settings.songSortOrder, settings.sortDescending)
        if (searchQuery.isBlank()) sorted else LibraryAggregator.searchTracks(sorted, searchQuery)
    }

    FlamingoTheme(themeMode = settings.themeMode) {
        val colors = FlamingoTheme.colors
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val rootMetrics = remember(maxWidth, maxHeight) {
                ShioriWindowMetrics(widthDp = maxWidth, heightDp = maxHeight)
            }
            CompositionLocalProvider(LocalWindowMetrics provides rootMetrics) {
                Box(modifier = Modifier.fillMaxSize()) {
            ShioriAdaptiveShell(
                selectedDestination = selectedDestination,
                onSelectDestination = { next ->
                    selectedDestination = next
                    selectedAlbum = null
                    selectedArtist = null
                },
                subtitle = subtitle,
                labels = labels,
                sidebarFooter = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Dark Mode",
                            color = colors.textSecondary,
                            fontSize = 13.sp
                        )
                        Switch(
                            checked = colors.isDark,
                            onCheckedChange = { dark ->
                                scope.launch {
                                    settingsPort.update {
                                        it.copy(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
                                    }
                                }
                            }
                        )
                    }
                },
                floatingBottomBar = {
                    ShioriFloatingPlayerBar(
                        state = playbackState,
                        positionMs = positionMs,
                        onExpandNowPlaying = { nowPlayingExpanded = true },
                        onTogglePlayPause = playbackPort::togglePlayPause,
                        onPrevious = playbackPort::seekToPrevious,
                        onNext = playbackPort::seekToNext,
                        onSeekTo = playbackPort::seekTo,
                        onVolumeChange = playbackPort::setVolume,
                        onToggleShuffle = playbackPort::toggleShuffle,
                        onCycleRepeat = playbackPort::cycleRepeatMode,
                        showVolumeSlider = showVolumeSlider,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp, vertical = 14.dp)
                    )
                }
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Persistent top header (suppressed when inside Album/Artist drill-down)
                    if (selectedAlbum == null && selectedArtist == null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 28.dp, end = 28.dp, top = 22.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = labels.titleFor(selectedDestination),
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onBackground
                                )
                                val summary = buildString {
                                    append("${tracks.size} songs · ${albums.size} albums · ${artists.size} artists")
                                    if (!statusText.isNullOrBlank()) {
                                        append(" · ")
                                        append(statusText)
                                    }
                                }
                                Text(
                                    text = summary,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                            if (headerActions != null) {
                                headerActions()
                            }
                        }
                    }

                    if (!errorBanner.isNullOrBlank()) {
                        val errShape = remember { FlamingoRoundedCornerShape(12.dp) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 28.dp, vertical = 4.dp)
                                .clip(errShape)
                                .background(colors.primary.copy(alpha = 0.14f))
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = errorBanner,
                                color = colors.primary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        val activeAlbum = selectedAlbum
                        val activeArtist = selectedArtist
                        when {
                            activeAlbum != null -> {
                                val albumTracks = remember(tracks, activeAlbum.name) {
                                    LibraryAggregator.tracksForAlbum(tracks, activeAlbum.name)
                                }
                                SharedAlbumDetailView(
                                    album = activeAlbum,
                                    tracks = albumTracks,
                                    currentTrackUri = playbackState.currentTrack?.uri,
                                    onBack = { selectedAlbum = null },
                                    onPlayTrack = playbackPort::playTrack,
                                    onShuffleAlbum = playbackPort::playQueueShuffled
                                )
                            }

                            activeArtist != null -> {
                                val artistTracks = remember(tracks, activeArtist.name) {
                                    LibraryAggregator.tracksForArtist(tracks, activeArtist.name)
                                }
                                SharedArtistDetailView(
                                    artist = activeArtist,
                                    tracks = artistTracks,
                                    currentTrackUri = playbackState.currentTrack?.uri,
                                    onBack = { selectedArtist = null },
                                    onPlayTrack = playbackPort::playTrack,
                                    onShuffleArtist = playbackPort::playQueueShuffled
                                )
                            }

                            selectedDestination == ShioriNavDestination.HOME -> SharedHomeView(
                                tracks = sortedAndFilteredSongs,
                                albums = albums,
                                recentlyPlayed = recentlyPlayed,
                                currentTrackUri = playbackState.currentTrack?.uri,
                                onPlayTrack = playbackPort::playTrack,
                                onShuffleAll = playbackPort::playQueueShuffled,
                                onOpenAlbum = { selectedAlbum = it },
                                emptyState = emptyState
                            )

                            selectedDestination == ShioriNavDestination.ALL_SONGS -> SharedSongsView(
                                tracks = sortedAndFilteredSongs,
                                searchQuery = searchQuery,
                                onSearchQueryChange = { searchQuery = it },
                                sortOrder = settings.songSortOrder,
                                sortDescending = settings.sortDescending,
                                onSelectSort = { order ->
                                    scope.launch {
                                        settingsPort.update { cur ->
                                            if (cur.songSortOrder == order) {
                                                cur.copy(sortDescending = !cur.sortDescending)
                                            } else {
                                                cur.copy(songSortOrder = order, sortDescending = false)
                                            }
                                        }
                                    }
                                },
                                currentTrackUri = playbackState.currentTrack?.uri,
                                onPlayTrack = playbackPort::playTrack,
                                onShuffleAll = playbackPort::playQueueShuffled,
                                emptyState = emptyState
                            )

                            selectedDestination == ShioriNavDestination.ALBUMS -> SharedAlbumsGridView(
                                albums = albums,
                                onAlbumClick = { selectedAlbum = it },
                                emptyState = emptyState
                            )

                            selectedDestination == ShioriNavDestination.ARTISTS -> SharedArtistsGridView(
                                artists = artists,
                                onArtistClick = { selectedArtist = it },
                                emptyState = emptyState
                            )

                            selectedDestination == ShioriNavDestination.RECENTLY_PLAYED -> SharedSongsView(
                                tracks = recentlyPlayed,
                                searchQuery = "",
                                onSearchQueryChange = {},
                                sortOrder = settings.songSortOrder,
                                sortDescending = settings.sortDescending,
                                onSelectSort = {},
                                currentTrackUri = playbackState.currentTrack?.uri,
                                onPlayTrack = playbackPort::playTrack,
                                onShuffleAll = playbackPort::playQueueShuffled,
                                emptyState = emptyState
                            )

                            selectedDestination == ShioriNavDestination.SETTINGS -> settingsContent()

                            else -> SharedHomeView(
                                tracks = sortedAndFilteredSongs,
                                albums = albums,
                                recentlyPlayed = recentlyPlayed,
                                currentTrackUri = playbackState.currentTrack?.uri,
                                onPlayTrack = playbackPort::playTrack,
                                onShuffleAll = playbackPort::playQueueShuffled,
                                onOpenAlbum = { selectedAlbum = it },
                                emptyState = emptyState
                            )
                        }
                    }
                }
            }

            // Expandable flagship Two-Pane Now Playing overlay
            AnimatedVisibility(
                visible = nowPlayingExpanded && playbackState.currentTrack != null,
                enter = slideInVertically { it / 4 } + fadeIn(),
                exit = slideOutVertically { it / 4 } + fadeOut()
            ) {
                ShioriSharedNowPlayingView(
                    state = playbackState,
                    positionMs = positionMs,
                    settings = settings,
                    onCollapse = { nowPlayingExpanded = false },
                    onTogglePlayPause = playbackPort::togglePlayPause,
                    onPrevious = playbackPort::seekToPrevious,
                    onNext = playbackPort::seekToNext,
                    onSeekTo = playbackPort::seekTo,
                    onVolumeChange = playbackPort::setVolume,
                    onToggleShuffle = playbackPort::toggleShuffle,
                    onCycleRepeat = playbackPort::cycleRepeatMode,
                    onSkipToQueueIndex = playbackPort::skipToQueueIndex,
                    onToggleRuby = {
                        scope.launch {
                            settingsPort.update { it.copy(lyricFuriganaEnabled = !it.lyricFuriganaEnabled) }
                        }
                    },
                    onToggleTranslation = {
                        scope.launch {
                            settingsPort.update { it.copy(nowPlayingTranslation = !it.nowPlayingTranslation) }
                        }
                    },
                    onToggleVerticalCjk = {
                        scope.launch {
                            settingsPort.update {
                                it.copy(landscapeVerticalCjkEnabled = !it.landscapeVerticalCjkEnabled)
                            }
                        }
                    },
                    showVolumeSlider = showVolumeSlider
                )
            }
                }
            }
        }
    }
}

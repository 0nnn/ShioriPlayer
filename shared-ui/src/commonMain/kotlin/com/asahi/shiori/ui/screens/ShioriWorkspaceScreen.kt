package com.asahi.shiori.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.LibraryAggregator
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.port.LibraryPort
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.domain.port.SettingsPort
import com.asahi.shiori.ui.components.LocalBottomBarInset
import com.asahi.shiori.ui.home.HomeContent
import com.asahi.shiori.ui.library.AlbumDetailContent
import com.asahi.shiori.ui.library.AlbumsContent
import com.asahi.shiori.ui.library.ArtistDetailContent
import com.asahi.shiori.ui.library.ArtistsContent
import com.asahi.shiori.ui.library.PlaylistsContent
import com.asahi.shiori.ui.library.TrackListContent
import com.asahi.shiori.ui.shell.ShioriAdaptiveShell
import com.asahi.shiori.ui.shell.ShioriNavDestination
import com.asahi.shiori.ui.shell.ShioriShellLabels
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.strings.ShioriLanguage
import com.asahi.shiori.ui.strings.resolveShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.ShioriMotion
import com.asahi.shiori.ui.theme.ShioriWindowMetrics
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Unified wide-screen workspace host (Desktop / Samsung DeX / Tablets) driving the single-source
 * `:shared-ui` screens ([HomeContent], [TrackListContent], [AlbumsContent], [AlbumDetailContent],
 * [ArtistsContent], [ArtistDetailContent], [PlaylistsContent]) through [PlaybackPort], [LibraryPort],
 * and [SettingsPort].
 */
@Composable
fun ShioriWorkspaceScreen(
    playbackPort: PlaybackPort,
    libraryPort: LibraryPort,
    settingsPort: SettingsPort,
    language: ShioriLanguage = ShioriLanguage.AUTO,
    errorBanner: String? = null,
    showVolumeSlider: Boolean = true,
    emptyState: @Composable () -> Unit = {},
    settingsContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val settings by settingsPort.settings.collectAsState()
    val tracks by libraryPort.tracks.collectAsState()
    val albums by libraryPort.albums.collectAsState()
    val artists by libraryPort.artists.collectAsState()
    val playlists by libraryPort.playlists.collectAsState()
    val favoriteUris by libraryPort.favoriteUris.collectAsState()
    val recentlyPlayed by libraryPort.recentlyPlayed.collectAsState()
    val isScanning by libraryPort.isScanning.collectAsState()
    val playbackState by playbackPort.state.collectAsState()

    val strings = remember(language) { resolveShioriStrings(language) }
    val labels = remember(strings) { ShioriShellLabels.from(strings) }

    var selectedDestination by remember { mutableStateOf(ShioriNavDestination.HOME) }
    var selectedAlbum by remember { mutableStateOf<MediaAlbum?>(null) }
    var selectedArtist by remember { mutableStateOf<MediaArtist?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<Long?>(null) }
    var recommendationSeed by remember { mutableIntStateOf(1) }
    var nowPlayingExpanded by remember { mutableStateOf(false) }
    val workspaceFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { workspaceFocus.requestFocus() }
    }

    val sortedSongs = remember(tracks, settings.songSortOrder, settings.sortDescending) {
        LibraryAggregator.sortTracks(tracks, settings.songSortOrder, settings.sortDescending)
    }

    val favoriteTracks = remember(tracks, favoriteUris, settings.songSortOrder, settings.sortDescending) {
        val favs = tracks.filter { it.uri in favoriteUris }
        LibraryAggregator.sortTracks(favs, settings.songSortOrder, settings.sortDescending)
    }

    val recommendations = remember(tracks, recommendationSeed) {
        if (tracks.isEmpty()) emptyList()
        else tracks.shuffled(Random(recommendationSeed * 7919 + tracks.size)).take(10)
    }

    val activePlaylist = remember(playlists, selectedPlaylistId) {
        selectedPlaylistId?.let { id -> playlists.firstOrNull { it.id == id } }
    }

    val onToggleFavorite: (String) -> Unit = { uri ->
        scope.launch { libraryPort.toggleFavorite(uri) }
    }
    val onAddToPlaylist: (Long, String) -> Unit = { pid, uri ->
        scope.launch { libraryPort.addTrackToPlaylist(pid, uri) }
    }

    val sheetExpandProgress by animateFloatAsState(
        targetValue = if (nowPlayingExpanded && playbackState.currentTrack != null) 1f else 0f,
        animationSpec = ShioriMotion.sheetSpring(),
        label = "shiori_sheet_expand_progress"
    )

    FlamingoTheme(themeMode = settings.themeMode) {
        val colors = FlamingoTheme.colors
        val bottomBarInset = if (playbackState.currentTrack != null) 112.dp else 24.dp
        CompositionLocalProvider(
            LocalShioriStrings provides strings,
            LocalBottomBarInset provides bottomBarInset
        ) {
            BoxWithConstraints(modifier = modifier.fillMaxSize()) {
                val rootMetrics = remember(maxWidth, maxHeight) {
                    ShioriWindowMetrics(widthDp = maxWidth, heightDp = maxHeight)
                }
                CompositionLocalProvider(LocalWindowMetrics provides rootMetrics) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .focusRequester(workspaceFocus)
                            .focusable()
                            .onKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                                when (event.key) {
                                    Key.Escape -> when {
                                        nowPlayingExpanded -> {
                                            nowPlayingExpanded = false
                                            true
                                        }
                                        selectedAlbum != null -> {
                                            selectedAlbum = null
                                            true
                                        }
                                        selectedArtist != null -> {
                                            selectedArtist = null
                                            true
                                        }
                                        selectedPlaylistId != null -> {
                                            selectedPlaylistId = null
                                            true
                                        }
                                        else -> false
                                    }

                                    Key.Spacebar -> if (playbackState.currentTrack != null) {
                                        playbackPort.togglePlayPause()
                                        true
                                    } else {
                                        false
                                    }

                                    Key.DirectionLeft -> if (playbackState.currentTrack != null) {
                                        if (event.isCtrlPressed || event.isAltPressed) {
                                            playbackPort.seekToPrevious()
                                        } else {
                                            val curPos = playbackPort.positionMs.value
                                            playbackPort.seekTo((curPos - 5_000L).coerceAtLeast(0L))
                                        }
                                        true
                                    } else {
                                        false
                                    }

                                    Key.DirectionRight -> if (playbackState.currentTrack != null) {
                                        if (event.isCtrlPressed || event.isAltPressed) {
                                            playbackPort.seekToNext()
                                        } else {
                                            val curPos = playbackPort.positionMs.value
                                            playbackPort.seekTo(
                                                (curPos + 5_000L).coerceAtMost(playbackState.durationMs.coerceAtLeast(0L))
                                            )
                                        }
                                        true
                                    } else {
                                        false
                                    }

                                    Key.L -> if (playbackState.currentTrack != null) {
                                        nowPlayingExpanded = !nowPlayingExpanded
                                        true
                                    } else {
                                        false
                                    }

                                    Key.F -> if (event.isCtrlPressed || event.isMetaPressed) {
                                        nowPlayingExpanded = false
                                        selectedAlbum = null
                                        selectedArtist = null
                                        selectedPlaylistId = null
                                        selectedDestination = ShioriNavDestination.ALL_SONGS
                                        true
                                    } else {
                                        false
                                    }

                                    else -> false
                                }
                            }
                    ) {
                        val layer1Corner = ShioriMotion.layer1CornerFor(sheetExpandProgress)
                        val layer1Scale = ShioriMotion.layer1ScaleFor(sheetExpandProgress)
                        ShioriAdaptiveShell(
                            selectedDestination = selectedDestination,
                            onSelectDestination = { next ->
                                selectedDestination = next
                                selectedAlbum = null
                                selectedArtist = null
                                selectedPlaylistId = null
                            },
                            labels = labels,
                            modifier = Modifier.graphicsLayer {
                                scaleX = layer1Scale
                                scaleY = layer1Scale
                                alpha = (1f - sheetExpandProgress * 0.52f).coerceIn(0.45f, 1f)
                                clip = sheetExpandProgress > 0.002f
                                shape = if (sheetExpandProgress > 0.002f) {
                                    FlamingoRoundedCornerShape(layer1Corner)
                                } else {
                                    RectangleShape
                                }
                            },
                            floatingBottomBar = {
                                LocalPositionMiniPlayerBar(
                                    playbackPort = playbackPort,
                                    state = playbackState,
                                    onExpandNowPlaying = { nowPlayingExpanded = true },
                                    showVolumeSlider = showVolumeSlider,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 24.dp, vertical = 16.dp)
                                )
                            }
                        ) {
                            val onOpenAlbumByName: (String) -> Unit = { albumName ->
                                albums.firstOrNull { it.name == albumName }?.let { found ->
                                    selectedArtist = null
                                    selectedPlaylistId = null
                                    selectedAlbum = found
                                }
                            }
                            val onOpenArtistByName: (String) -> Unit = { artistName ->
                                artists.firstOrNull { it.name == artistName }?.let { found ->
                                    selectedAlbum = null
                                    selectedPlaylistId = null
                                    selectedArtist = found
                                }
                            }

                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                CompositionLocalProvider(LocalStablePaneWidthDp provides maxWidth) {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        if (!errorBanner.isNullOrBlank()) {
                                            val errShape = remember { FlamingoRoundedCornerShape(12.dp) }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 20.dp, vertical = 6.dp)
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
                                                    AlbumDetailContent(
                                                        albumName = activeAlbum.name,
                                                        tracks = albumTracks,
                                                        currentTrackUri = playbackState.currentTrack?.uri,
                                                        onBack = { selectedAlbum = null },
                                                        onPlayTrack = playbackPort::playTrack,
                                                        onPlayShuffled = playbackPort::playQueueShuffled,
                                                        onOpenArtist = onOpenArtistByName
                                                    )
                                                }

                                                activeArtist != null -> {
                                                    val artistTracks = remember(tracks, activeArtist.name) {
                                                        LibraryAggregator.tracksForArtist(tracks, activeArtist.name)
                                                    }
                                                    ArtistDetailContent(
                                                        artistName = activeArtist.name,
                                                        tracks = artistTracks,
                                                        currentTrackUri = playbackState.currentTrack?.uri,
                                                        onBack = { selectedArtist = null },
                                                        onPlayTrack = playbackPort::playTrack,
                                                        onPlayShuffled = playbackPort::playQueueShuffled
                                                    )
                                                }

                                                activePlaylist != null -> {
                                                    val playlistTracks = remember(tracks, playlists, activePlaylist.id) {
                                                        libraryPort.tracksForPlaylist(activePlaylist.id)
                                                    }
                                                    TrackListContent(
                                                        title = activePlaylist.name,
                                                        tracks = playlistTracks,
                                                        currentTrackUri = playbackState.currentTrack?.uri,
                                                        onBack = { selectedPlaylistId = null },
                                                        enableSort = false,
                                                        favoriteUris = favoriteUris,
                                                        playlists = playlists,
                                                        onPlayTrack = { track, queue, _, _ ->
                                                            playbackPort.playTrack(track, queue)
                                                        },
                                                        onPlayShuffled = playbackPort::playQueueShuffled,
                                                        onRemoveFromPlaylist = { uri ->
                                                            scope.launch {
                                                                libraryPort.removeTrackFromPlaylist(activePlaylist.id, uri)
                                                            }
                                                        },
                                                        onToggleFavorite = onToggleFavorite,
                                                        onPlayNext = playbackPort::enqueueNext,
                                                        onAddToQueue = playbackPort::addToQueue,
                                                        onOpenAlbum = onOpenAlbumByName,
                                                        emptyText = strings.playlistNoTracks
                                                    )
                                                }

                                                selectedDestination == ShioriNavDestination.HOME -> HomeContent(
                                                    recommendations = recommendations,
                                                    recentTracks = recentlyPlayed,
                                                    listenHistoryEnabled = settings.listenHistoryEnabled,
                                                    isScanning = isScanning,
                                                    hasTracks = tracks.isNotEmpty(),
                                                    onRefreshRecommendations = { recommendationSeed++ },
                                                    onPlayTrack = playbackPort::playTrack,
                                                    onOpenRecentlyPlayed = {
                                                        selectedDestination = ShioriNavDestination.RECENTLY_PLAYED
                                                    },
                                                    emptyState = emptyState
                                                )

                                                selectedDestination == ShioriNavDestination.ALL_SONGS -> TrackListContent(
                                                    title = strings.navSongs,
                                                    tracks = sortedSongs,
                                                    currentTrackUri = playbackState.currentTrack?.uri,
                                                    enableSort = true,
                                                    sortOrder = settings.songSortOrder,
                                                    sortDescending = settings.sortDescending,
                                                    onSelectSortOrder = { order ->
                                                        scope.launch {
                                                            settingsPort.update { it.copy(songSortOrder = order) }
                                                        }
                                                    },
                                                    onSelectSortDescending = { desc ->
                                                        scope.launch {
                                                            settingsPort.update { it.copy(sortDescending = desc) }
                                                        }
                                                    },
                                                    favoriteUris = favoriteUris,
                                                    playlists = playlists,
                                                    onPlayTrack = { track, queue, allTracks, fromSearch ->
                                                        val effective = if (fromSearch && settings.searchResultNotAsPlaylist) {
                                                            allTracks
                                                        } else {
                                                            queue
                                                        }
                                                        playbackPort.playTrack(track, effective)
                                                    },
                                                    onPlayShuffled = playbackPort::playQueueShuffled,
                                                    onToggleFavorite = onToggleFavorite,
                                                    onPlayNext = playbackPort::enqueueNext,
                                                    onAddToQueue = playbackPort::addToQueue,
                                                    onAddToPlaylist = onAddToPlaylist,
                                                    onOpenAlbum = onOpenAlbumByName,
                                                    emptyState = emptyState
                                                )

                                                selectedDestination == ShioriNavDestination.ALBUMS -> AlbumsContent(
                                                    albums = albums,
                                                    onAlbumClick = { selectedAlbum = it },
                                                    emptyState = emptyState
                                                )

                                                selectedDestination == ShioriNavDestination.ARTISTS -> ArtistsContent(
                                                    artists = artists,
                                                    onArtistClick = { selectedArtist = it },
                                                    emptyState = emptyState
                                                )

                                                selectedDestination == ShioriNavDestination.PLAYLISTS -> PlaylistsContent(
                                                    playlists = playlists,
                                                    favoriteCount = favoriteTracks.size,
                                                    onOpenFavorites = {
                                                        selectedDestination = ShioriNavDestination.FAVORITES
                                                    },
                                                    onOpenPlaylist = { selectedPlaylistId = it.id },
                                                    onCreatePlaylist = { name ->
                                                        scope.launch { libraryPort.createPlaylist(name) }
                                                    },
                                                    onRenamePlaylist = { id, name ->
                                                        scope.launch { libraryPort.renamePlaylist(id, name) }
                                                    },
                                                    onDeletePlaylist = { id ->
                                                        scope.launch { libraryPort.deletePlaylist(id) }
                                                    }
                                                )

                                                selectedDestination == ShioriNavDestination.FAVORITES -> TrackListContent(
                                                    title = strings.navFavorites,
                                                    tracks = favoriteTracks,
                                                    currentTrackUri = playbackState.currentTrack?.uri,
                                                    enableSort = true,
                                                    sortOrder = settings.songSortOrder,
                                                    sortDescending = settings.sortDescending,
                                                    onSelectSortOrder = { order ->
                                                        scope.launch {
                                                            settingsPort.update { it.copy(songSortOrder = order) }
                                                        }
                                                    },
                                                    onSelectSortDescending = { desc ->
                                                        scope.launch {
                                                            settingsPort.update { it.copy(sortDescending = desc) }
                                                        }
                                                    },
                                                    isFavoritesScreen = true,
                                                    favoriteUris = favoriteUris,
                                                    playlists = playlists,
                                                    onPlayTrack = { track, queue, _, _ ->
                                                        playbackPort.playTrack(track, queue)
                                                    },
                                                    onPlayShuffled = playbackPort::playQueueShuffled,
                                                    onToggleFavorite = onToggleFavorite,
                                                    onPlayNext = playbackPort::enqueueNext,
                                                    onAddToQueue = playbackPort::addToQueue,
                                                    onAddToPlaylist = onAddToPlaylist,
                                                    onOpenAlbum = onOpenAlbumByName,
                                                    emptyText = strings.favoritesEmpty
                                                )

                                                selectedDestination == ShioriNavDestination.RECENTLY_PLAYED -> TrackListContent(
                                                    title = strings.navRecentlyPlayed,
                                                    tracks = recentlyPlayed,
                                                    currentTrackUri = playbackState.currentTrack?.uri,
                                                    enableSort = false,
                                                    favoriteUris = favoriteUris,
                                                    playlists = playlists,
                                                    onPlayTrack = { track, queue, _, _ ->
                                                        playbackPort.playTrack(track, queue)
                                                    },
                                                    onPlayShuffled = playbackPort::playQueueShuffled,
                                                    onToggleFavorite = onToggleFavorite,
                                                    onPlayNext = playbackPort::enqueueNext,
                                                    onAddToQueue = playbackPort::addToQueue,
                                                    onAddToPlaylist = onAddToPlaylist,
                                                    onOpenAlbum = onOpenAlbumByName,
                                                    emptyText = strings.recentEmpty
                                                )

                                                selectedDestination == ShioriNavDestination.SETTINGS -> settingsContent()
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = nowPlayingExpanded && playbackState.currentTrack != null,
                            enter = slideInVertically(ShioriMotion.lyricalTween()) { it / 5 } +
                                fadeIn(ShioriMotion.lyricalTween(ShioriMotion.SHEET_DURATION_MS)),
                            exit = slideOutVertically(ShioriMotion.lyricalTween(420)) { it / 5 } +
                                fadeOut(ShioriMotion.lyricalTween(380))
                        ) {
                            LocalPositionNowPlayingOverlay(
                                playbackPort = playbackPort,
                                state = playbackState,
                                settings = settings,
                                favoriteUris = favoriteUris,
                                onToggleFavorite = onToggleFavorite,
                                onCollapse = { nowPlayingExpanded = false },
                                onUpdateSettings = { transform ->
                                    scope.launch { settingsPort.update(transform) }
                                },
                                showVolumeSlider = showVolumeSlider
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Isolates high-frequency `positionMs` (40ms ticks) inside the floating mini-player scope
 * so the sidebar and library lists never recompose on playback progress ticks.
 */
@Composable
private fun LocalPositionMiniPlayerBar(
    playbackPort: PlaybackPort,
    state: com.asahi.shiori.playback.SharedPlaybackState,
    onExpandNowPlaying: () -> Unit,
    showVolumeSlider: Boolean,
    modifier: Modifier = Modifier
) {
    val positionMs by playbackPort.positionMs.collectAsState()
    ShioriFloatingPlayerBar(
        state = state,
        positionMs = positionMs,
        onExpandNowPlaying = onExpandNowPlaying,
        onTogglePlayPause = playbackPort::togglePlayPause,
        onPrevious = playbackPort::seekToPrevious,
        onNext = playbackPort::seekToNext,
        onSeekTo = playbackPort::seekTo,
        onVolumeChange = playbackPort::setVolume,
        onToggleShuffle = playbackPort::toggleShuffle,
        onCycleRepeat = playbackPort::cycleRepeatMode,
        showVolumeSlider = showVolumeSlider,
        modifier = modifier
    )
}

/**
 * Isolates high-frequency `positionMs` inside the NowPlaying overlay scope.
 */
@Composable
private fun LocalPositionNowPlayingOverlay(
    playbackPort: PlaybackPort,
    state: com.asahi.shiori.playback.SharedPlaybackState,
    settings: com.asahi.shiori.domain.model.AppSettings,
    favoriteUris: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onCollapse: () -> Unit,
    onUpdateSettings: ((com.asahi.shiori.domain.model.AppSettings) -> com.asahi.shiori.domain.model.AppSettings) -> Unit,
    showVolumeSlider: Boolean
) {
    val positionMs by playbackPort.positionMs.collectAsState()
    val currentUri = state.currentTrack?.uri
    ShioriSharedNowPlayingView(
        state = state,
        positionMs = positionMs,
        settings = settings,
        isFavorite = currentUri != null && currentUri in favoriteUris,
        onToggleFavorite = {
            if (currentUri != null) onToggleFavorite(currentUri)
        },
        onCollapse = onCollapse,
        onTogglePlayPause = playbackPort::togglePlayPause,
        onPrevious = playbackPort::seekToPrevious,
        onNext = playbackPort::seekToNext,
        onSeekTo = playbackPort::seekTo,
        onVolumeChange = playbackPort::setVolume,
        onToggleShuffle = playbackPort::toggleShuffle,
        onCycleRepeat = playbackPort::cycleRepeatMode,
        onSkipToQueueIndex = playbackPort::skipToQueueIndex,
        onRemoveFromQueue = playbackPort::removeFromQueue,
        onToggleRuby = {
            onUpdateSettings { it.copy(lyricFuriganaEnabled = !it.lyricFuriganaEnabled) }
        },
        onToggleTranslation = {
            onUpdateSettings { it.copy(nowPlayingTranslation = !it.nowPlayingTranslation) }
        },
        onToggleVerticalCjk = {
            onUpdateSettings { it.copy(landscapeVerticalCjkEnabled = !it.landscapeVerticalCjkEnabled) }
        },
        showVolumeSlider = showVolumeSlider
    )
}

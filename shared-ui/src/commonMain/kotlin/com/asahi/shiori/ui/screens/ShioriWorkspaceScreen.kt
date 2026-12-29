package com.asahi.shiori.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.foundation.focusable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.LibraryAggregator
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.domain.port.LibraryPort
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.domain.port.SettingsPort
import com.asahi.shiori.ui.shell.ShioriAdaptiveShell
import com.asahi.shiori.ui.shell.ShioriNavDestination
import com.asahi.shiori.ui.shell.ShioriShellLabels
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.strings.ShioriLanguage
import com.asahi.shiori.ui.strings.resolveShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.ShioriMotion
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
    language: ShioriLanguage = ShioriLanguage.AUTO,
    errorBanner: String? = null,
    showVolumeSlider: Boolean = true,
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
    val playlists by libraryPort.playlists.collectAsState()
    val favoriteUris by libraryPort.favoriteUris.collectAsState()
    val recentlyPlayed by libraryPort.recentlyPlayed.collectAsState()
    val playbackState by playbackPort.state.collectAsState()
    val positionMs by playbackPort.positionMs.collectAsState()

    val strings = remember(language) { resolveShioriStrings(language) }
    val labels = remember(strings) { ShioriShellLabels.from(strings) }

    var selectedDestination by remember { mutableStateOf(ShioriNavDestination.HOME) }
    var selectedAlbum by remember { mutableStateOf<MediaAlbum?>(null) }
    var selectedArtist by remember { mutableStateOf<MediaArtist?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<Long?>(null) }
    var songsQuery by remember { mutableStateOf("") }
    var favoritesQuery by remember { mutableStateOf("") }
    var recentQuery by remember { mutableStateOf("") }
    var nowPlayingExpanded by remember { mutableStateOf(false) }
    val workspaceFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { workspaceFocus.requestFocus() }
    }

    val sortedAndFilteredSongs = remember(tracks, settings.songSortOrder, settings.sortDescending, songsQuery) {
        val sorted = LibraryAggregator.sortTracks(tracks, settings.songSortOrder, settings.sortDescending)
        if (songsQuery.isBlank()) sorted else LibraryAggregator.searchTracks(sorted, songsQuery)
    }

    val favoriteTracks = remember(tracks, favoriteUris, settings.songSortOrder, settings.sortDescending, favoritesQuery) {
        val favs = tracks.filter { it.uri in favoriteUris }
        val sorted = LibraryAggregator.sortTracks(favs, settings.songSortOrder, settings.sortDescending)
        if (favoritesQuery.isBlank()) sorted else LibraryAggregator.searchTracks(sorted, favoritesQuery)
    }

    val filteredRecent = remember(recentlyPlayed, recentQuery) {
        if (recentQuery.isBlank()) recentlyPlayed else LibraryAggregator.searchTracks(recentlyPlayed, recentQuery)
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
        CompositionLocalProvider(LocalShioriStrings provides strings) {
            BoxWithConstraints(modifier = modifier.fillMaxSize()) {
                val rootMetrics = remember(maxWidth, maxHeight) {
                    ShioriWindowMetrics(widthDp = maxWidth, heightDp = maxHeight)
                }
                CompositionLocalProvider(LocalWindowMetrics provides rootMetrics) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(androidx.compose.ui.graphics.Color.Black)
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
                                            playbackPort.seekTo((positionMs - 5_000L).coerceAtLeast(0L))
                                        }
                                        true
                                    } else {
                                        false
                                    }

                                    Key.DirectionRight -> if (playbackState.currentTrack != null) {
                                        if (event.isCtrlPressed || event.isAltPressed) {
                                            playbackPort.seekToNext()
                                        } else {
                                            playbackPort.seekTo(
                                                (positionMs + 5_000L).coerceAtMost(playbackState.durationMs.coerceAtLeast(0L))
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
                                shape = if (sheetExpandProgress > 0.002f) FlamingoRoundedCornerShape(layer1Corner) else RectangleShape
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
                                        .padding(horizontal = 24.dp, vertical = 16.dp)
                                )
                            }
                        ) {
                            val headerHPad = if (LocalWindowMetrics.current.widthDp >= 900.dp) 36.dp else 24.dp
                            val onOpenAlbumByName: (String) -> Unit = { albumName ->
                                albums.firstOrNull { it.name == albumName }?.let { found ->
                                    selectedArtist = null
                                    selectedPlaylistId = null
                                    selectedAlbum = found
                                }
                            }
                            Column(modifier = Modifier.fillMaxSize()) {
                                val inDetail = selectedAlbum != null || selectedArtist != null || activePlaylist != null
                                if (!inDetail) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = headerHPad, end = headerHPad, top = 28.dp, bottom = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = labels.titleFor(selectedDestination),
                                                fontSize = 35.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = (-0.6).sp,
                                                color = colors.onBackground
                                            )
                                            if (selectedDestination != ShioriNavDestination.SETTINGS && tracks.isNotEmpty()) {
                                                Text(
                                                    text = strings.tracksSummaryFormat(tracks.size, albums.size, artists.size),
                                                    fontSize = 13.5.sp,
                                                    color = colors.textSecondary
                                                )
                                            }
                                        }
                                        if (headerActions != null && selectedDestination != ShioriNavDestination.SETTINGS) {
                                            headerActions()
                                        }
                                    }
                                }

                                if (!errorBanner.isNullOrBlank()) {
                                    val errShape = remember { FlamingoRoundedCornerShape(12.dp) }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = headerHPad, vertical = 4.dp)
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
                                                favoriteUris = favoriteUris,
                                                playlists = playlists,
                                                onBack = { selectedAlbum = null },
                                                onPlayTrack = playbackPort::playTrack,
                                                onShuffleAlbum = playbackPort::playQueueShuffled,
                                                onToggleFavorite = onToggleFavorite,
                                                onPlayNext = playbackPort::enqueueNext,
                                                onAddToQueue = playbackPort::addToQueue,
                                                onAddToPlaylist = onAddToPlaylist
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
                                                favoriteUris = favoriteUris,
                                                playlists = playlists,
                                                onBack = { selectedArtist = null },
                                                onPlayTrack = playbackPort::playTrack,
                                                onShuffleArtist = playbackPort::playQueueShuffled,
                                                onToggleFavorite = onToggleFavorite,
                                                onPlayNext = playbackPort::enqueueNext,
                                                onAddToQueue = playbackPort::addToQueue,
                                                onAddToPlaylist = onAddToPlaylist,
                                                onOpenAlbumByName = onOpenAlbumByName
                                            )
                                        }

                                        activePlaylist != null -> {
                                            val playlistTracks = remember(tracks, playlists, activePlaylist.id) {
                                                libraryPort.tracksForPlaylist(activePlaylist.id)
                                            }
                                            SharedPlaylistDetailView(
                                                playlist = activePlaylist,
                                                tracks = playlistTracks,
                                                currentTrackUri = playbackState.currentTrack?.uri,
                                                favoriteUris = favoriteUris,
                                                onBack = { selectedPlaylistId = null },
                                                onPlayTrack = playbackPort::playTrack,
                                                onShufflePlaylist = playbackPort::playQueueShuffled,
                                                onToggleFavorite = onToggleFavorite,
                                                onPlayNext = playbackPort::enqueueNext,
                                                onAddToQueue = playbackPort::addToQueue,
                                                onOpenAlbumByName = onOpenAlbumByName,
                                                onRemoveTrack = { uri ->
                                                    scope.launch { libraryPort.removeTrackFromPlaylist(activePlaylist.id, uri) }
                                                }
                                            )
                                        }

                                        selectedDestination == ShioriNavDestination.HOME -> SharedHomeView(
                                            tracks = tracks,
                                            albums = albums,
                                            recentlyPlayed = recentlyPlayed,
                                            currentTrackUri = playbackState.currentTrack?.uri,
                                            onPlayTrack = playbackPort::playTrack,
                                            onOpenAlbum = { selectedAlbum = it },
                                            onOpenRecentlyPlayed = { selectedDestination = ShioriNavDestination.RECENTLY_PLAYED },
                                            onOpenAllAlbums = { selectedDestination = ShioriNavDestination.ALBUMS },
                                            emptyState = emptyState
                                        )

                                        selectedDestination == ShioriNavDestination.ALL_SONGS -> SharedSongsView(
                                            tracks = sortedAndFilteredSongs,
                                            searchQuery = songsQuery,
                                            onSearchQueryChange = { songsQuery = it },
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
                                            favoriteUris = favoriteUris,
                                            playlists = playlists,
                                            onPlayTrack = playbackPort::playTrack,
                                            onShuffleAll = playbackPort::playQueueShuffled,
                                            onToggleFavorite = onToggleFavorite,
                                            onPlayNext = playbackPort::enqueueNext,
                                            onAddToQueue = playbackPort::addToQueue,
                                            onAddToPlaylist = onAddToPlaylist,
                                            onOpenAlbumByName = onOpenAlbumByName,
                                            emptyState = emptyState
                                        )

                                        selectedDestination == ShioriNavDestination.ALBUMS -> SharedAlbumsGridView(
                                            albums = albums,
                                            onAlbumClick = { selectedAlbum = it },
                                            onQuickPlayAlbum = { album ->
                                                val albumTracks = LibraryAggregator.tracksForAlbum(tracks, album.name)
                                                albumTracks.firstOrNull()?.let { playbackPort.playTrack(it, albumTracks) }
                                            },
                                            emptyState = emptyState
                                        )

                                        selectedDestination == ShioriNavDestination.ARTISTS -> SharedArtistsGridView(
                                            artists = artists,
                                            onArtistClick = { selectedArtist = it },
                                            emptyState = emptyState
                                        )

                                        selectedDestination == ShioriNavDestination.PLAYLISTS -> SharedPlaylistsView(
                                            playlists = playlists,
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

                                        selectedDestination == ShioriNavDestination.FAVORITES -> SharedSongsView(
                                            tracks = favoriteTracks,
                                            searchQuery = favoritesQuery,
                                            onSearchQueryChange = { favoritesQuery = it },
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
                                            favoriteUris = favoriteUris,
                                            playlists = playlists,
                                            onPlayTrack = playbackPort::playTrack,
                                            onShuffleAll = playbackPort::playQueueShuffled,
                                            onToggleFavorite = onToggleFavorite,
                                            onPlayNext = playbackPort::enqueueNext,
                                            onAddToQueue = playbackPort::addToQueue,
                                            onAddToPlaylist = onAddToPlaylist,
                                            onOpenAlbumByName = onOpenAlbumByName,
                                            emptyState = {
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = strings.favoritesEmpty,
                                                        fontSize = 15.sp,
                                                        color = colors.textSecondary
                                                    )
                                                }
                                            }
                                        )

                                        selectedDestination == ShioriNavDestination.RECENTLY_PLAYED -> SharedSongsView(
                                            tracks = filteredRecent,
                                            searchQuery = recentQuery,
                                            onSearchQueryChange = { recentQuery = it },
                                            sortOrder = settings.songSortOrder,
                                            sortDescending = settings.sortDescending,
                                            onSelectSort = {},
                                            showSortBar = false,
                                            currentTrackUri = playbackState.currentTrack?.uri,
                                            favoriteUris = favoriteUris,
                                            playlists = playlists,
                                            onPlayTrack = playbackPort::playTrack,
                                            onShuffleAll = playbackPort::playQueueShuffled,
                                            onToggleFavorite = onToggleFavorite,
                                            onPlayNext = playbackPort::enqueueNext,
                                            onAddToQueue = playbackPort::addToQueue,
                                            onAddToPlaylist = onAddToPlaylist,
                                            onOpenAlbumByName = onOpenAlbumByName,
                                            emptyState = {
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = strings.recentEmpty,
                                                        fontSize = 15.sp,
                                                        color = colors.textSecondary
                                                    )
                                                }
                                            }
                                        )

                                        selectedDestination == ShioriNavDestination.SETTINGS -> settingsContent()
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
                            val currentUri = playbackState.currentTrack?.uri
                            ShioriSharedNowPlayingView(
                                state = playbackState,
                                positionMs = positionMs,
                                settings = settings,
                                isFavorite = currentUri != null && currentUri in favoriteUris,
                                onToggleFavorite = {
                                    if (currentUri != null) onToggleFavorite(currentUri)
                                },
                                onCollapse = { nowPlayingExpanded = false },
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
}

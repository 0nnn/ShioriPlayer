package com.asahi.shiori.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.LibraryAggregator
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.domain.port.LibraryPort
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.domain.port.SettingsPort
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.ui.components.LocalBottomBarInset
import com.asahi.shiori.ui.components.LocalShioriPlatformHost
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.effects.SharedFloatingLightBackground
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.home.HomeContent
import com.asahi.shiori.ui.library.AlbumDetailContent
import com.asahi.shiori.ui.library.AlbumsContent
import com.asahi.shiori.ui.library.ArtistDetailContent
import com.asahi.shiori.ui.library.ArtistsContent
import com.asahi.shiori.ui.library.PlaylistsContent
import com.asahi.shiori.ui.library.TrackListContent
import com.asahi.shiori.ui.lyrics.lyricStyle
import com.asahi.shiori.ui.nowplaying.AudioOutputPickerPopover
import com.asahi.shiori.ui.nowplaying.MoreMenuPage
import com.asahi.shiori.ui.nowplaying.NowPlayingLandscapeLayout
import com.asahi.shiori.ui.nowplaying.NowPlayingMoreSheetContent
import com.asahi.shiori.ui.nowplaying.NowPlayingPage
import com.asahi.shiori.ui.nowplaying.OutputButtonClickAction
import com.asahi.shiori.ui.nowplaying.resolveConfirmedActiveOutputName
import com.asahi.shiori.ui.nowplaying.resolveOutputButtonClickAction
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

private sealed interface WorkspacePaneRoute {
    val isDetail: Boolean

    data class Tab(val destination: ShioriNavDestination) : WorkspacePaneRoute {
        override val isDetail: Boolean get() = false
    }

    data class AlbumDetail(val albumName: String) : WorkspacePaneRoute {
        override val isDetail: Boolean get() = true
    }

    data class ArtistDetail(val artistName: String) : WorkspacePaneRoute {
        override val isDetail: Boolean get() = true
    }

    data class PlaylistDetail(val playlistId: Long) : WorkspacePaneRoute {
        override val isDetail: Boolean get() = true
    }
}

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
    onDismissErrorBanner: (() -> Unit)? = null,
    onRefreshAudioOutputs: () -> Unit = {},
    showVolumeSlider: Boolean = true,
    emptyState: @Composable () -> Unit = {},
    settingsContent: @Composable () -> Unit = {},
    shortcutController: WorkspaceShortcutController = remember { WorkspaceShortcutController() },
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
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
    var hasSubtreeFocus by remember { mutableStateOf(false) }

    DisposableEffect(shortcutController, workspaceFocus) {
        shortcutController.bindWorkspaceFocus(workspaceFocus)
        onDispose {
            shortcutController.bindWorkspaceFocus(null)
        }
    }

    LaunchedEffect(hasSubtreeFocus, shortcutController.isModalOpen) {
        if (!hasSubtreeFocus && !shortcutController.isModalOpen) {
            shortcutController.requestWorkspaceFocus()
        }
    }

    val sortedSongs = remember(tracks, settings.songSortOrder, settings.sortDescending) {
        LibraryAggregator.sortTracks(tracks, settings.songSortOrder, settings.sortDescending)
    }

    val favoriteTracks = remember(tracks, favoriteUris, settings.songSortOrder, settings.sortDescending) {
        val favs = tracks.filter { it.uri in favoriteUris }
        LibraryAggregator.sortTracks(favs, settings.songSortOrder, settings.sortDescending)
    }

    val recommendations = remember(tracks, recommendationSeed) {
        com.asahi.shiori.ui.home.HomeRecommendations.pick(tracks, seed = recommendationSeed, limit = 10)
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
            LocalBottomBarInset provides bottomBarInset,
            LocalWorkspaceShortcutController provides shortcutController
        ) {
            BoxWithConstraints(modifier = modifier.fillMaxSize()) {
                val rootMetrics = remember(maxWidth, maxHeight) {
                    ShioriWindowMetrics(widthDp = maxWidth, heightDp = maxHeight)
                }
                val platformHost = LocalShioriPlatformHost.current
                CompositionLocalProvider(LocalWindowMetrics provides rootMetrics) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .onFocusChanged { hasSubtreeFocus = it.hasFocus }
                            .focusRequester(workspaceFocus)
                            .focusable()
                            .onKeyEvent { event ->
                                val action = resolveWorkspaceKeyAction(
                                    key = event.key,
                                    type = event.type,
                                    isCtrlPressed = event.isCtrlPressed,
                                    isAltPressed = event.isAltPressed,
                                    isMetaPressed = event.isMetaPressed,
                                    isTextInputFocused = shortcutController.isTextInputFocused,
                                    isImeComposing = shortcutController.isImeComposing,
                                    isModalOpen = shortcutController.isModalOpen,
                                    supportsFullscreenToggle = platformHost.supportsFullscreenToggle,
                                    isFullscreen = platformHost.isFullscreen,
                                    nowPlayingExpanded = nowPlayingExpanded,
                                    hasActiveDetail = selectedAlbum != null || selectedArtist != null || selectedPlaylistId != null,
                                    hasCurrentTrack = playbackState.currentTrack != null
                                )
                                when (action) {
                                    WorkspaceKeyAction.NONE -> false
                                    WorkspaceKeyAction.TOGGLE_FULLSCREEN -> {
                                        platformHost.onToggleFullscreen()
                                        true
                                    }
                                    WorkspaceKeyAction.EXIT_FULLSCREEN -> {
                                        platformHost.onToggleFullscreen()
                                        true
                                    }
                                    WorkspaceKeyAction.BLUR_TEXT_INPUT -> {
                                        if (!shortcutController.requestWorkspaceFocus()) {
                                            focusManager.clearFocus()
                                        }
                                        true
                                    }
                                    WorkspaceKeyAction.COLLAPSE_NOW_PLAYING -> {
                                        nowPlayingExpanded = false
                                        true
                                    }
                                    WorkspaceKeyAction.POP_DETAIL_OR_SUBPAGE -> {
                                        when {
                                            selectedAlbum != null -> selectedAlbum = null
                                            selectedArtist != null -> selectedArtist = null
                                            selectedPlaylistId != null -> selectedPlaylistId = null
                                        }
                                        true
                                    }
                                    WorkspaceKeyAction.TOGGLE_PLAY_PAUSE -> {
                                        playbackPort.togglePlayPause()
                                        true
                                    }
                                    WorkspaceKeyAction.SEEK_BACKWARD_5S -> {
                                        val curPos = playbackPort.positionMs.value
                                        playbackPort.seekTo((curPos - 5_000L).coerceAtLeast(0L))
                                        true
                                    }
                                    WorkspaceKeyAction.SEEK_FORWARD_5S -> {
                                        val curPos = playbackPort.positionMs.value
                                        playbackPort.seekTo(
                                            (curPos + 5_000L).coerceAtMost(playbackState.durationMs.coerceAtLeast(0L))
                                        )
                                        true
                                    }
                                    WorkspaceKeyAction.SEEK_PREVIOUS_TRACK -> {
                                        playbackPort.seekToPrevious()
                                        true
                                    }
                                    WorkspaceKeyAction.SEEK_NEXT_TRACK -> {
                                        playbackPort.seekToNext()
                                        true
                                    }
                                    WorkspaceKeyAction.TOGGLE_NOW_PLAYING_EXPANDED -> {
                                        nowPlayingExpanded = !nowPlayingExpanded
                                        true
                                    }
                                    WorkspaceKeyAction.OPEN_ALL_SONGS_SEARCH -> {
                                        nowPlayingExpanded = false
                                        selectedAlbum = null
                                        selectedArtist = null
                                        selectedPlaylistId = null
                                        selectedDestination = ShioriNavDestination.ALL_SONGS
                                        true
                                    }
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
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = playbackState.currentTrack != null,
                                    enter = slideInVertically(
                                        animationSpec = ShioriMotion.lyricalTween(ShioriMotion.NAV_DURATION_MS)
                                    ) { it / 2 } + fadeIn(ShioriMotion.lyricalTween(400)),
                                    exit = slideOutVertically(
                                        animationSpec = ShioriMotion.lyricalTween(380)
                                    ) { it / 2 } + fadeOut(ShioriMotion.lyricalTween(320)),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 24.dp, vertical = 16.dp)
                                ) {
                                    LocalPositionMiniPlayerBar(
                                        playbackPort = playbackPort,
                                        state = playbackState,
                                        onExpandNowPlaying = { nowPlayingExpanded = true },
                                        showVolumeSlider = showVolumeSlider
                                    )
                                }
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
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 20.dp, vertical = 6.dp)
                                                    .clip(errShape)
                                                    .background(colors.primary.copy(alpha = 0.14f))
                                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text(
                                                    text = errorBanner,
                                                    color = colors.primary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (onDismissErrorBanner != null) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(24.dp)
                                                            .clip(FlamingoRoundedCornerShape(6.dp))
                                                            .clickable(role = Role.Button, onClick = onDismissErrorBanner),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = ShioriIcons.Close,
                                                            contentDescription = strings.outputDismissNotice,
                                                            tint = colors.primary,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        val activeRoute: WorkspacePaneRoute = when {
                                            selectedAlbum != null -> WorkspacePaneRoute.AlbumDetail(selectedAlbum!!.name)
                                            selectedArtist != null -> WorkspacePaneRoute.ArtistDetail(selectedArtist!!.name)
                                            activePlaylist != null -> WorkspacePaneRoute.PlaylistDetail(activePlaylist.id)
                                            else -> WorkspacePaneRoute.Tab(selectedDestination)
                                        }

                                        AnimatedContent(
                                            targetState = activeRoute,
                                            transitionSpec = {
                                                when {
                                                    !initialState.isDetail && targetState.isDetail -> {
                                                        // Detail push: glide gently in from right while parent recedes subtly left
                                                        (slideInHorizontally(ShioriMotion.lyricalTween(440)) { it / 14 } +
                                                            fadeIn(ShioriMotion.lyricalTween(380))) togetherWith
                                                            (slideOutHorizontally(ShioriMotion.lyricalTween(380)) { -it / 24 } +
                                                                fadeOut(ShioriMotion.lyricalTween(260)))
                                                    }
                                                    initialState.isDetail && !targetState.isDetail -> {
                                                        // Detail pop: reverse spatial vector cleanly back to right
                                                        (slideInHorizontally(ShioriMotion.lyricalTween(420)) { -it / 24 } +
                                                            fadeIn(ShioriMotion.lyricalTween(360))) togetherWith
                                                            (slideOutHorizontally(ShioriMotion.lyricalTween(400)) { it / 14 } +
                                                                fadeOut(ShioriMotion.lyricalTween(260)))
                                                    }
                                                    else -> {
                                                        // Top-level tab switch: calm lyrical cross-dissolve + gentle depth float
                                                        (fadeIn(ShioriMotion.lyricalTween(380)) +
                                                            scaleIn(
                                                                initialScale = 0.988f,
                                                                animationSpec = ShioriMotion.lyricalTween(420)
                                                            )) togetherWith fadeOut(ShioriMotion.lyricalTween(240))
                                                    }
                                                }
                                            },
                                            label = "shiori_workspace_route",
                                            modifier = Modifier.weight(1f).fillMaxWidth()
                                        ) { route ->
                                            when (route) {
                                                is WorkspacePaneRoute.AlbumDetail -> {
                                                    val albumTracks = remember(tracks, route.albumName) {
                                                        LibraryAggregator.tracksForAlbum(tracks, route.albumName)
                                                    }
                                                    AlbumDetailContent(
                                                        albumName = route.albumName,
                                                        tracks = albumTracks,
                                                        currentTrackUri = playbackState.currentTrack?.uri,
                                                        onBack = { selectedAlbum = null },
                                                        onPlayTrack = playbackPort::playTrack,
                                                        onPlayShuffled = playbackPort::playQueueShuffled,
                                                        onOpenArtist = onOpenArtistByName
                                                    )
                                                }

                                                is WorkspacePaneRoute.ArtistDetail -> {
                                                    val artistTracks = remember(tracks, route.artistName) {
                                                        LibraryAggregator.tracksForArtist(tracks, route.artistName)
                                                    }
                                                    ArtistDetailContent(
                                                        artistName = route.artistName,
                                                        tracks = artistTracks,
                                                        currentTrackUri = playbackState.currentTrack?.uri,
                                                        onBack = { selectedArtist = null },
                                                        onPlayTrack = playbackPort::playTrack,
                                                        onPlayShuffled = playbackPort::playQueueShuffled
                                                    )
                                                }

                                                is WorkspacePaneRoute.PlaylistDetail -> {
                                                    val targetPlaylist = playlists.firstOrNull { it.id == route.playlistId }
                                                    val playlistTracks = remember(tracks, playlists, route.playlistId) {
                                                        libraryPort.tracksForPlaylist(route.playlistId)
                                                    }
                                                    TrackListContent(
                                                        title = targetPlaylist?.name ?: strings.navPlaylists,
                                                        tracks = playlistTracks,
                                                        currentTrackUri = playbackState.currentTrack?.uri,
                                                        onBack = { selectedPlaylistId = null },
                                                        enableSort = false,
                                                        favoriteUris = favoriteUris,
                                                        playlists = playlists,
                                                        onPlayTrack = { track, queue, allTracks, fromSearch ->
                                                            playbackPort.playTrack(
                                                                track,
                                                                com.asahi.shiori.playback.resolvePlaybackQueueForSelection(
                                                                    selectedTrack = track,
                                                                    visibleQueue = queue,
                                                                    allTracks = allTracks,
                                                                    fromSearch = fromSearch,
                                                                    searchResultNotAsPlaylist = settings.searchResultNotAsPlaylist
                                                                )
                                                            )
                                                        },
                                                        onPlayShuffled = playbackPort::playQueueShuffled,
                                                        onRemoveFromPlaylist = { uri ->
                                                            scope.launch {
                                                                libraryPort.removeTrackFromPlaylist(route.playlistId, uri)
                                                            }
                                                        },
                                                        onToggleFavorite = onToggleFavorite,
                                                        onPlayNext = playbackPort::enqueueNext,
                                                        onAddToQueue = playbackPort::addToQueue,
                                                        onOpenAlbum = onOpenAlbumByName,
                                                        emptyText = strings.playlistNoTracks
                                                    )
                                                }

                                                is WorkspacePaneRoute.Tab -> when (route.destination) {
                                                    ShioriNavDestination.HOME -> HomeContent(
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

                                                    ShioriNavDestination.ALL_SONGS -> TrackListContent(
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
                                                            playbackPort.playTrack(
                                                                track,
                                                                com.asahi.shiori.playback.resolvePlaybackQueueForSelection(
                                                                    selectedTrack = track,
                                                                    visibleQueue = queue,
                                                                    allTracks = allTracks,
                                                                    fromSearch = fromSearch,
                                                                    searchResultNotAsPlaylist = settings.searchResultNotAsPlaylist
                                                                )
                                                            )
                                                        },
                                                        onPlayShuffled = playbackPort::playQueueShuffled,
                                                        onToggleFavorite = onToggleFavorite,
                                                        onPlayNext = playbackPort::enqueueNext,
                                                        onAddToQueue = playbackPort::addToQueue,
                                                        onAddToPlaylist = onAddToPlaylist,
                                                        onOpenAlbum = onOpenAlbumByName,
                                                        emptyState = emptyState
                                                    )

                                                    ShioriNavDestination.ALBUMS -> AlbumsContent(
                                                        albums = albums,
                                                        onAlbumClick = { selectedAlbum = it },
                                                        emptyState = emptyState
                                                    )

                                                    ShioriNavDestination.ARTISTS -> ArtistsContent(
                                                        artists = artists,
                                                        onArtistClick = { selectedArtist = it },
                                                        emptyState = emptyState
                                                    )

                                                    ShioriNavDestination.PLAYLISTS -> PlaylistsContent(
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

                                                    ShioriNavDestination.FAVORITES -> TrackListContent(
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
                                                        onPlayTrack = { track, queue, allTracks, fromSearch ->
                                                            playbackPort.playTrack(
                                                                track,
                                                                com.asahi.shiori.playback.resolvePlaybackQueueForSelection(
                                                                    selectedTrack = track,
                                                                    visibleQueue = queue,
                                                                    allTracks = allTracks,
                                                                    fromSearch = fromSearch,
                                                                    searchResultNotAsPlaylist = settings.searchResultNotAsPlaylist
                                                                )
                                                            )
                                                        },
                                                        onPlayShuffled = playbackPort::playQueueShuffled,
                                                        onToggleFavorite = onToggleFavorite,
                                                        onPlayNext = playbackPort::enqueueNext,
                                                        onAddToQueue = playbackPort::addToQueue,
                                                        onAddToPlaylist = onAddToPlaylist,
                                                        onOpenAlbum = onOpenAlbumByName,
                                                        emptyText = strings.favoritesEmpty
                                                    )

                                                    ShioriNavDestination.RECENTLY_PLAYED -> TrackListContent(
                                                        title = strings.navRecentlyPlayed,
                                                        tracks = recentlyPlayed,
                                                        currentTrackUri = playbackState.currentTrack?.uri,
                                                        enableSort = false,
                                                        favoriteUris = favoriteUris,
                                                        playlists = playlists,
                                                        onPlayTrack = { track, queue, allTracks, fromSearch ->
                                                            playbackPort.playTrack(
                                                                track,
                                                                com.asahi.shiori.playback.resolvePlaybackQueueForSelection(
                                                                    selectedTrack = track,
                                                                    visibleQueue = queue,
                                                                    allTracks = allTracks,
                                                                    fromSearch = fromSearch,
                                                                    searchResultNotAsPlaylist = settings.searchResultNotAsPlaylist
                                                                )
                                                            )
                                                        },
                                                        onPlayShuffled = playbackPort::playQueueShuffled,
                                                        onToggleFavorite = onToggleFavorite,
                                                        onPlayNext = playbackPort::enqueueNext,
                                                        onAddToQueue = playbackPort::addToQueue,
                                                        onAddToPlaylist = onAddToPlaylist,
                                                        onOpenAlbum = onOpenAlbumByName,
                                                        emptyText = strings.recentEmpty
                                                    )

                                                    ShioriNavDestination.SETTINGS -> settingsContent()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = nowPlayingExpanded && playbackState.currentTrack != null,
                            enter = slideInVertically(ShioriMotion.lyricalTween(560)) { it / 4 } +
                                fadeIn(ShioriMotion.lyricalTween(500)),
                            exit = slideOutVertically(ShioriMotion.lyricalTween(480)) { it / 4 } +
                                fadeOut(ShioriMotion.lyricalTween(420))
                        ) {
                            LocalPositionNowPlayingOverlay(
                                playbackPort = playbackPort,
                                state = playbackState,
                                settings = settings,
                                playlists = playlists,
                                favoriteUris = favoriteUris,
                                errorBanner = errorBanner,
                                onDismissErrorBanner = onDismissErrorBanner,
                                onRefreshAudioOutputs = onRefreshAudioOutputs,
                                onToggleFavorite = onToggleFavorite,
                                onAddToPlaylist = onAddToPlaylist,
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
 * Isolates high-frequency `positionMs` inside the single-source NowPlaying stage
 * ([SharedFloatingLightBackground] + [NowPlayingLandscapeLayout] + [NowPlayingMoreSheetContent]).
 */
@Composable
private fun LocalPositionNowPlayingOverlay(
    playbackPort: PlaybackPort,
    state: com.asahi.shiori.playback.SharedPlaybackState,
    settings: com.asahi.shiori.domain.model.AppSettings,
    playlists: List<MediaPlaylist>,
    favoriteUris: Set<String>,
    errorBanner: String?,
    onDismissErrorBanner: (() -> Unit)?,
    onRefreshAudioOutputs: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onAddToPlaylist: (Long, String) -> Unit,
    onCollapse: () -> Unit,
    onUpdateSettings: ((com.asahi.shiori.domain.model.AppSettings) -> com.asahi.shiori.domain.model.AppSettings) -> Unit,
    showVolumeSlider: Boolean
) {
    val currentTrack = state.currentTrack ?: return
    val positionMs by playbackPort.positionMs.collectAsState()
    val sleepTimerState by playbackPort.sleepTimerState.collectAsState()
    val audioOutput by playbackPort.audioOutput.collectAsState()
    val strings = LocalShioriStrings.current
    val confirmedActiveOutputName = remember(audioOutput) {
        resolveConfirmedActiveOutputName(audioOutput)
    }

    var currentPage by remember(settings.fullScreenStaticCover) {
        mutableStateOf(if (settings.fullScreenStaticCover) NowPlayingPage.ALBUM else NowPlayingPage.LYRIC)
    }
    var showMoreSheet by remember { mutableStateOf(false) }
    var moreMenuPage by remember { mutableStateOf(MoreMenuPage.Main) }
    var showOutputPopover by remember { mutableStateOf(false) }

    val useVerticalCjk = remember(settings.landscapeVerticalCjkEnabled, state.lyrics) {
        settings.landscapeVerticalCjkEnabled && VerticalLyricHelper.isCjkVerticalEligible(state.lyrics)
    }
    val lyricStyleConfig = remember(
        settings.lyricFontSizeSp,
        settings.lyricWeight,
        settings.lyricLineBalance,
        settings.lyricFuriganaEnabled,
        settings.nowPlayingTranslation,
        settings.lyricBlurEffect
    ) {
        settings.lyricStyle()
    }
    val effectiveSettings = remember(settings, showVolumeSlider) {
        if (showVolumeSlider) settings else settings.copy(nowPlayingShowVolumeBar = false)
    }
    val effectiveLyricOffsetMs = settings.effectiveLyricOffsetMs(currentTrack.uri)

    Box(modifier = Modifier.fillMaxSize()) {
        SharedFloatingLightBackground(
            artworkUri = currentTrack.artworkUri,
            isPlaying = state.isPlaying,
            isVisible = true,
            driftEnabled = settings.nowPlayingBackgroundEffect && currentPage != NowPlayingPage.ALBUM,
            modifier = Modifier.fillMaxSize()
        )

        NowPlayingLandscapeLayout(
            track = currentTrack,
            currentPage = currentPage,
            isPlaying = state.isPlaying,
            isVisible = true,
            isFavorite = currentTrack.uri in favoriteUris,
            positionMs = positionMs,
            durationMs = state.durationMs,
            positionProvider = { playbackPort.positionMs.value },
            activeLyricIndex = state.activeLyricIndex,
            lyrics = state.lyrics,
            lyricStyleConfig = lyricStyleConfig,
            audioQuality = state.audioQuality,
            settings = effectiveSettings,
            queue = state.queue,
            playOrderIndices = state.playOrderIndices,
            currentIndex = state.currentIndex,
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = state.repeatMode,
            volumeFraction = state.volume,
            activeOutputDevice = confirmedActiveOutputName,
            onDismiss = onCollapse,
            onToggleFavorite = { onToggleFavorite(currentTrack.uri) },
            onMoreClick = {
                showOutputPopover = false
                showMoreSheet = true
            },
            onSeek = playbackPort::seekTo,
            onPrevious = playbackPort::seekToPrevious,
            onTogglePlayPause = playbackPort::togglePlayPause,
            onNext = playbackPort::seekToNext,
            onToggleTranslation = {
                onUpdateSettings { it.copy(nowPlayingTranslation = !it.nowPlayingTranslation) }
            },
            onToggleFurigana = {
                onUpdateSettings { it.copy(lyricFuriganaEnabled = !it.lyricFuriganaEnabled) }
            },
            onVolumeChange = playbackPort::setVolume,
            onOpenOutputSwitcher = {
                showMoreSheet = false
                when (resolveOutputButtonClickAction(audioOutput.selection)) {
                    OutputButtonClickAction.OPEN_SYSTEM_PICKER -> {
                        showOutputPopover = false
                        playbackPort.openOutputPicker()
                    }
                    OutputButtonClickAction.TOGGLE_POPOVER -> {
                        showOutputPopover = !showOutputPopover
                    }
                }
            },
            onToggleLyricPage = {
                currentPage = if (settings.fullScreenStaticCover && currentPage == NowPlayingPage.LYRIC) {
                    NowPlayingPage.ALBUM
                } else NowPlayingPage.LYRIC
            },
            onToggleQueuePage = {
                currentPage = if (currentPage == NowPlayingPage.QUEUE) {
                    NowPlayingPage.LYRIC
                } else {
                    NowPlayingPage.QUEUE
                }
            },
            onToggleShuffle = playbackPort::toggleShuffle,
            onCycleRepeat = playbackPort::cycleRepeatMode,
            onSelectQueueIndex = playbackPort::skipToQueueIndex,
            useAlbumShowcase = currentPage == NowPlayingPage.ALBUM,
            useVerticalCjk = useVerticalCjk,
            showVocalSeparation = false,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.fillMaxSize()
        )

        // Observable error / output-disconnect notice visible in NowPlaying even when output popover is closed.
        AnimatedVisibility(
            visible = !errorBanner.isNullOrBlank() && !showOutputPopover,
            enter = fadeIn(ShioriMotion.lyricalTween(180)),
            exit = fadeOut(ShioriMotion.lyricalTween(160)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp, start = 24.dp, end = 24.dp)
        ) {
            val noticeShape = remember { FlamingoRoundedCornerShape(14.dp) }
            Row(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .shadow(14.dp, noticeShape, spotColor = Color.Black.copy(alpha = 0.45f))
                    .clip(noticeShape)
                    .background(Color(0xE62A1B1E), noticeShape)
                    .hairlineBorder(noticeShape, color = Color(0x55FF8A8A))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = ShioriIcons.Devices,
                    contentDescription = null,
                    tint = Color(0xFFFFB4B4),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = errorBanner.orEmpty(),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.94f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (onDismissErrorBanner != null) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(FlamingoRoundedCornerShape(6.dp))
                            .clickable(role = Role.Button, onClick = onDismissErrorBanner),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = ShioriIcons.Close,
                            contentDescription = strings.outputDismissNotice,
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        AudioOutputPickerPopover(
            visible = showOutputPopover,
            audioOutput = audioOutput,
            playbackPort = playbackPort,
            onRefreshOutputs = onRefreshAudioOutputs,
            onDismiss = { showOutputPopover = false },
            externalNotice = errorBanner
        )

        NowPlayingMoreSheetContent(
            visible = showMoreSheet,
            isTopAnchor = false,
            track = currentTrack,
            isFavorite = currentTrack.uri in favoriteUris,
            playlists = playlists,
            lyricTimeOffsetMs = effectiveLyricOffsetMs,
            sleepTimerState = sleepTimerState,
            currentPage = moreMenuPage,
            onPageChange = { moreMenuPage = it },
            onToggleFavorite = { onToggleFavorite(currentTrack.uri) },
            onAddToPlaylist = { playlistId ->
                onAddToPlaylist(playlistId, currentTrack.uri)
            },
            onAdjustLyricOffset = { delta ->
                onUpdateSettings { prev ->
                    val nextOffset = (prev.effectiveLyricOffsetMs(currentTrack.uri) + delta)
                        .coerceIn(-10_000, 10_000)
                    val nextMap = prev.trackLyricOffsets.toMutableMap()
                    if (nextOffset == 0) nextMap.remove(currentTrack.uri) else nextMap[currentTrack.uri] = nextOffset
                    prev.copy(trackLyricOffsets = nextMap)
                }
            },
            onResetLyricOffset = {
                onUpdateSettings { prev ->
                    val nextMap = prev.trackLyricOffsets.toMutableMap()
                    nextMap.remove(currentTrack.uri)
                    prev.copy(trackLyricOffsets = nextMap)
                }
            },
            onStartSleepTimer = playbackPort::startSleepTimer,
            onCancelSleepTimer = playbackPort::cancelSleepTimer,
            onLoadTagDetails = { playbackPort.loadTrackTagDetails(currentTrack) },
            onDismiss = { showMoreSheet = false }
        )
    }
}

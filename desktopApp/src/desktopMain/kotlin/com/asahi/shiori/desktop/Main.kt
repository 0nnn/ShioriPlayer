package com.asahi.shiori.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopPlaybackController
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.domain.LibraryAggregator
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.playback.RepeatMode
import com.asahi.shiori.playback.SharedPlaybackState
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.shell.ShioriAdaptiveShell
import com.asahi.shiori.ui.shell.ShioriNavDestination
import com.asahi.shiori.ui.shell.ShioriShellLabels
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.awt.Dimension
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

fun main() = application {
    val appScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val settingsStore = remember { DesktopSettingsStore() }
    val scanner = remember { DesktopAudioScanner() }
    val libraryRepo = remember { DesktopLibraryRepository(settingsStore, scanner, appScope) }
    val audioEngine = remember { DesktopAudioEngine() }
    val playbackController = remember {
        DesktopPlaybackController(audioEngine, scanner, libraryRepo, settingsStore, appScope)
    }

    DisposableEffect(Unit) {
        onDispose {
            playbackController.close()
            appScope.cancel()
        }
    }

    val windowState = rememberWindowState(
        size = DpSize(1240.dp, 820.dp),
        position = WindowPosition(Alignment.Center)
    )

    Window(
        onCloseRequest = {
            playbackController.close()
            appScope.cancel()
            exitApplication()
        },
        state = windowState,
        title = "Shiori"
    ) {
        window.minimumSize = Dimension(680, 540)
        ShioriDesktopApp(
            settingsStore = settingsStore,
            libraryRepo = libraryRepo,
            playbackController = playbackController
        )
    }
}

@Composable
fun ShioriDesktopApp(
    settingsStore: DesktopSettingsStore,
    libraryRepo: DesktopLibraryRepository,
    playbackController: DesktopPlaybackController
) {
    val scope = rememberCoroutineScope()
    val settings by settingsStore.settings.collectAsState()
    val persistedConfig by settingsStore.config.collectAsState()
    val tracks by libraryRepo.tracks.collectAsState()
    val albums by libraryRepo.albums.collectAsState()
    val artists by libraryRepo.artists.collectAsState()
    val recentlyPlayed by libraryRepo.recentlyPlayed.collectAsState()
    val isScanning by libraryRepo.isScanning.collectAsState()
    val playbackState by playbackController.state.collectAsState()
    val positionMs by playbackController.positionMs.collectAsState()
    val lastError by playbackController.lastError.collectAsState()

    var selectedDestination by remember { mutableStateOf(ShioriNavDestination.HOME) }
    var searchQuery by remember { mutableStateOf("") }
    val labels = remember { ShioriShellLabels() }
    val hostSubtitle = remember {
        "${System.getProperty("os.name")} · ${System.getProperty("os.arch")}"
    }

    LaunchedEffect(Unit) {
        libraryRepo.refreshLibrary()
    }

    val displayedTracks = remember(tracks, settings.songSortOrder, settings.sortDescending, searchQuery) {
        val sorted = LibraryAggregator.sortTracks(tracks, settings.songSortOrder, settings.sortDescending)
        if (searchQuery.isBlank()) sorted else LibraryAggregator.searchTracks(sorted, searchQuery)
    }

    val pickFolderAction: () -> Unit = {
        pickDirectoryAsync { chosen ->
            if (chosen != null) {
                scope.launch { libraryRepo.addMusicFolder(chosen) }
            }
        }
    }

    FlamingoTheme(themeMode = settings.themeMode) {
        val colors = FlamingoTheme.colors
        ShioriAdaptiveShell(
            selectedDestination = selectedDestination,
            onSelectDestination = { selectedDestination = it },
            subtitle = hostSubtitle,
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
                                settingsStore.update {
                                    it.copy(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
                                }
                            }
                        }
                    )
                }
            },
            floatingBottomBar = {
                DesktopMiniPlayerBar(
                    state = playbackState,
                    positionMs = positionMs,
                    onTogglePlayPause = playbackController::togglePlayPause,
                    onPrevious = playbackController::seekToPrevious,
                    onNext = playbackController::seekToNext,
                    onSeekTo = playbackController::seekTo,
                    onVolumeChange = playbackController::setVolume,
                    onToggleShuffle = playbackController::toggleShuffle,
                    onCycleRepeat = playbackController::cycleRepeatMode,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 126.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header + Quick Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = labels.titleFor(selectedDestination),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onBackground
                        )
                        Text(
                            text = "${tracks.size} songs · ${albums.size} albums · ${artists.size} artists · " +
                                playbackController.backendLabel,
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionChip(
                            label = "Add Folder",
                            emphasized = true,
                            onClick = pickFolderAction
                        )
                        ActionChip(
                            label = if (isScanning) "Scanning..." else "Rescan",
                            onClick = { scope.launch { libraryRepo.refreshLibrary() } }
                        )
                    }
                }

                if (!lastError.isNullOrBlank()) {
                    val errShape = remember { FlamingoRoundedCornerShape(12.dp) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(errShape)
                            .background(colors.primary.copy(alpha = 0.14f))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = lastError.orEmpty(),
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (selectedDestination == ShioriNavDestination.HOME ||
                    selectedDestination == ShioriNavDestination.ALL_SONGS
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        placeholder = { Text("Search songs, artists, albums...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                when (selectedDestination) {
                    ShioriNavDestination.SETTINGS -> {
                        FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Music Folders (${persistedConfig.musicFolders.size})",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onBackground
                                )
                                if (persistedConfig.musicFolders.isEmpty()) {
                                    Text(
                                        text = "No folders added yet. Click \"Add Folder\" to scan your local music library.",
                                        fontSize = 13.sp,
                                        color = colors.textSecondary
                                    )
                                } else {
                                    persistedConfig.musicFolders.forEach { folderPath ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = folderPath,
                                                fontSize = 13.sp,
                                                color = colors.onBackground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            ActionChip(
                                                label = "Remove",
                                                onClick = { scope.launch { libraryRepo.removeMusicFolder(folderPath) } }
                                            )
                                        }
                                    }
                                }
                            }
                            FlamingoDivider(startIndent = 18.dp)
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Audio Engine",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onBackground
                                )
                                Text(
                                    text = playbackController.backendLabel,
                                    fontSize = 13.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }

                    ShioriNavDestination.ALBUMS -> {
                        if (albums.isEmpty()) {
                            EmptyLibraryCard(onAddFolder = pickFolderAction)
                        } else {
                            FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                                albums.forEachIndexed { idx, album ->
                                    if (idx > 0) FlamingoDivider(startIndent = 18.dp)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val albumTracks = LibraryAggregator.tracksForAlbum(tracks, album.name)
                                                albumTracks.firstOrNull()?.let {
                                                    playbackController.playTrack(it, albumTracks)
                                                }
                                            }
                                            .padding(horizontal = 18.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = ShioriIcons.Album,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(album.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground)
                                            Text("${album.artist} · ${album.trackCount} tracks", fontSize = 12.sp, color = colors.textSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ShioriNavDestination.ARTISTS -> {
                        if (artists.isEmpty()) {
                            EmptyLibraryCard(onAddFolder = pickFolderAction)
                        } else {
                            FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                                artists.forEachIndexed { idx, artist ->
                                    if (idx > 0) FlamingoDivider(startIndent = 18.dp)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val artistTracks = LibraryAggregator.tracksForArtist(tracks, artist.name)
                                                artistTracks.firstOrNull()?.let {
                                                    playbackController.playTrack(it, artistTracks)
                                                }
                                            }
                                            .padding(horizontal = 18.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = ShioriIcons.Mic,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(artist.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground)
                                            Text("${artist.trackCount} tracks", fontSize = 12.sp, color = colors.textSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ShioriNavDestination.RECENTLY_PLAYED -> {
                        if (recentlyPlayed.isEmpty()) {
                            EmptyLibraryCard(
                                title = "No listening history yet",
                                subtitle = "Play a local track and Shiori will record your listening history here.",
                                onAddFolder = pickFolderAction
                            )
                        } else {
                            TrackRowsCard(
                                tracks = recentlyPlayed,
                                currentTrackUri = playbackState.currentTrack?.uri,
                                onTrackClick = { t -> playbackController.playTrack(t, recentlyPlayed) }
                            )
                        }
                    }

                    else -> {
                        if (displayedTracks.isEmpty()) {
                            EmptyLibraryCard(onAddFolder = pickFolderAction)
                        } else {
                            TrackRowsCard(
                                tracks = displayedTracks,
                                currentTrackUri = playbackState.currentTrack?.uri,
                                onTrackClick = { t -> playbackController.playTrack(t, displayedTracks) }
                            )
                        }

                        if (!playbackState.lyrics.isEmpty) {
                            FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = ShioriIcons.Translate,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Synced Lyrics (${formatDurationMs(positionMs)})",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onBackground
                                        )
                                    }
                                    val visibleRangeStart = (playbackState.activeLyricIndex - 2).coerceAtLeast(0)
                                    val visibleRangeEnd = (visibleRangeStart + 7).coerceAtMost(playbackState.lyrics.lines.lastIndex)
                                    for (lineIdx in visibleRangeStart..visibleRangeEnd) {
                                        val line = playbackState.lyrics.lines[lineIdx]
                                        if (line.isInterlude) continue
                                        val isActive = lineIdx == playbackState.activeLyricIndex
                                        Text(
                                            text = line.plainText,
                                            fontSize = if (isActive) 16.sp else 14.sp,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isActive) colors.primary else colors.onBackground.copy(alpha = 0.72f)
                                        )
                                        line.translation?.let { tr ->
                                            Text(
                                                text = tr,
                                                fontSize = 12.sp,
                                                color = if (isActive) colors.onBackground else colors.textSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRowsCard(
    tracks: List<MediaTrack>,
    currentTrackUri: String?,
    onTrackClick: (MediaTrack) -> Unit
) {
    val colors = FlamingoTheme.colors
    FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
        tracks.forEachIndexed { idx, track ->
            if (idx > 0) FlamingoDivider(startIndent = 18.dp)
            val isCurrent = currentTrackUri == track.uri
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTrackClick(track) }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = ShioriIcons.MusicNote,
                    contentDescription = null,
                    tint = if (isCurrent) colors.primary else colors.textSecondary,
                    modifier = Modifier.size(19.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontSize = 14.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        color = if (isCurrent) colors.primary else colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} · ${track.album}",
                        fontSize = 12.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = formatDurationMs(track.durationMs),
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(
    title: String = "Your Desktop Library is Empty",
    subtitle: String = "Add a local folder containing FLAC, MP3, M4A, OGG, OPUS, or WAV tracks to start listening.",
    onAddFolder: () -> Unit
) {
    val colors = FlamingoTheme.colors
    FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = ShioriIcons.LibraryMusic,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(36.dp)
            )
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground)
            Text(subtitle, fontSize = 13.sp, color = colors.textSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            ActionChip(label = "Choose Music Folder", emphasized = true, onClick = onAddFolder)
        }
    }
}

@Composable
private fun DesktopMiniPlayerBar(
    state: SharedPlaybackState,
    positionMs: Long,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val barShape = remember { FlamingoRoundedCornerShape(16.dp) }
    val artShape = remember { FlamingoRoundedCornerShape(10.dp) }
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
    val durationF = state.durationMs.coerceAtLeast(1L).toFloat()
    val progress = (positionMs.toFloat() / durationF).coerceIn(0f, 1f)
    val qualityBadge = remember(state.audioQuality) {
        when {
            state.audioQuality.isHiRes -> "Hi-Res"
            state.audioQuality.isLossless -> "Lossless"
            state.audioQuality.bitrateKbps > 0 -> "${state.audioQuality.bitrateKbps}k"
            else -> null
        }
    }

    Column(
        modifier = modifier
            .widthIn(max = 880.dp)
            .fillMaxWidth()
            .clip(barShape)
            .background(colors.cardBackground, barShape)
            .hairlineBorder(barShape, color = borderColor)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(artShape)
                    .background(colors.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = ShioriIcons.MusicNote,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = state.currentTrack?.title ?: "Not Playing",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (qualityBadge != null) {
                        Text(
                            text = qualityBadge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary
                        )
                    }
                }
                Text(
                    text = state.currentTrack?.let {
                        "${it.artist} · ${formatDurationMs(positionMs)} / ${formatDurationMs(state.durationMs)}"
                    } ?: "Add a music folder to start playing",
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            ActionChip(
                label = if (state.shuffleEnabled) "Shuf ✓" else "Shuf",
                onClick = onToggleShuffle
            )
            ActionChip(
                label = when (state.repeatMode) {
                    RepeatMode.OFF -> "Rep"
                    RepeatMode.ALL -> "Rep All"
                    RepeatMode.ONE -> "Rep 1"
                },
                onClick = onCycleRepeat
            )
            ActionChip(label = "Prev", onClick = onPrevious)
            ActionChip(
                label = if (state.isPlaying) "Pause" else "Play",
                emphasized = true,
                onClick = onTogglePlayPause
            )
            ActionChip(label = "Next", onClick = onNext)
            Slider(
                value = state.volume,
                onValueChange = onVolumeChange,
                modifier = Modifier.width(86.dp),
                colors = SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary
                )
            )
        }

        Slider(
            value = progress,
            onValueChange = { frac -> onSeekTo((frac * state.durationMs).toLong()) },
            enabled = state.currentTrack != null && state.durationMs > 0L,
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
            colors = SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
                inactiveTrackColor = colors.controlTrackInactive
            )
        )
    }
}

@Composable
private fun ActionChip(
    label: String,
    emphasized: Boolean = false,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (emphasized) colors.primary else colors.surfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (emphasized) Color.White else colors.onBackground
        )
    }
}

private fun pickDirectoryAsync(onResult: (File?) -> Unit) {
    SwingUtilities.invokeLater {
        val chooser = JFileChooser().apply {
            dialogTitle = "Select Music Folder"
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        val approved = chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION
        onResult(if (approved) chooser.selectedFile else null)
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

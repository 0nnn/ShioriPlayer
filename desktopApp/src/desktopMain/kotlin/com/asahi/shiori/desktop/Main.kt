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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.asahi.shiori.domain.LibraryAggregator
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.lyrics.parser.LyricParser
import com.asahi.shiori.playback.InMemoryPlaybackPort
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
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.calculateAdaptiveImageLayout
import kotlinx.coroutines.delay
import java.awt.Dimension

private const val SampleRubyLrc = """
[00:01.50]Please don't say "You are lazy"
[00:01.50]请不要说 "你很懒惰"
[00:04.38]だって{本当|ほんとう}はcrazy
[00:04.38]因为其实是很狂热
[00:06.95]{白鳥|はくちょう}たちはそう
[00:06.95]就像天鹅一样
[00:09.31]{見|み}えないとこでバタ{足|あし}するんです
[00:09.31]表面平静却用力在水下拨动双脚
"""

private val PreviewTracks = listOf(
    MediaTrack(
        id = "preview-1",
        uri = "shiori://preview/dont-say-lazy",
        title = "Don't say \"lazy\"",
        artist = "桜高軽音部",
        album = "K-ON! Music History's Box",
        trackNumber = 1,
        durationMs = 24_000L,
        folderPath = "/Music/K-ON",
        folderName = "K-ON"
    ),
    MediaTrack(
        id = "preview-2",
        uri = "shiori://preview/yoru-ni-kakeru",
        title = "夜に駆ける",
        artist = "YOASOBI",
        album = "THE BOOK",
        trackNumber = 1,
        durationMs = 261_000L,
        folderPath = "/Music/YOASOBI",
        folderName = "YOASOBI"
    ),
    MediaTrack(
        id = "preview-3",
        uri = "shiori://preview/cagayake-girls",
        title = "Cagayake! GIRLS",
        artist = "桜高軽音部",
        album = "K-ON! Music History's Box",
        trackNumber = 2,
        durationMs = 250_000L,
        folderPath = "/Music/K-ON",
        folderName = "K-ON"
    )
)

fun main() = application {
    val windowState = rememberWindowState(
        size = DpSize(1220.dp, 800.dp),
        position = WindowPosition(Alignment.Center)
    )

    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "Shiori"
    ) {
        window.minimumSize = Dimension(640, 520)
        ShioriDesktopApp()
    }
}

@Composable
fun ShioriDesktopApp() {
    var darkTheme by remember { mutableStateOf(true) }
    var selectedDestination by remember { mutableStateOf(ShioriNavDestination.HOME) }
    val labels = remember { ShioriShellLabels() }
    val hostSubtitle = remember {
        "${System.getProperty("os.name")} · ${System.getProperty("os.arch")}"
    }

    val playbackPort = remember {
        InMemoryPlaybackPort { track ->
            if (track.id == "preview-1") LyricParser.parse(SampleRubyLrc) else LyricParser.parse("")
        }.apply {
            playTrack(PreviewTracks.first(), PreviewTracks)
            pause()
        }
    }
    val playbackState by playbackPort.state.collectAsState()
    val positionMs by playbackPort.positionMs.collectAsState()

    val albums = remember { LibraryAggregator.aggregateAlbums(PreviewTracks) }
    val artists = remember { LibraryAggregator.aggregateArtists(PreviewTracks) }
    val sortedSongs = remember { LibraryAggregator.sortTracks(PreviewTracks, SongSortOrder.TITLE) }

    LaunchedEffect(playbackState.isPlaying) {
        while (playbackState.isPlaying) {
            delay(100L)
            playbackPort.advanceBy(100L)
        }
    }

    FlamingoTheme(
        themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT
    ) {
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
                        checked = darkTheme,
                        onCheckedChange = { darkTheme = it }
                    )
                }
            },
            floatingBottomBar = {
                DesktopMiniPlayerBar(
                    state = playbackState,
                    positionMs = positionMs,
                    onTogglePlayPause = playbackPort::togglePlayPause,
                    onPrevious = playbackPort::seekToPrevious,
                    onNext = playbackPort::seekToNext,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                )
            }
        ) {
            val metrics = LocalWindowMetrics.current
            val paneWidth = LocalStablePaneWidthDp.current
            val cardLayout = remember(paneWidth, metrics.widthDp) {
                val effectiveWidth = if (paneWidth.value.isFinite()) paneWidth else metrics.widthDp
                calculateAdaptiveImageLayout(
                    containerWidth = effectiveWidth,
                    startPadding = 28.dp,
                    endPadding = 28.dp,
                    minImageSize = 180.dp,
                    spacing = 14.dp
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 28.dp, end = 28.dp, top = 26.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = labels.titleFor(selectedDestination),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    Text(
                        text = "Stage 3 Shared Ports Active · ${albums.size} albums · ${artists.size} artists · " +
                            "${sortedSongs.size} tracks (${cardLayout.itemCount} adaptive cols)",
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                }

                when (selectedDestination) {
                    ShioriNavDestination.ALBUMS -> {
                        FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                            albums.forEachIndexed { idx, album ->
                                if (idx > 0) FlamingoDivider(startIndent = 18.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val albumTracks = LibraryAggregator.tracksForAlbum(PreviewTracks, album.name)
                                            albumTracks.firstOrNull()?.let { playbackPort.playTrack(it, albumTracks) }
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

                    ShioriNavDestination.ARTISTS -> {
                        FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                            artists.forEachIndexed { idx, artist ->
                                if (idx > 0) FlamingoDivider(startIndent = 18.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val artistTracks = LibraryAggregator.tracksForArtist(PreviewTracks, artist.name)
                                            artistTracks.firstOrNull()?.let { playbackPort.playTrack(it, artistTracks) }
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

                    else -> {
                        // Interactive track list backed by shared PlaybackPort
                        FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                            sortedSongs.forEachIndexed { idx, track ->
                                if (idx > 0) FlamingoDivider(startIndent = 18.dp)
                                val isCurrent = playbackState.currentTrack?.id == track.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { playbackPort.playTrack(track, sortedSongs) }
                                        .padding(horizontal = 18.dp, vertical = 13.dp),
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

                        // Live synchronized lyrics card driven by SharedPlaybackState.activeLyricIndex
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
                                            text = "Live Synced Lyrics (${formatDurationMs(positionMs)})",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onBackground
                                        )
                                    }
                                    playbackState.lyrics.lines.forEachIndexed { lineIdx, line ->
                                        if (line.isInterlude) return@forEachIndexed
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
private fun DesktopMiniPlayerBar(
    state: SharedPlaybackState,
    positionMs: Long,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val barShape = remember { FlamingoRoundedCornerShape(16.dp) }
    val artShape = remember { FlamingoRoundedCornerShape(10.dp) }
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
    val progress = if (state.durationMs > 0L) (positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Column(
        modifier = modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .clip(barShape)
            .background(colors.cardBackground, barShape)
            .hairlineBorder(barShape, color = borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                Text(
                    text = state.currentTrack?.title ?: "Not Playing",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = state.currentTrack?.let { "${it.artist} · ${formatDurationMs(positionMs)} / ${formatDurationMs(state.durationMs)}" }
                        ?: "Select a track",
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TransportPill(label = "Prev", onClick = onPrevious)
            TransportPill(
                label = if (state.isPlaying) "Pause" else "Play",
                emphasized = true,
                onClick = onTogglePlayPause
            )
            TransportPill(label = "Next", onClick = onNext)
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp),
            color = colors.primary,
            trackColor = Color.Transparent
        )
    }
}

@Composable
private fun TransportPill(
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

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

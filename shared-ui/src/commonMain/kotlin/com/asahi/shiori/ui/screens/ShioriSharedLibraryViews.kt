package com.asahi.shiori.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.ShioriCoverArt
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.calculateAdaptiveImageLayout

@Composable
internal fun SharedPillButton(
    label: String,
    emphasized: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (emphasized) colors.primary else colors.surfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (emphasized) Color.White else colors.onBackground,
            maxLines = 1
        )
    }
}

@Composable
fun SharedTrackRow(
    track: MediaTrack,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIndex: Int? = null
) {
    val colors = FlamingoTheme.colors
    val rowShape = remember { FlamingoRoundedCornerShape(12.dp) }
    val bg = if (isCurrent) colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.08f) else Color.Transparent

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(bg, rowShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (leadingIndex != null) {
            Text(
                text = leadingIndex.toString(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (isCurrent) colors.primary else colors.textSecondary,
                modifier = Modifier.width(24.dp)
            )
        } else {
            ShioriCoverArt(
                artworkUri = track.artworkUri,
                contentDescription = track.title,
                cornerRadius = 8.dp,
                placeholderIconSize = 18.dp,
                modifier = Modifier.size(44.dp)
            )
        }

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
            text = formatSharedDurationMs(track.durationMs),
            fontSize = 12.sp,
            color = colors.textSecondary
        )
    }
}

@Composable
fun SharedHomeView(
    tracks: List<MediaTrack>,
    albums: List<MediaAlbum>,
    recentlyPlayed: List<MediaTrack>,
    currentTrackUri: String?,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShuffleAll: (List<MediaTrack>) -> Unit,
    onOpenAlbum: (MediaAlbum) -> Unit,
    emptyState: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    if (tracks.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(28.dp)) { emptyState() }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item(key = "quick_actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SharedPillButton(
                    label = "Play All (${tracks.size})",
                    emphasized = true,
                    onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } }
                )
                SharedPillButton(
                    label = "Shuffle All",
                    onClick = { onShuffleAll(tracks) }
                )
            }
        }

        if (recentlyPlayed.isNotEmpty()) {
            item(key = "recent_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Recently Played",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(recentlyPlayed.take(12), key = { "rec_${it.uri}" }) { track ->
                            Column(
                                modifier = Modifier
                                    .width(150.dp)
                                    .clickable { onPlayTrack(track, recentlyPlayed) },
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ShioriCoverArt(
                                    artworkUri = track.artworkUri,
                                    contentDescription = track.title,
                                    cornerRadius = 14.dp,
                                    placeholderIconSize = 36.dp,
                                    modifier = Modifier.size(150.dp)
                                )
                                Text(
                                    text = track.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (currentTrackUri == track.uri) colors.primary else colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (albums.isNotEmpty()) {
            item(key = "featured_albums") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Albums",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(albums.take(14), key = { "alb_${it.name}" }) { album ->
                            Column(
                                modifier = Modifier
                                    .width(164.dp)
                                    .clickable { onOpenAlbum(album) },
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ShioriCoverArt(
                                    artworkUri = album.artworkUri,
                                    contentDescription = album.name,
                                    cornerRadius = 14.dp,
                                    placeholderIconSize = 40.dp,
                                    modifier = Modifier.size(164.dp)
                                )
                                Text(
                                    text = album.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = album.artist,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "songs_header") {
            Text(
                text = "Library Tracks",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground
            )
        }

        items(tracks.take(40), key = { "home_t_${it.uri}" }) { track ->
            SharedTrackRow(
                track = track,
                isCurrent = currentTrackUri == track.uri,
                onClick = { onPlayTrack(track, tracks) }
            )
        }
    }
}

@Composable
fun SharedSongsView(
    tracks: List<MediaTrack>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    sortOrder: SongSortOrder,
    sortDescending: Boolean,
    onSelectSort: (SongSortOrder) -> Unit,
    currentTrackUri: String?,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShuffleAll: (List<MediaTrack>) -> Unit,
    emptyState: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            singleLine = true,
            placeholder = { Text("Search songs, artists, albums...") },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SongSortOrder.entries.forEach { order ->
                val selected = order == sortOrder
                val label = when (order) {
                    SongSortOrder.TITLE -> "Title"
                    SongSortOrder.ARTIST -> "Artist"
                    SongSortOrder.DURATION -> "Duration"
                    SongSortOrder.MODIFIED_DATE -> "Recent"
                } + if (selected) (if (sortDescending) " ↓" else " ↑") else ""
                SharedPillButton(
                    label = label,
                    emphasized = selected,
                    onClick = { onSelectSort(order) }
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (tracks.isNotEmpty()) {
                SharedPillButton(label = "Shuffle", onClick = { onShuffleAll(tracks) })
            }
        }

        if (tracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(top = 12.dp)) { emptyState() }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(tracks, key = { it.uri }) { track ->
                    SharedTrackRow(
                        track = track,
                        isCurrent = currentTrackUri == track.uri,
                        onClick = { onPlayTrack(track, tracks) }
                    )
                }
            }
        }
    }
}

@Composable
fun SharedAlbumsGridView(
    albums: List<MediaAlbum>,
    onAlbumClick: (MediaAlbum) -> Unit,
    emptyState: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    if (albums.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(28.dp)) { emptyState() }
        return
    }

    val paneWidth = LocalStablePaneWidthDp.current
    val fallbackWidth = LocalWindowMetrics.current.widthDp
    val layout = remember(paneWidth, fallbackWidth) {
        val w = if (paneWidth.value.isFinite()) paneWidth else fallbackWidth
        calculateAdaptiveImageLayout(
            containerWidth = w,
            startPadding = 28.dp,
            endPadding = 28.dp,
            minImageSize = 164.dp,
            spacing = 16.dp
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(layout.itemCount.coerceAtLeast(2)),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 128.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        items(albums, key = { it.name }) { album ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onAlbumClick(album) },
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ShioriCoverArt(
                    artworkUri = album.artworkUri,
                    contentDescription = album.name,
                    cornerRadius = 14.dp,
                    placeholderIconSize = 40.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                )
                Text(
                    text = album.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${album.artist} · ${album.trackCount} tracks",
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SharedAlbumDetailView(
    album: MediaAlbum,
    tracks: List<MediaTrack>,
    currentTrackUri: String?,
    onBack: () -> Unit,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShuffleAlbum: (List<MediaTrack>) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "album_back") {
            SharedPillButton(label = "← Back to Albums", onClick = onBack)
        }
        item(key = "album_hero") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                ShioriCoverArt(
                    artworkUri = album.artworkUri,
                    contentDescription = album.name,
                    cornerRadius = 18.dp,
                    placeholderIconSize = 54.dp,
                    modifier = Modifier.size(184.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = album.name,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = album.artist,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary
                    )
                    Text(
                        text = "${tracks.size} tracks · ${formatSharedDurationMs(album.totalDurationMs)}",
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SharedPillButton(
                            label = "Play Album",
                            emphasized = true,
                            onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } }
                        )
                        SharedPillButton(
                            label = "Shuffle",
                            onClick = { onShuffleAlbum(tracks) }
                        )
                    }
                }
            }
        }
        item(key = "album_div") { FlamingoDivider(startIndent = 0.dp) }
        itemsIndexed(tracks, key = { _, t -> t.uri }) { idx, track ->
            SharedTrackRow(
                track = track,
                isCurrent = currentTrackUri == track.uri,
                leadingIndex = track.trackNumber ?: (idx + 1),
                onClick = { onPlayTrack(track, tracks) }
            )
        }
    }
}

@Composable
fun SharedArtistsGridView(
    artists: List<MediaArtist>,
    onArtistClick: (MediaArtist) -> Unit,
    emptyState: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    if (artists.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(28.dp)) { emptyState() }
        return
    }

    val paneWidth = LocalStablePaneWidthDp.current
    val fallbackWidth = LocalWindowMetrics.current.widthDp
    val layout = remember(paneWidth, fallbackWidth) {
        val w = if (paneWidth.value.isFinite()) paneWidth else fallbackWidth
        calculateAdaptiveImageLayout(
            containerWidth = w,
            startPadding = 28.dp,
            endPadding = 28.dp,
            minImageSize = 148.dp,
            spacing = 16.dp
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(layout.itemCount.coerceAtLeast(2)),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 128.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        items(artists, key = { it.name }) { artist ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onArtistClick(artist) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShioriCoverArt(
                    artworkUri = artist.artworkUri,
                    contentDescription = artist.name,
                    shape = CircleShape,
                    placeholderIconSize = 36.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                )
                Text(
                    text = artist.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${artist.trackCount} tracks",
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
fun SharedArtistDetailView(
    artist: MediaArtist,
    tracks: List<MediaTrack>,
    currentTrackUri: String?,
    onBack: () -> Unit,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShuffleArtist: (List<MediaTrack>) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "artist_back") {
            SharedPillButton(label = "← Back to Artists", onClick = onBack)
        }
        item(key = "artist_hero") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShioriCoverArt(
                    artworkUri = artist.artworkUri,
                    contentDescription = artist.name,
                    shape = CircleShape,
                    placeholderIconSize = 44.dp,
                    modifier = Modifier.size(124.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = artist.name,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    Text(
                        text = "${tracks.size} tracks in library",
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SharedPillButton(
                            label = "Play All",
                            emphasized = true,
                            onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } }
                        )
                        SharedPillButton(
                            label = "Shuffle",
                            onClick = { onShuffleArtist(tracks) }
                        )
                    }
                }
            }
        }
        item(key = "artist_div") { FlamingoDivider(startIndent = 0.dp) }
        items(tracks, key = { it.uri }) { track ->
            SharedTrackRow(
                track = track,
                isCurrent = currentTrackUri == track.uri,
                onClick = { onPlayTrack(track, tracks) }
            )
        }
    }
}

fun formatSharedDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

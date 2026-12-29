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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.ShioriCoverArt
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.strings.LocalShioriStrings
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
            fontSize = 12.5.sp,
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
    leadingIndex: Int? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    playlists: List<MediaPlaylist> = emptyList(),
    onAddToPlaylist: ((Long) -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val rowShape = remember { FlamingoRoundedCornerShape(12.dp) }
    val bg = if (isCurrent) colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.08f) else Color.Transparent
    var menuExpanded by remember { mutableStateOf(false) }
    var playlistPickerOpen by remember { mutableStateOf(false) }

    val hasOverflow = onPlayNext != null ||
        onAddToQueue != null ||
        (onAddToPlaylist != null && playlists.isNotEmpty()) ||
        onRemoveFromPlaylist != null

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
                fontSize = 14.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isCurrent) colors.primary else colors.textSecondary,
                modifier = Modifier.width(26.dp)
            )
        } else {
            ShioriCoverArt(
                artworkUri = track.artworkUri,
                contentDescription = track.title,
                cornerRadius = 7.dp,
                placeholderIconSize = 20.dp,
                modifier = Modifier.size(48.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontSize = 15.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isCurrent) colors.primary else colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${track.artist} · ${track.album}",
                fontSize = 12.5.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (onToggleFavorite != null) {
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (isFavorite) ShioriIcons.Favorite else ShioriIcons.FavoriteBorder,
                    contentDescription = strings.actionToggleFavorite,
                    tint = if (isFavorite) colors.primary else colors.textSecondary.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Text(
            text = formatSharedDurationMs(track.durationMs),
            fontSize = 12.5.sp,
            color = colors.textSecondary
        )

        if (trailingAction != null) {
            trailingAction()
        } else if (hasOverflow) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = ShioriIcons.MoreHoriz,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (onPlayNext != null) {
                        DropdownMenuItem(
                            text = { Text(strings.actionPlayNext) },
                            onClick = {
                                menuExpanded = false
                                onPlayNext()
                            }
                        )
                    }
                    if (onAddToQueue != null) {
                        DropdownMenuItem(
                            text = { Text(strings.actionAddToQueue) },
                            onClick = {
                                menuExpanded = false
                                onAddToQueue()
                            }
                        )
                    }
                    if (onAddToPlaylist != null && playlists.isNotEmpty()) {
                        DropdownMenuItem(
                            text = { Text(strings.actionAddToPlaylist) },
                            onClick = {
                                menuExpanded = false
                                playlistPickerOpen = true
                            }
                        )
                    }
                    if (onRemoveFromPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text(strings.actionRemoveFromPlaylist, color = colors.primary) },
                            onClick = {
                                menuExpanded = false
                                onRemoveFromPlaylist()
                            }
                        )
                    }
                }
            }
        }
    }

    if (playlistPickerOpen && onAddToPlaylist != null) {
        AlertDialog(
            onDismissRequest = { playlistPickerOpen = false },
            title = { Text(strings.actionAddToPlaylist) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    playlists.forEach { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(FlamingoRoundedCornerShape(10.dp))
                                .clickable {
                                    playlistPickerOpen = false
                                    onAddToPlaylist(playlist.id)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(playlist.name, fontSize = 14.sp, color = colors.onBackground)
                            Text(
                                strings.songsCountFormat(playlist.trackCount),
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { playlistPickerOpen = false }) {
                    Text(strings.actionCancel)
                }
            }
        )
    }
}

@Composable
fun SharedHomeView(
    tracks: List<MediaTrack>,
    albums: List<MediaAlbum>,
    recentlyPlayed: List<MediaTrack>,
    currentTrackUri: String?,
    favoriteUris: Set<String>,
    playlists: List<MediaPlaylist>,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShuffleAll: (List<MediaTrack>) -> Unit,
    onOpenAlbum: (MediaAlbum) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlayNext: (MediaTrack) -> Unit,
    onAddToQueue: (MediaTrack) -> Unit,
    onAddToPlaylist: (Long, String) -> Unit,
    emptyState: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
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
                    label = "${strings.actionPlayAll} (${tracks.size})",
                    emphasized = true,
                    onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } }
                )
                SharedPillButton(
                    label = strings.actionShuffle,
                    onClick = { onShuffleAll(tracks) }
                )
            }
        }

        if (recentlyPlayed.isNotEmpty()) {
            item(key = "recent_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = strings.homeRecentlyPlayed,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(recentlyPlayed.take(12), key = { "rec_${it.uri}" }) { track ->
                            Column(
                                modifier = Modifier
                                    .width(156.dp)
                                    .clickable { onPlayTrack(track, recentlyPlayed) },
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ShioriCoverArt(
                                    artworkUri = track.artworkUri,
                                    contentDescription = track.title,
                                    cornerRadius = 12.dp,
                                    placeholderIconSize = 36.dp,
                                    modifier = Modifier.size(156.dp)
                                )
                                Text(
                                    text = track.title,
                                    fontSize = 13.5.sp,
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
                        text = strings.navAlbums,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(albums.take(14), key = { "alb_${it.name}" }) { album ->
                            Column(
                                modifier = Modifier
                                    .width(168.dp)
                                    .clickable { onOpenAlbum(album) },
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ShioriCoverArt(
                                    artworkUri = album.artworkUri,
                                    contentDescription = album.name,
                                    cornerRadius = 12.dp,
                                    placeholderIconSize = 40.dp,
                                    modifier = Modifier.size(168.dp)
                                )
                                Text(
                                    text = album.name,
                                    fontSize = 13.5.sp,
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
                text = strings.navSongs,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground
            )
        }

        items(tracks.take(40), key = { "home_t_${it.uri}" }) { track ->
            SharedTrackRow(
                track = track,
                isCurrent = currentTrackUri == track.uri,
                isFavorite = track.uri in favoriteUris,
                onToggleFavorite = { onToggleFavorite(track.uri) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                playlists = playlists,
                onAddToPlaylist = { pid -> onAddToPlaylist(pid, track.uri) },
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
    favoriteUris: Set<String>,
    playlists: List<MediaPlaylist>,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShuffleAll: (List<MediaTrack>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlayNext: (MediaTrack) -> Unit,
    onAddToQueue: (MediaTrack) -> Unit,
    onAddToPlaylist: (Long, String) -> Unit,
    showSortBar: Boolean = true,
    emptyState: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalShioriStrings.current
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
            placeholder = { Text(strings.searchSongsHint) },
            leadingIcon = {
                Icon(
                    imageVector = ShioriIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = ShioriIcons.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            } else null,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showSortBar) {
                SongSortOrder.entries.forEach { order ->
                    val selected = order == sortOrder
                    val label = when (order) {
                        SongSortOrder.TITLE -> strings.sortTitle
                        SongSortOrder.ARTIST -> strings.sortArtist
                        SongSortOrder.DURATION -> strings.sortDuration
                        SongSortOrder.MODIFIED_DATE -> strings.sortModified
                    } + if (selected) (if (sortDescending) " ↓" else " ↑") else ""
                    SharedPillButton(
                        label = label,
                        emphasized = selected,
                        onClick = { onSelectSort(order) }
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (tracks.isNotEmpty()) {
                SharedPillButton(
                    label = strings.actionPlay,
                    emphasized = true,
                    onClick = { onPlayTrack(tracks.first(), tracks) }
                )
                SharedPillButton(label = strings.actionShuffle, onClick = { onShuffleAll(tracks) })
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
                        isFavorite = track.uri in favoriteUris,
                        onToggleFavorite = { onToggleFavorite(track.uri) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        playlists = playlists,
                        onAddToPlaylist = { pid -> onAddToPlaylist(pid, track.uri) },
                        onClick = { onPlayTrack(track, tracks) }
                    )
                }
            }
        }
    }
}

@Composable
fun SharedPlaylistsView(
    playlists: List<MediaPlaylist>,
    onOpenPlaylist: (MediaPlaylist) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<MediaPlaylist?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            SharedPillButton(
                label = "+ ${strings.playlistNew}",
                emphasized = true,
                onClick = { showCreateDialog = true }
            )
        }

        if (playlists.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.playlistEmpty,
                    fontSize = 15.sp,
                    color = colors.textSecondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    val rowShape = remember { FlamingoRoundedCornerShape(14.dp) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(colors.surfaceElevated, rowShape)
                            .clickable { onOpenPlaylist(playlist) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ShioriCoverArt(
                            artworkUri = playlist.coverUri,
                            contentDescription = playlist.name,
                            cornerRadius = 10.dp,
                            placeholderIconSize = 24.dp,
                            modifier = Modifier.size(56.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = strings.songsCountFormat(playlist.trackCount),
                                fontSize = 13.sp,
                                color = colors.textSecondary
                            )
                        }
                        IconButton(onClick = { renamingPlaylist = playlist }) {
                            Icon(
                                imageVector = ShioriIcons.Edit,
                                contentDescription = strings.actionRename,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = { onDeletePlaylist(playlist.id) }) {
                            Icon(
                                imageVector = ShioriIcons.DeleteOutline,
                                contentDescription = strings.actionDelete,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = strings.playlistNew,
            initialName = "",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                showCreateDialog = false
                onCreatePlaylist(name)
            }
        )
    }

    val toRename = renamingPlaylist
    if (toRename != null) {
        PlaylistNameDialog(
            title = strings.actionRename,
            initialName = toRename.name,
            onDismiss = { renamingPlaylist = null },
            onConfirm = { name ->
                renamingPlaylist = null
                onRenamePlaylist(toRename.id, name)
            }
        )
    }
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val strings = LocalShioriStrings.current
    var draft by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                placeholder = { Text(strings.playlistNameHint) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = draft.isNotBlank(),
                onClick = { onConfirm(draft.trim()) }
            ) {
                Text(strings.actionConfirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.actionCancel)
            }
        }
    )
}

@Composable
fun SharedPlaylistDetailView(
    playlist: MediaPlaylist,
    tracks: List<MediaTrack>,
    currentTrackUri: String?,
    favoriteUris: Set<String>,
    onBack: () -> Unit,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShufflePlaylist: (List<MediaTrack>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlayNext: (MediaTrack) -> Unit,
    onAddToQueue: (MediaTrack) -> Unit,
    onRemoveTrack: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "pl_back") {
            BackRowButton(label = strings.navPlaylists, onClick = onBack)
        }
        item(key = "pl_hero") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                ShioriCoverArt(
                    artworkUri = playlist.coverUri,
                    contentDescription = playlist.name,
                    cornerRadius = 16.dp,
                    placeholderIconSize = 48.dp,
                    modifier = Modifier.size(168.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = playlist.name,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    Text(
                        text = strings.songsCountFormat(tracks.size),
                        fontSize = 13.5.sp,
                        color = colors.textSecondary
                    )
                    if (tracks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SharedPillButton(
                                label = strings.actionPlay,
                                emphasized = true,
                                onClick = { onPlayTrack(tracks.first(), tracks) }
                            )
                            SharedPillButton(
                                label = strings.actionShuffle,
                                onClick = { onShufflePlaylist(tracks) }
                            )
                        }
                    }
                }
            }
        }
        item(key = "pl_div") { FlamingoDivider(startIndent = 0.dp) }
        if (tracks.isEmpty()) {
            item(key = "pl_empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(strings.playlistNoTracks, fontSize = 14.5.sp, color = colors.textSecondary)
                }
            }
        } else {
            itemsIndexed(tracks, key = { _, t -> t.uri }) { idx, track ->
                SharedTrackRow(
                    track = track,
                    isCurrent = currentTrackUri == track.uri,
                    leadingIndex = idx + 1,
                    isFavorite = track.uri in favoriteUris,
                    onToggleFavorite = { onToggleFavorite(track.uri) },
                    onPlayNext = { onPlayNext(track) },
                    onAddToQueue = { onAddToQueue(track) },
                    onRemoveFromPlaylist = { onRemoveTrack(track.uri) },
                    onClick = { onPlayTrack(track, tracks) }
                )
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
    val strings = LocalShioriStrings.current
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
            minImageSize = 168.dp,
            spacing = 18.dp
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(layout.itemCount.coerceAtLeast(2)),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 128.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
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
                    cornerRadius = 12.dp,
                    placeholderIconSize = 40.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                )
                Text(
                    text = album.name,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${album.artist} · ${strings.songsCountFormat(album.trackCount)}",
                    fontSize = 12.5.sp,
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
    favoriteUris: Set<String>,
    playlists: List<MediaPlaylist>,
    onBack: () -> Unit,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShuffleAlbum: (List<MediaTrack>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlayNext: (MediaTrack) -> Unit,
    onAddToQueue: (MediaTrack) -> Unit,
    onAddToPlaylist: (Long, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "album_back") {
            BackRowButton(label = strings.navAlbums, onClick = onBack)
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
                    cornerRadius = 16.dp,
                    placeholderIconSize = 54.dp,
                    modifier = Modifier.size(188.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = album.name,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = album.artist,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary
                    )
                    Text(
                        text = "${strings.songsCountFormat(tracks.size)} · ${formatSharedDurationMs(album.totalDurationMs)}",
                        fontSize = 13.5.sp,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SharedPillButton(
                            label = strings.actionPlay,
                            emphasized = true,
                            onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } }
                        )
                        SharedPillButton(
                            label = strings.actionShuffle,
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
                isFavorite = track.uri in favoriteUris,
                onToggleFavorite = { onToggleFavorite(track.uri) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                playlists = playlists,
                onAddToPlaylist = { pid -> onAddToPlaylist(pid, track.uri) },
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
    val strings = LocalShioriStrings.current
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
            minImageSize = 152.dp,
            spacing = 18.dp
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(layout.itemCount.coerceAtLeast(2)),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 128.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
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
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = strings.songsCountFormat(artist.trackCount),
                    fontSize = 12.5.sp,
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
    favoriteUris: Set<String>,
    playlists: List<MediaPlaylist>,
    onBack: () -> Unit,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShuffleArtist: (List<MediaTrack>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlayNext: (MediaTrack) -> Unit,
    onAddToQueue: (MediaTrack) -> Unit,
    onAddToPlaylist: (Long, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "artist_back") {
            BackRowButton(label = strings.navArtists, onClick = onBack)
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
                    modifier = Modifier.size(128.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = artist.name,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    Text(
                        text = strings.songsCountFormat(tracks.size),
                        fontSize = 13.5.sp,
                        color = colors.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SharedPillButton(
                            label = strings.actionPlayAll,
                            emphasized = true,
                            onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } }
                        )
                        SharedPillButton(
                            label = strings.actionShuffle,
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
                isFavorite = track.uri in favoriteUris,
                onToggleFavorite = { onToggleFavorite(track.uri) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                playlists = playlists,
                onAddToPlaylist = { pid -> onAddToPlaylist(pid, track.uri) },
                onClick = { onPlayTrack(track, tracks) }
            )
        }
    }
}

@Composable
private fun BackRowButton(
    label: String,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = ShioriIcons.ArrowBack,
            contentDescription = label,
            tint = colors.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary
        )
    }
}

fun formatSharedDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

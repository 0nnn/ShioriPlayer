package com.asahi.shiori.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.ui.components.FlamingoArtworkTile
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoHeroActionButton
import com.asahi.shiori.ui.components.FlamingoRecommendCard
import com.asahi.shiori.ui.components.FlamingoSearchBar
import com.asahi.shiori.ui.components.HomeRecommendations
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
private fun contentHorizontalPadding() =
    if (LocalWindowMetrics.current.widthDp >= 900.dp) 36.dp else 24.dp

/**
 * Spacious Flamingo / Android Shiori track row (68dp) enhanced with desktop hover play overlay
 * and cross-platform right-click context menu.
 */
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
    onOpenAlbum: ((String) -> Unit)? = null,
    showAlbumColumn: Boolean = true,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val paneWidth = LocalStablePaneWidthDp.current
    val wideEnoughForAlbum = showAlbumColumn &&
        (if (paneWidth.value.isFinite()) paneWidth else LocalWindowMetrics.current.widthDp) >= 740.dp

    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val rowShape = remember { FlamingoRoundedCornerShape(12.dp) }
    val bg = when {
        isCurrent -> colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
        hovered -> colors.surfaceElevated
        else -> Color.Transparent
    }
    var menuExpanded by remember { mutableStateOf(false) }
    var playlistPickerOpen by remember { mutableStateOf(false) }

    val hasOverflow = onPlayNext != null ||
        onAddToQueue != null ||
        onToggleFavorite != null ||
        (onAddToPlaylist != null && playlists.isNotEmpty()) ||
        onRemoveFromPlaylist != null ||
        (onOpenAlbum != null && track.album.isNotBlank())

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(rowShape)
                .background(bg, rowShape)
                .hoverable(hoverSource)
                .pointerInput(hasOverflow) {
                    if (!hasOverflow) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                event.changes.forEach { it.consume() }
                                menuExpanded = true
                            }
                        }
                    }
                }
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (leadingIndex != null) {
                Box(
                    modifier = Modifier.width(28.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (hovered) {
                        Icon(
                            imageVector = ShioriIcons.Play,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Text(
                            text = leadingIndex.toString(),
                            fontSize = 14.5.sp,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isCurrent) colors.primary else colors.textSecondary
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(FlamingoRoundedCornerShape(7.dp))
                ) {
                    ShioriCoverArt(
                        artworkUri = track.artworkUri,
                        contentDescription = track.title,
                        cornerRadius = 7.dp,
                        placeholderIconSize = 20.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (hovered) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.42f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = ShioriIcons.Play,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = track.title,
                    fontSize = 15.5.sp,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isCurrent) colors.primary else colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    fontSize = 13.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (wideEnoughForAlbum) {
                Text(
                    text = track.album,
                    fontSize = 13.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 210.dp)
                )
            }

            if (onToggleFavorite != null) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) ShioriIcons.Favorite else ShioriIcons.FavoriteBorder,
                        contentDescription = strings.actionToggleFavorite,
                        tint = if (isFavorite) colors.primary else colors.textSecondary.copy(alpha = if (hovered) 0.78f else 0.45f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = formatSharedDurationMs(track.durationMs),
                fontSize = 13.sp,
                color = colors.textSecondary,
                modifier = Modifier.width(42.dp)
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
                            tint = colors.textSecondary.copy(alpha = if (hovered) 0.9f else 0.55f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    TrackContextMenu(
                        expanded = menuExpanded,
                        isFavorite = isFavorite,
                        hasPlaylists = onAddToPlaylist != null && playlists.isNotEmpty(),
                        onDismiss = { menuExpanded = false },
                        onPlay = onClick,
                        onPlayNext = onPlayNext,
                        onAddToQueue = onAddToQueue,
                        onToggleFavorite = onToggleFavorite,
                        onOpenPlaylistPicker = { playlistPickerOpen = true },
                        onOpenAlbum = if (onOpenAlbum != null && track.album.isNotBlank()) {
                            { onOpenAlbum(track.album) }
                        } else null,
                        onRemoveFromPlaylist = onRemoveFromPlaylist
                    )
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
                            Text(playlist.name, fontSize = 14.5.sp, color = colors.onBackground)
                            Text(
                                strings.songsCountFormat(playlist.trackCount),
                                fontSize = 12.5.sp,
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
private fun TrackContextMenu(
    expanded: Boolean,
    isFavorite: Boolean,
    hasPlaylists: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: (() -> Unit)?,
    onAddToQueue: (() -> Unit)?,
    onToggleFavorite: (() -> Unit)?,
    onOpenPlaylistPicker: () -> Unit,
    onOpenAlbum: (() -> Unit)?,
    onRemoveFromPlaylist: (() -> Unit)?
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuItem(
            text = { Text(strings.actionPlay) },
            leadingIcon = {
                Icon(ShioriIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            onClick = {
                onDismiss()
                onPlay()
            }
        )
        if (onPlayNext != null) {
            DropdownMenuItem(
                text = { Text(strings.actionPlayNext) },
                leadingIcon = {
                    Icon(ShioriIcons.QueueMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    onDismiss()
                    onPlayNext()
                }
            )
        }
        if (onAddToQueue != null) {
            DropdownMenuItem(
                text = { Text(strings.actionAddToQueue) },
                leadingIcon = {
                    Icon(ShioriIcons.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    onDismiss()
                    onAddToQueue()
                }
            )
        }
        if (onToggleFavorite != null) {
            DropdownMenuItem(
                text = { Text(if (isFavorite) strings.actionUnfavorite else strings.actionFavorite) },
                leadingIcon = {
                    Icon(
                        if (isFavorite) ShioriIcons.Favorite else ShioriIcons.FavoriteBorder,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onDismiss()
                    onToggleFavorite()
                }
            )
        }
        if (hasPlaylists) {
            DropdownMenuItem(
                text = { Text(strings.actionAddToPlaylist) },
                leadingIcon = {
                    Icon(ShioriIcons.PlaylistPlay, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    onDismiss()
                    onOpenPlaylistPicker()
                }
            )
        }
        if (onOpenAlbum != null) {
            DropdownMenuItem(
                text = { Text(strings.actionGoToAlbum) },
                leadingIcon = {
                    Icon(ShioriIcons.Album, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    onDismiss()
                    onOpenAlbum()
                }
            )
        }
        if (onRemoveFromPlaylist != null) {
            DropdownMenuItem(
                text = { Text(strings.actionRemoveFromPlaylist, color = colors.primary) },
                leadingIcon = {
                    Icon(
                        ShioriIcons.DeleteOutline,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onDismiss()
                    onRemoveFromPlaylist()
                }
            )
        }
    }
}

/**
 * Authentic Android Shiori Home screen scaled generously for DeX & Desktop:
 * 1) "Try These" blurred-bottom FlamingoRecommendCard carousel with refresh button
 * 2) "Recently Played ›" large square cover tiles
 * 3) "Albums ›" large square album showcase
 */
@Composable
fun SharedHomeView(
    tracks: List<MediaTrack>,
    albums: List<MediaAlbum>,
    recentlyPlayed: List<MediaTrack>,
    currentTrackUri: String?,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenAlbum: (MediaAlbum) -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenAllAlbums: () -> Unit,
    emptyState: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val hPad = contentHorizontalPadding()

    if (tracks.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(hPad)) { emptyState() }
        return
    }

    var recommendSeed by remember { mutableIntStateOf(0) }
    val recommendations = remember(tracks, recommendSeed) {
        HomeRecommendations.pick(tracks, seed = recommendSeed, limit = 10)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 132.dp),
        verticalArrangement = Arrangement.spacedBy(32.dp)
    ) {
        // 1. "Try These" — Authentic Flamingo blurred-bottom recommendation cards
        if (recommendations.isNotEmpty()) {
            item(key = "home_try_these") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = hPad),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.homeTryThese,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                            color = colors.onBackground
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { recommendSeed += 1 },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = ShioriIcons.Refresh,
                                contentDescription = strings.homeRefreshRecommendations,
                                tint = colors.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = hPad),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(recommendations, key = { "rec_card_${it.uri}" }) { track ->
                            FlamingoRecommendCard(
                                subtitle = strings.homeFromYourLibrary,
                                track = track,
                                onClick = { onPlayTrack(track, recommendations) }
                            )
                        }
                    }
                }
            }
        }

        // 2. "Recently Played ›"
        if (recentlyPlayed.isNotEmpty()) {
            item(key = "home_recently_played") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SectionNavHeader(
                        title = strings.homeRecentlyPlayed,
                        onClick = onOpenRecentlyPlayed,
                        modifier = Modifier.padding(horizontal = hPad)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = hPad),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(recentlyPlayed.take(16), key = { "home_recent_${it.uri}" }) { track ->
                            FlamingoArtworkTile(
                                artworkUri = track.artworkUri,
                                title = track.title,
                                subtitle = track.artist,
                                titleHighlighted = currentTrackUri == track.uri,
                                onClick = { onPlayTrack(track, recentlyPlayed) },
                                modifier = Modifier.width(168.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3. "Albums ›"
        if (albums.isNotEmpty()) {
            item(key = "home_albums") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SectionNavHeader(
                        title = strings.navAlbums,
                        onClick = onOpenAllAlbums,
                        modifier = Modifier.padding(horizontal = hPad)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = hPad),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(albums.take(16), key = { "home_alb_${it.name}" }) { album ->
                            FlamingoArtworkTile(
                                artworkUri = album.artworkUri,
                                title = album.name,
                                subtitle = album.artist,
                                onClick = { onOpenAlbum(album) },
                                modifier = Modifier.width(174.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionNavHeader(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    Row(
        modifier = modifier
            .clip(FlamingoRoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            color = colors.onBackground
        )
        Icon(
            imageVector = ShioriIcons.ChevronRight,
            contentDescription = null,
            tint = colors.onBackground,
            modifier = Modifier
                .size(20.dp)
                .alpha(0.42f)
        )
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
    onOpenAlbumByName: (String) -> Unit,
    showSortBar: Boolean = true,
    emptyState: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalShioriStrings.current
    val hPad = contentHorizontalPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = hPad),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        FlamingoSearchBar(
            query = searchQuery,
            onQueryChange = onSearchQueryChange,
            placeholder = strings.searchSongsHint,
            modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth()
        )

        if (tracks.isNotEmpty()) {
            Row(
                modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FlamingoHeroActionButton(
                    label = strings.actionPlay,
                    icon = ShioriIcons.Play,
                    onClick = { onPlayTrack(tracks.first(), tracks) },
                    modifier = Modifier.weight(1f)
                )
                FlamingoHeroActionButton(
                    label = strings.actionShuffle,
                    icon = ShioriIcons.Shuffle,
                    onClick = { onShuffleAll(tracks) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (showSortBar) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
        }

        if (tracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(top = 12.dp)) { emptyState() }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 132.dp)
            ) {
                itemsIndexed(tracks, key = { _, it -> it.uri }) { index, track ->
                    SharedTrackRow(
                        track = track,
                        isCurrent = currentTrackUri == track.uri,
                        isFavorite = track.uri in favoriteUris,
                        onToggleFavorite = { onToggleFavorite(track.uri) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        playlists = playlists,
                        onAddToPlaylist = { pid -> onAddToPlaylist(pid, track.uri) },
                        onOpenAlbum = onOpenAlbumByName,
                        onClick = { onPlayTrack(track, tracks) }
                    )
                    if (index < tracks.lastIndex) {
                        FlamingoDivider(startIndent = 78.dp)
                    }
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
    val hPad = contentHorizontalPadding()
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<MediaPlaylist?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = hPad),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FlamingoHeroActionButton(
            label = strings.playlistNew,
            icon = ShioriIcons.Add,
            onClick = { showCreateDialog = true },
            modifier = Modifier.widthIn(min = 190.dp)
        )

        if (playlists.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.playlistEmpty,
                    fontSize = 15.5.sp,
                    color = colors.textSecondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 132.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    val hoverSource = remember { MutableInteractionSource() }
                    val hovered by hoverSource.collectIsHoveredAsState()
                    val rowShape = remember { FlamingoRoundedCornerShape(14.dp) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(
                                if (hovered) colors.onBackground.copy(alpha = if (colors.isDark) 0.12f else 0.06f)
                                else colors.surfaceElevated,
                                rowShape
                            )
                            .hoverable(hoverSource)
                            .clickable { onOpenPlaylist(playlist) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ShioriCoverArt(
                            artworkUri = playlist.coverUri,
                            contentDescription = playlist.name,
                            cornerRadius = 10.dp,
                            placeholderIconSize = 26.dp,
                            modifier = Modifier.size(60.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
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
    onOpenAlbumByName: (String) -> Unit,
    onRemoveTrack: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val hPad = contentHorizontalPadding()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = hPad, end = hPad, top = 16.dp, bottom = 132.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "pl_back") {
            BackRowButton(label = strings.navPlaylists, onClick = onBack)
        }
        item(key = "pl_hero") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                val coverShape = remember { FlamingoRoundedCornerShape(16.dp) }
                ShioriCoverArt(
                    artworkUri = playlist.coverUri,
                    contentDescription = playlist.name,
                    cornerRadius = 16.dp,
                    placeholderIconSize = 52.dp,
                    modifier = Modifier
                        .size(196.dp)
                        .shadow(14.dp, coverShape, spotColor = Color.Black.copy(alpha = 0.22f))
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = playlist.name,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = colors.onBackground
                    )
                    Text(
                        text = strings.songsCountFormat(tracks.size),
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                    if (tracks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FlamingoHeroActionButton(
                                label = strings.actionPlay,
                                icon = ShioriIcons.Play,
                                onClick = { onPlayTrack(tracks.first(), tracks) },
                                modifier = Modifier.weight(1f)
                            )
                            FlamingoHeroActionButton(
                                label = strings.actionShuffle,
                                icon = ShioriIcons.Shuffle,
                                onClick = { onShufflePlaylist(tracks) },
                                modifier = Modifier.weight(1f)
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
                    Text(strings.playlistNoTracks, fontSize = 15.sp, color = colors.textSecondary)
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
                    onOpenAlbum = onOpenAlbumByName,
                    onRemoveFromPlaylist = { onRemoveTrack(track.uri) },
                    onClick = { onPlayTrack(track, tracks) }
                )
                if (idx < tracks.lastIndex) {
                    FlamingoDivider(startIndent = 54.dp)
                }
            }
        }
    }
}

@Composable
fun SharedAlbumsGridView(
    albums: List<MediaAlbum>,
    onAlbumClick: (MediaAlbum) -> Unit,
    onQuickPlayAlbum: (MediaAlbum) -> Unit,
    emptyState: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalShioriStrings.current
    val hPad = contentHorizontalPadding()
    var query by remember { mutableStateOf("") }

    if (albums.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(hPad)) { emptyState() }
        return
    }

    val filtered = remember(albums, query) {
        val q = query.trim()
        if (q.isEmpty()) albums else albums.filter {
            it.name.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true)
        }
    }

    val paneWidth = LocalStablePaneWidthDp.current
    val fallbackWidth = LocalWindowMetrics.current.widthDp
    val layout = remember(paneWidth, fallbackWidth, hPad) {
        val w = if (paneWidth.value.isFinite()) paneWidth else fallbackWidth
        calculateAdaptiveImageLayout(
            containerWidth = w,
            startPadding = hPad,
            endPadding = hPad,
            minImageSize = 178.dp,
            spacing = 22.dp
        )
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FlamingoSearchBar(
            query = query,
            onQueryChange = { query = it },
            placeholder = strings.searchAlbumsHint,
            modifier = Modifier
                .padding(horizontal = hPad)
                .widthIn(max = 540.dp)
                .fillMaxWidth()
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(layout.itemCount.coerceAtLeast(2)),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = hPad, end = hPad, top = 4.dp, bottom = 132.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            items(filtered, key = { it.name }) { album ->
                FlamingoArtworkTile(
                    artworkUri = album.artworkUri,
                    title = album.name,
                    subtitle = "${album.artist} · ${strings.songsCountFormat(album.trackCount)}",
                    onClick = { onAlbumClick(album) },
                    onQuickPlay = { onQuickPlayAlbum(album) }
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
    val hPad = contentHorizontalPadding()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = hPad, end = hPad, top = 16.dp, bottom = 132.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "album_back") {
            BackRowButton(label = strings.navAlbums, onClick = onBack)
        }
        item(key = "album_hero") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                val coverShape = remember { FlamingoRoundedCornerShape(16.dp) }
                ShioriCoverArt(
                    artworkUri = album.artworkUri,
                    contentDescription = album.name,
                    cornerRadius = 16.dp,
                    placeholderIconSize = 56.dp,
                    modifier = Modifier
                        .size(204.dp)
                        .shadow(16.dp, coverShape, spotColor = Color.Black.copy(alpha = 0.22f))
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = album.name,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = colors.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = album.artist,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )
                    Text(
                        text = "${strings.songsCountFormat(tracks.size)} · ${formatSharedDurationMs(album.totalDurationMs)}",
                        fontSize = 13.5.sp,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FlamingoHeroActionButton(
                            label = strings.actionPlay,
                            icon = ShioriIcons.Play,
                            onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } },
                            modifier = Modifier.weight(1f)
                        )
                        FlamingoHeroActionButton(
                            label = strings.actionShuffle,
                            icon = ShioriIcons.Shuffle,
                            onClick = { onShuffleAlbum(tracks) },
                            modifier = Modifier.weight(1f)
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
                showAlbumColumn = false,
                onClick = { onPlayTrack(track, tracks) }
            )
            if (idx < tracks.lastIndex) {
                FlamingoDivider(startIndent = 54.dp)
            }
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
    val hPad = contentHorizontalPadding()
    var query by remember { mutableStateOf("") }

    if (artists.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(hPad)) { emptyState() }
        return
    }

    val filtered = remember(artists, query) {
        val q = query.trim()
        if (q.isEmpty()) artists else artists.filter { it.name.contains(q, ignoreCase = true) }
    }

    val paneWidth = LocalStablePaneWidthDp.current
    val fallbackWidth = LocalWindowMetrics.current.widthDp
    val layout = remember(paneWidth, fallbackWidth, hPad) {
        val w = if (paneWidth.value.isFinite()) paneWidth else fallbackWidth
        calculateAdaptiveImageLayout(
            containerWidth = w,
            startPadding = hPad,
            endPadding = hPad,
            minImageSize = 156.dp,
            spacing = 22.dp
        )
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FlamingoSearchBar(
            query = query,
            onQueryChange = { query = it },
            placeholder = strings.searchArtistsHint,
            modifier = Modifier
                .padding(horizontal = hPad)
                .widthIn(max = 540.dp)
                .fillMaxWidth()
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(layout.itemCount.coerceAtLeast(2)),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = hPad, end = hPad, top = 4.dp, bottom = 132.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            items(filtered, key = { it.name }) { artist ->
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
                        placeholderIconSize = 38.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                    )
                    Text(
                        text = artist.name,
                        fontSize = 15.sp,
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
    onOpenAlbumByName: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val hPad = contentHorizontalPadding()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = hPad, end = hPad, top = 16.dp, bottom = 132.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "artist_back") {
            BackRowButton(label = strings.navArtists, onClick = onBack)
        }
        item(key = "artist_hero") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShioriCoverArt(
                    artworkUri = artist.artworkUri,
                    contentDescription = artist.name,
                    shape = CircleShape,
                    placeholderIconSize = 48.dp,
                    modifier = Modifier.size(144.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = artist.name,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = colors.onBackground
                    )
                    Text(
                        text = strings.songsCountFormat(tracks.size),
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FlamingoHeroActionButton(
                            label = strings.actionPlayAll,
                            icon = ShioriIcons.Play,
                            onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } },
                            modifier = Modifier.weight(1f)
                        )
                        FlamingoHeroActionButton(
                            label = strings.actionShuffle,
                            icon = ShioriIcons.Shuffle,
                            onClick = { onShuffleArtist(tracks) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        item(key = "artist_div") { FlamingoDivider(startIndent = 0.dp) }
        itemsIndexed(tracks, key = { _, t -> t.uri }) { idx, track ->
            SharedTrackRow(
                track = track,
                isCurrent = currentTrackUri == track.uri,
                isFavorite = track.uri in favoriteUris,
                onToggleFavorite = { onToggleFavorite(track.uri) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                playlists = playlists,
                onAddToPlaylist = { pid -> onAddToPlaylist(pid, track.uri) },
                onOpenAlbum = onOpenAlbumByName,
                onClick = { onPlayTrack(track, tracks) }
            )
            if (idx < tracks.lastIndex) {
                FlamingoDivider(startIndent = 78.dp)
            }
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
            fontSize = 15.5.sp,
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

package com.asahi.shiori.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.components.FlamingoSearchBar
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.TitleBarActionPill
import com.asahi.shiori.ui.components.TrackListItem
import com.asahi.shiori.ui.components.rememberPlatformHapticTick
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlinx.coroutines.delay

/**
 * Single-source Shiori track list screen shared across Android, DeX, and Desktop.
 */
@Composable
fun TrackListContent(
    title: String,
    tracks: List<MediaTrack>,
    currentTrackUri: String?,
    onPlayTrack: (track: MediaTrack, queue: List<MediaTrack>, allTracks: List<MediaTrack>, fromSearch: Boolean) -> Unit,
    onPlayShuffled: (List<MediaTrack>) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    enableSort: Boolean = false,
    sortOrder: SongSortOrder = SongSortOrder.TITLE,
    sortDescending: Boolean = false,
    onSelectSortOrder: (SongSortOrder) -> Unit = {},
    onSelectSortDescending: (Boolean) -> Unit = {},
    isFavoritesScreen: Boolean = false,
    favoriteUris: Set<String> = emptySet(),
    playlists: List<MediaPlaylist> = emptyList(),
    onRemoveFromPlaylist: ((String) -> Unit)? = null,
    onToggleFavorite: ((String) -> Unit)? = null,
    onPlayNext: ((MediaTrack) -> Unit)? = null,
    onAddToQueue: ((MediaTrack) -> Unit)? = null,
    onAddToPlaylist: ((Long, String) -> Unit)? = null,
    onOpenAlbum: ((String) -> Unit)? = null,
    emptyText: String? = null,
    emptyState: (@Composable () -> Unit)? = null
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    var query by rememberSaveable(title) { mutableStateOf("") }
    var showSortMenu by remember { mutableStateOf(false) }

    val filteredTracks = remember(tracks, query) {
        val q = query.trim()
        if (q.isEmpty()) {
            tracks
        } else {
            tracks.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.artist.contains(q, ignoreCase = true) ||
                    it.album.contains(q, ignoreCase = true)
            }
        }
    }

    val hasAnyItemMenu = onRemoveFromPlaylist != null ||
        onToggleFavorite != null ||
        onPlayNext != null ||
        onAddToQueue != null ||
        (onAddToPlaylist != null && playlists.isNotEmpty()) ||
        onOpenAlbum != null

    FlamingoListScreen(
        title = title,
        subTitle = strings.songsCountFormat(filteredTracks.size),
        onBack = onBack,
        modifier = modifier,
        rightActions = if (enableSort) {
            {
                Box {
                    TitleBarActionPill(
                        icon = ShioriIcons.MoreHoriz,
                        contentDescription = "Sort",
                        onClick = { showSortMenu = !showSortMenu }
                    )
                    FloatingSortMenu(
                        visible = showSortMenu,
                        currentOrder = sortOrder,
                        descending = sortDescending,
                        onSelectOrder = { order ->
                            onSelectSortOrder(order)
                            showSortMenu = false
                        },
                        onSelectDescending = { desc ->
                            onSelectSortDescending(desc)
                            showSortMenu = false
                        },
                        onDismiss = { showSortMenu = false }
                    )
                }
            }
        } else null,
        searchBar = {
            FlamingoSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = strings.searchSongsHint,
                modifier = Modifier
                    .padding(horizontal = 18.dp)
                    .padding(top = 5.dp, bottom = 8.dp)
            )
        },
        headerActions = {
            if (filteredTracks.isNotEmpty()) {
                PlayShuffleActionRow(
                    onPlay = {
                        onPlayTrack(
                            filteredTracks.first(),
                            filteredTracks,
                            tracks,
                            query.isNotBlank()
                        )
                    },
                    onShuffle = { onPlayShuffled(filteredTracks) },
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .padding(top = 6.dp, bottom = 14.dp)
                )
            }
        }
    ) {
        if (filteredTracks.isEmpty()) {
            item(key = "tracks_empty") {
                if (tracks.isEmpty() && emptyState != null) {
                    emptyState()
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = emptyText ?: strings.emptyTracks,
                            fontSize = 15.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = filteredTracks,
                key = { _, it -> it.uri }
            ) { index, track ->
                val uriStr = track.uri
                var showItemMenu by remember { mutableStateOf(false) }

                TrackListItem(
                    track = track,
                    isCurrent = currentTrackUri == uriStr,
                    onClick = {
                        onPlayTrack(
                            track,
                            filteredTracks,
                            tracks,
                            query.isNotBlank()
                        )
                    },
                    trailing = if (hasAnyItemMenu) {
                        {
                            Box {
                                IconButton(
                                    onClick = { showItemMenu = true },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = ShioriIcons.MoreVert,
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showItemMenu,
                                    onDismissRequest = { showItemMenu = false },
                                    containerColor = colors.cardBackground
                                ) {
                                    if (onPlayNext != null) {
                                        DropdownMenuItem(
                                            text = { Text(strings.actionPlayNext, color = colors.onBackground) },
                                            leadingIcon = {
                                                Icon(ShioriIcons.PlaylistPlay, null, tint = colors.onBackground)
                                            },
                                            onClick = {
                                                showItemMenu = false
                                                onPlayNext(track)
                                            }
                                        )
                                    }
                                    if (onAddToQueue != null) {
                                        DropdownMenuItem(
                                            text = { Text(strings.actionAddToQueue, color = colors.onBackground) },
                                            leadingIcon = {
                                                Icon(ShioriIcons.QueueMusic, null, tint = colors.onBackground)
                                            },
                                            onClick = {
                                                showItemMenu = false
                                                onAddToQueue(track)
                                            }
                                        )
                                    }
                                    if (onOpenAlbum != null && track.album.isNotBlank()) {
                                        DropdownMenuItem(
                                            text = { Text(strings.actionGoToAlbum, color = colors.onBackground) },
                                            leadingIcon = {
                                                Icon(ShioriIcons.Album, null, tint = colors.onBackground)
                                            },
                                            onClick = {
                                                showItemMenu = false
                                                onOpenAlbum(track.album)
                                            }
                                        )
                                    }
                                    if (onAddToPlaylist != null && playlists.isNotEmpty()) {
                                        playlists.forEach { pl ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "${strings.actionAddToPlaylist} · ${pl.name}",
                                                        color = colors.onBackground
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(ShioriIcons.PlaylistAdd, null, tint = colors.onBackground)
                                                },
                                                onClick = {
                                                    showItemMenu = false
                                                    onAddToPlaylist(pl.id, uriStr)
                                                }
                                            )
                                        }
                                    }
                                    if (onRemoveFromPlaylist != null) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = strings.actionRemoveFromPlaylist,
                                                    color = colors.primary
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = ShioriIcons.DeleteOutline,
                                                    contentDescription = null,
                                                    tint = colors.primary
                                                )
                                            },
                                            onClick = {
                                                showItemMenu = false
                                                onRemoveFromPlaylist(uriStr)
                                            }
                                        )
                                    }
                                    if (onToggleFavorite != null) {
                                        val isFav = isFavoritesScreen || uriStr in favoriteUris
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (isFav) strings.actionUnfavorite else strings.actionFavorite,
                                                    color = if (isFav) colors.primary else colors.onBackground
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = if (isFav) ShioriIcons.FavoriteBorder else ShioriIcons.Favorite,
                                                    contentDescription = null,
                                                    tint = colors.primary
                                                )
                                            },
                                            onClick = {
                                                showItemMenu = false
                                                onToggleFavorite(uriStr)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    } else null
                )
                if (index < filteredTracks.lastIndex) {
                    FlamingoDivider(startIndent = 84.dp)
                }
            }
        }
    }
}

@Composable
private fun FloatingSortMenu(
    visible: Boolean,
    currentOrder: SongSortOrder,
    descending: Boolean,
    onSelectOrder: (SongSortOrder) -> Unit,
    onSelectDescending: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val density = LocalDensity.current
    val hapticTick = rememberPlatformHapticTick()
    val cardShape = remember { FlamingoRoundedCornerShape(14.dp) }

    var keepPopup by remember { mutableStateOf(visible) }
    var showContent by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            keepPopup = true
            delay(16L)
            showContent = true
        } else {
            showContent = false
            delay(260L)
            keepPopup = false
        }
    }

    if (!keepPopup) return

    val offsetPx = remember(density) {
        with(density) { IntOffset(-8.dp.roundToPx(), 38.dp.roundToPx()) }
    }

    Popup(
        alignment = Alignment.TopEnd,
        offset = offsetPx,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        AnimatedVisibility(
            visible = showContent,
            enter = fadeIn(tween(180)) + scaleIn(
                initialScale = 0.618f,
                transformOrigin = TransformOrigin(0.92f, 0.05f),
                animationSpec = spring(
                    dampingRatio = 0.7f,
                    stiffness = 340f,
                    visibilityThreshold = 0.0001f
                )
            ),
            exit = fadeOut(tween(150)) + scaleOut(
                targetScale = 0.618f,
                transformOrigin = TransformOrigin(0.92f, 0.05f),
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = 420f
                )
            )
        ) {
            Column(
                modifier = Modifier
                    .width(216.dp)
                    .shadow(
                        elevation = 16.dp,
                        shape = cardShape,
                        ambientColor = Color.Black.copy(alpha = 0.25f),
                        spotColor = Color.Black.copy(alpha = 0.28f)
                    )
                    .clip(cardShape)
                    .background(colors.cardBackground)
                    .border(0.6.dp, colors.divider, cardShape)
            ) {
                val options = listOf(
                    SongSortOrder.TITLE to strings.sortTitle,
                    SongSortOrder.ARTIST to strings.sortArtist,
                    SongSortOrder.DURATION to strings.sortDuration,
                    SongSortOrder.MODIFIED_DATE to strings.sortModified
                )
                options.forEachIndexed { idx, (order, label) ->
                    SortMenuRow(
                        label = label,
                        selected = currentOrder == order,
                        onClick = {
                            hapticTick()
                            onSelectOrder(order)
                        }
                    )
                    if (idx < options.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.5.dp)
                                .background(colors.divider)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(colors.groupedBackground)
                )
                SortMenuRow(
                    label = strings.sortAscending,
                    selected = !descending,
                    onClick = {
                        hapticTick()
                        onSelectDescending(false)
                    }
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(colors.divider)
                )
                SortMenuRow(
                    label = strings.sortDescending,
                    selected = descending,
                    onClick = {
                        hapticTick()
                        onSelectDescending(true)
                    }
                )
            }
        }
    }
}

@Composable
private fun SortMenuRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            color = if (selected) colors.primary else colors.onBackground,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = ShioriIcons.Check,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun PlayShuffleActionRow(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val shape = remember { FlamingoRoundedCornerShape(12.dp) }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(shape)
                .background(colors.surfaceElevated)
                .clickable(onClick = onPlay),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = ShioriIcons.ButtonPlay,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = strings.actionPlay,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(shape)
                .background(colors.surfaceElevated)
                .clickable(onClick = onShuffle),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = ShioriIcons.ButtonShuffle,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = strings.actionShuffle,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary
            )
        }
    }
}

package com.asahi.shiori.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.components.FlamingoSearchBar
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.components.TitleBarActionPill
import com.asahi.shiori.ui.components.TrackListItem
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme

@Composable
fun TrackListScreen(
    title: String,
    tracks: List<Track>,
    enableSort: Boolean,
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    playlistId: Long? = null,
    isFavorites: Boolean = false
) {
    val colors = FlamingoTheme.colors
    val settings by viewModel.settings.collectAsState()
    val currentTrackUri by viewModel.currentTrackUri.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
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

    FlamingoListScreen(
        title = title,
        subTitle = stringResource(id = R.string.page_library_album_desc, filteredTracks.size),
        onBack = onBack,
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
                        currentOrder = settings.songSortOrder,
                        descending = settings.sortDescending,
                        onSelectOrder = { order ->
                            viewModel.setSortOrder(order)
                            showSortMenu = false
                        },
                        onSelectDescending = { desc ->
                            viewModel.setSortDescending(desc)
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
                placeholder = stringResource(id = R.string.page_library_search_songs),
                modifier = Modifier
                    .padding(horizontal = 18.dp)
                    .padding(top = 5.dp, bottom = 8.dp)
            )
        },
        headerActions = {
            if (filteredTracks.isNotEmpty()) {
                PlayShuffleActionRow(
                    onPlay = {
                        viewModel.playTrack(
                            track = filteredTracks.first(),
                            queue = filteredTracks,
                            allTracks = tracks,
                            fromSearch = query.isNotBlank()
                        )
                    },
                    onShuffle = { viewModel.playShuffled(filteredTracks) },
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .padding(top = 6.dp, bottom = 14.dp)
                )
            }
        }
    ) {
        if (filteredTracks.isEmpty()) {
            item(key = "tracks_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(id = R.string.page_library_empty_tracks),
                        fontSize = 15.sp,
                        color = colors.textSecondary
                    )
                }
            }
        } else {
            itemsIndexed(
                items = filteredTracks,
                key = { _, it -> it.uri.toString() }
            ) { index, track ->
                val uriStr = track.uri.toString()
                var showItemMenu by remember { mutableStateOf(false) }
                val hasMenu = playlistId != null || isFavorites

                TrackListItem(
                    track = track,
                    isCurrent = currentTrackUri == uriStr,
                    onClick = {
                        viewModel.playTrack(
                            track = track,
                            queue = filteredTracks,
                            allTracks = tracks,
                            fromSearch = query.isNotBlank()
                        )
                    },
                    trailing = if (hasMenu) {
                        {
                            Box {
                                IconButton(
                                    onClick = { showItemMenu = true },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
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
                                    if (playlistId != null) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(id = R.string.playlist_remove_track),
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
                                                viewModel.removeTrackFromPlaylist(playlistId, uriStr)
                                            }
                                        )
                                    }
                                    if (isFavorites) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(id = R.string.nowplaying_more_fav_remove),
                                                    color = colors.primary
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.FavoriteBorder,
                                                    contentDescription = null,
                                                    tint = colors.primary
                                                )
                                            },
                                            onClick = {
                                                showItemMenu = false
                                                viewModel.toggleFavorite(uriStr)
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
    val view = LocalView.current
    val density = LocalDensity.current
    val hapticEnabled = LocalHapticEnabled.current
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
                    SongSortOrder.TITLE to R.string.normal_button_sort_by_name,
                    SongSortOrder.ARTIST to R.string.normal_button_sort_by_artist,
                    SongSortOrder.DURATION to R.string.normal_button_sort_by_duration,
                    SongSortOrder.MODIFIED_DATE to R.string.normal_button_sort_by_date
                )
                options.forEachIndexed { idx, (order, labelRes) ->
                    SortMenuRow(
                        label = stringResource(id = labelRes),
                        selected = currentOrder == order,
                        onClick = {
                            FlamingoHaptics.tick(view, hapticEnabled)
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
                    label = stringResource(id = R.string.normal_button_sort_ascending),
                    selected = !descending,
                    onClick = {
                        FlamingoHaptics.tick(view, hapticEnabled)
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
                    label = stringResource(id = R.string.normal_button_sort_descending),
                    selected = descending,
                    onClick = {
                        FlamingoHaptics.tick(view, hapticEnabled)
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
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
internal fun PlayShuffleActionRow(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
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
                painter = painterResource(id = R.drawable.button_icon_play),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(id = R.string.normal_button_play),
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
                painter = painterResource(id = R.drawable.button_icon_shuffle),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(id = R.string.normal_button_shuffle),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary
            )
        }
    }
}

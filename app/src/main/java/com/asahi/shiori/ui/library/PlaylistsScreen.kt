package com.asahi.shiori.ui.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.Playlist
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.isSpecified
import com.asahi.shiori.ui.components.FlamingoGridScreen
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.calculateAdaptiveImageLayout

@Composable
fun PlaylistsScreen(
    onBack: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenPlaylist: (Long, String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val playlists by viewModel.playlists.collectAsState()
    val favoriteTracks by viewModel.favoriteTracks.collectAsState()
    val colors = FlamingoTheme.colors

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }

    val stablePaneWidth = LocalStablePaneWidthDp.current
    val effectivePaneWidth = if (stablePaneWidth.isSpecified) stablePaneWidth else LocalWindowMetrics.current.widthDp
    val useGrid = effectivePaneWidth >= 600.dp

    if (useGrid) {
        val columns = remember(effectivePaneWidth) {
            calculateAdaptiveImageLayout(
                containerWidth = effectivePaneWidth,
                startPadding = 20.dp,
                endPadding = 20.dp,
                minImageSize = 152.dp,
                spacing = 16.dp
            ).itemCount.coerceAtLeast(3)
        }
        val cardShape = remember { FlamingoRoundedCornerShape(10.dp) }
        val artShape = remember { FlamingoRoundedCornerShape(9.dp) }

        FlamingoGridScreen(
            title = stringResource(id = R.string.page_library_playlists),
            onBack = onBack,
            columns = columns,
            horizontalPadding = 20.dp,
            horizontalSpacing = 16.dp,
            verticalSpacing = 20.dp
        ) {
            item(key = "playlist_create_grid") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .clickable { showCreateDialog = true }
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.placeholder_playlist_new),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(artShape)
                            .hairlineBorder(artShape)
                    )
                    Spacer(modifier = Modifier.height(7.dp))
                    Text(
                        text = stringResource(id = R.string.page_library_playlists_add_title),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item(key = "playlist_favorites_grid") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .clickable(onClick = onOpenFavorites)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.placeholder_playlist_default),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(artShape)
                            .hairlineBorder(artShape)
                    )
                    Spacer(modifier = Modifier.height(7.dp))
                    Text(
                        text = stringResource(id = R.string.page_library_playlists_fav_title),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(id = R.string.page_library_playlists_music_total, favoriteTracks.size),
                        fontSize = 12.5.sp,
                        color = colors.textSecondary,
                        maxLines = 1
                    )
                }
            }

            gridItems(
                items = playlists,
                key = { it.id }
            ) { playlist ->
                var menuExpanded by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .clickable { onOpenPlaylist(playlist.id, playlist.name) }
                ) {
                    FlamingoCoverImage(
                        uri = playlist.coverUri,
                        cornerRadius = 9.dp,
                        quality = CoverQuality.MEDIUM,
                        placeholderRes = R.drawable.placeholder_playlist_default,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(id = R.string.page_library_playlists_music_total, playlist.trackCount),
                                fontSize = 12.5.sp,
                                color = colors.textSecondary,
                                maxLines = 1
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                containerColor = colors.cardBackground
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(id = R.string.action_rename), color = colors.onBackground) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = null,
                                            tint = colors.onBackground
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        renameTarget = playlist
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(id = R.string.playlist_delete), color = colors.primary) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = ShioriIcons.DeleteOutline,
                                            contentDescription = null,
                                            tint = colors.primary
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        deleteTarget = playlist
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        FlamingoListScreen(
            title = stringResource(id = R.string.page_library_playlists),
            onBack = onBack
        ) {
            item(key = "playlist_create") {
                val thumbShape = remember { FlamingoRoundedCornerShape(5.dp) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                        .clickable { showCreateDialog = true }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.placeholder_playlist_new),
                        contentDescription = null,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(thumbShape)
                            .hairlineBorder(thumbShape)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = stringResource(id = R.string.page_library_playlists_add_title),
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
                FlamingoDivider(startIndent = 98.dp)
            }

            item(key = "playlist_favorites") {
                val thumbShape = remember { FlamingoRoundedCornerShape(5.dp) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                        .clickable(onClick = onOpenFavorites)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.placeholder_playlist_default),
                        contentDescription = null,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(thumbShape)
                            .hairlineBorder(thumbShape)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = R.string.page_library_playlists_fav_title),
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(id = R.string.page_library_playlists_music_total, favoriteTracks.size),
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    }
                    Icon(
                        painter = painterResource(id = R.drawable.ic_action_next),
                        contentDescription = null,
                        tint = colors.onBackground,
                        modifier = Modifier
                            .height(13.dp)
                            .alpha(0.30f)
                    )
                }
                FlamingoDivider(startIndent = 98.dp)
            }

            if (playlists.isEmpty()) {
                item(key = "playlist_empty_hint") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 42.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(id = R.string.page_library_empty_playlists),
                            fontSize = 14.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                items(
                    items = playlists,
                    key = { it.id }
                ) { playlist ->
                    var menuExpanded by remember { mutableStateOf(false) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp)
                            .clickable { onOpenPlaylist(playlist.id, playlist.name) }
                            .padding(start = 20.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FlamingoCoverImage(
                            uri = playlist.coverUri,
                            cornerRadius = 5.dp,
                            quality = CoverQuality.THUMB,
                            placeholderRes = R.drawable.placeholder_playlist_default,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(id = R.string.page_library_playlists_music_total, playlist.trackCount),
                                fontSize = 13.sp,
                                color = colors.textSecondary
                            )
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                containerColor = colors.cardBackground
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(id = R.string.action_rename), color = colors.onBackground) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = null,
                                            tint = colors.onBackground
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        renameTarget = playlist
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(id = R.string.playlist_delete), color = colors.primary) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = ShioriIcons.DeleteOutline,
                                            contentDescription = null,
                                            tint = colors.primary
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        deleteTarget = playlist
                                    }
                                )
                            }
                        }
                    }
                    FlamingoDivider(startIndent = 98.dp)
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = stringResource(id = R.string.playlist_create_title),
            initialName = "",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                viewModel.createPlaylist(name)
                showCreateDialog = false
            }
        )
    }

    renameTarget?.let { target ->
        PlaylistNameDialog(
            title = stringResource(id = R.string.playlist_rename_title),
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                viewModel.renamePlaylist(target.id, newName)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = colors.cardBackground,
            title = {
                Text(
                    text = stringResource(id = R.string.playlist_delete),
                    color = colors.onBackground,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = stringResource(id = R.string.playlist_delete_confirm, target.name),
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePlaylist(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text(stringResource(id = R.string.action_delete), color = colors.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(id = R.string.action_cancel), color = colors.textSecondary)
                }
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
    val colors = FlamingoTheme.colors
    var text by rememberSaveable(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.cardBackground,
        title = {
            Text(
                text = title,
                color = colors.onBackground,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (text.isNotBlank()) onConfirm(text.trim())
                    }
                ),
                placeholder = {
                    Text(
                        text = stringResource(id = R.string.playlist_name_placeholder),
                        color = colors.textSecondary
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            val canConfirm = text.isNotBlank()
            TextButton(
                enabled = canConfirm,
                onClick = { onConfirm(text.trim()) }
            ) {
                Text(
                    text = stringResource(id = R.string.action_confirm),
                    color = colors.primary.copy(alpha = if (canConfirm) 1f else 0.38f)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.action_cancel), color = colors.textSecondary)
            }
        }
    )
}

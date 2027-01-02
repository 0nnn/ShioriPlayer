package com.asahi.shiori.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGridScreen
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.components.ShioriCoverArt
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.screens.LocalWorkspaceShortcutController
import com.asahi.shiori.ui.screens.RegisterWorkspaceModal
import com.asahi.shiori.ui.screens.rememberSyncedTextFieldState
import com.asahi.shiori.ui.screens.workspaceTextInputFocus
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.calculateAdaptiveImageLayout

/**
 * Single-source Shiori playlists screen (adaptive grid/list) shared across Android, DeX, and Desktop.
 */
@Composable
fun PlaylistsContent(
    playlists: List<MediaPlaylist>,
    favoriteCount: Int,
    onOpenFavorites: () -> Unit,
    onOpenPlaylist: (MediaPlaylist) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<MediaPlaylist?>(null) }
    var deleteTarget by remember { mutableStateOf<MediaPlaylist?>(null) }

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
            title = strings.navPlaylists,
            onBack = onBack,
            columns = columns,
            horizontalPadding = 20.dp,
            horizontalSpacing = 16.dp,
            verticalSpacing = 20.dp,
            modifier = modifier
        ) {
            item(key = "playlist_create_grid") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .clickable { showCreateDialog = true }
                ) {
                    PlaylistArtPlaceholder(
                        icon = ShioriIcons.PlaylistPlaceholderNew,
                        tint = colors.primary,
                        shape = artShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                    )
                    Spacer(modifier = Modifier.height(7.dp))
                    Text(
                        text = strings.playlistNew,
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
                    PlaylistArtPlaceholder(
                        icon = ShioriIcons.PlaylistPlaceholderDefault,
                        tint = colors.textSecondary.copy(alpha = 0.55f),
                        shape = artShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                    )
                    Spacer(modifier = Modifier.height(7.dp))
                    Text(
                        text = strings.navFavorites,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = strings.songsCountFormat(favoriteCount),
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
                        .clickable { onOpenPlaylist(playlist) }
                ) {
                    ShioriCoverArt(
                        artworkUri = playlist.coverUri,
                        contentDescription = playlist.name,
                        cornerRadius = 9.dp,
                        placeholderIcon = ShioriIcons.PlaylistPlaceholderDefault,
                        placeholderIconSize = 64.dp,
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
                                text = strings.songsCountFormat(playlist.trackCount),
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
                                    imageVector = ShioriIcons.MoreVert,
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
                                    text = { Text(strings.actionRename, color = colors.onBackground) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = ShioriIcons.Edit,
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
                                    text = { Text(strings.actionDelete, color = colors.primary) },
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
            title = strings.navPlaylists,
            onBack = onBack,
            modifier = modifier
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
                    PlaylistArtPlaceholder(
                        icon = ShioriIcons.PlaylistPlaceholderNew,
                        tint = colors.primary,
                        shape = thumbShape,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = strings.playlistNew,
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
                    PlaylistArtPlaceholder(
                        icon = ShioriIcons.PlaylistPlaceholderDefault,
                        tint = colors.textSecondary.copy(alpha = 0.55f),
                        shape = thumbShape,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.navFavorites,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = strings.songsCountFormat(favoriteCount),
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    }
                    Icon(
                        imageVector = ShioriIcons.ActionNext,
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
                            text = strings.playlistEmpty,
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
                            .clickable { onOpenPlaylist(playlist) }
                            .padding(start = 20.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShioriCoverArt(
                            artworkUri = playlist.coverUri,
                            contentDescription = playlist.name,
                            cornerRadius = 5.dp,
                            placeholderIcon = ShioriIcons.PlaylistPlaceholderDefault,
                            placeholderIconSize = 36.dp,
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
                                text = strings.songsCountFormat(playlist.trackCount),
                                fontSize = 13.sp,
                                color = colors.textSecondary
                            )
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(
                                    imageVector = ShioriIcons.MoreVert,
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
                                    text = { Text(strings.actionRename, color = colors.onBackground) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = ShioriIcons.Edit,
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
                                    text = { Text(strings.actionDelete, color = colors.primary) },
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
            title = strings.playlistNew,
            initialName = "",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                onCreatePlaylist(name)
                showCreateDialog = false
            }
        )
    }

    renameTarget?.let { target ->
        PlaylistNameDialog(
            title = strings.playlistRenameTitle,
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRenamePlaylist(target.id, newName)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        RegisterWorkspaceModal()
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = colors.cardBackground,
            title = {
                Text(
                    text = strings.actionDelete,
                    color = colors.onBackground,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = strings.playlistDeleteConfirmFormat(target.name),
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePlaylist(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text(strings.actionDelete, color = colors.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(strings.actionCancel, color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun PlaylistArtPlaceholder(
    icon: ImageVector,
    tint: Color,
    shape: Shape,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.surfaceElevated, shape)
            .hairlineBorder(shape, color = borderColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.fillMaxSize()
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
    val strings = LocalShioriStrings.current
    val shortcutController = LocalWorkspaceShortcutController.current
    RegisterWorkspaceModal()
    var text by rememberSaveable(initialName) { mutableStateOf(initialName) }
    val (fieldValue, onFieldValueChange) = rememberSyncedTextFieldState(text) { text = it }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = !shortcutController.isImeComposing),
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
                value = fieldValue,
                onValueChange = onFieldValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (fieldValue.composition == null && text.isNotBlank()) onConfirm(text.trim())
                    }
                ),
                placeholder = {
                    Text(
                        text = strings.playlistNameHint,
                        color = colors.textSecondary
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .workspaceTextInputFocus(composing = fieldValue.composition != null)
            )
        },
        confirmButton = {
            val canConfirm = text.isNotBlank()
            TextButton(
                enabled = canConfirm,
                onClick = { onConfirm(text.trim()) }
            ) {
                Text(
                    text = strings.actionConfirm,
                    color = colors.primary.copy(alpha = if (canConfirm) 1f else 0.38f)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.actionCancel, color = colors.textSecondary)
            }
        }
    )
}

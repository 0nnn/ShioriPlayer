package com.asahi.shiori.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.ui.navigation.AppDestination
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

/**
 * Collapsible iPadOS-style tablet sidebar & collapsed floating top capsule.
 *
 * Architecture and sidebar shortcut layout are inspired by `SonifyTabletSidebarContent.kt`
 * and `SonifyAdaptiveSidebar.kt` in XiaoZhi0729/Sonify (https://github.com/XiaoZhi0729/Sonify).
 */
private data class SidebarShortcut(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val destination: AppDestination,
    val isSelected: Boolean
)

@Composable
fun ShioriTabletSidebar(
    selectedTab: HomeTab,
    isHomeRoot: Boolean,
    activeRouteKey: String?,
    onSelectTab: (HomeTab) -> Unit,
    onNavigateDestination: (AppDestination) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    var query by rememberSaveable { mutableStateOf("") }
    var libraryExpanded by rememberSaveable { mutableStateOf(true) }

    val homeLabel = stringResource(id = R.string.page_home_title)
    val libraryLabel = stringResource(id = R.string.page_library_title)
    val songsLabel = stringResource(id = R.string.page_library_songs)
    val albumsLabel = stringResource(id = R.string.page_library_albums)
    val artistsLabel = stringResource(id = R.string.page_library_artists)
    val playlistsLabel = stringResource(id = R.string.page_library_playlists)
    val favLabel = stringResource(id = R.string.page_library_playlists_fav_title)
    val recentLabel = stringResource(id = R.string.home_recently_played_title)
    val settingsLabel = stringResource(id = R.string.page_settings_title)

    val shortcuts = remember(
        songsLabel, albumsLabel, artistsLabel, playlistsLabel, favLabel, recentLabel, activeRouteKey
    ) {
        listOf(
            SidebarShortcut(
                id = "songs",
                label = songsLabel,
                icon = ShioriIcons.MusicNote,
                destination = AppDestination.AllSongs,
                isSelected = activeRouteKey == AppDestination.AllSongs::class.qualifiedName
            ),
            SidebarShortcut(
                id = "albums",
                label = albumsLabel,
                icon = ShioriIcons.Album,
                destination = AppDestination.Albums,
                isSelected = activeRouteKey == AppDestination.Albums::class.qualifiedName ||
                    activeRouteKey == AppDestination.AlbumDetail::class.qualifiedName
            ),
            SidebarShortcut(
                id = "artists",
                label = artistsLabel,
                icon = Icons.Rounded.Person,
                destination = AppDestination.Artists,
                isSelected = activeRouteKey == AppDestination.Artists::class.qualifiedName ||
                    activeRouteKey == AppDestination.ArtistDetail::class.qualifiedName
            ),
            SidebarShortcut(
                id = "playlists",
                label = playlistsLabel,
                icon = ShioriIcons.PlaylistPlay,
                destination = AppDestination.Playlists,
                isSelected = activeRouteKey == AppDestination.Playlists::class.qualifiedName ||
                    activeRouteKey == AppDestination.PlaylistDetail::class.qualifiedName
            ),
            SidebarShortcut(
                id = "favorites",
                label = favLabel,
                icon = Icons.Rounded.Favorite,
                destination = AppDestination.Favorites,
                isSelected = activeRouteKey == AppDestination.Favorites::class.qualifiedName
            ),
            SidebarShortcut(
                id = "recent",
                label = recentLabel,
                icon = ShioriIcons.History,
                destination = AppDestination.RecentlyPlayed,
                isSelected = activeRouteKey == AppDestination.RecentlyPlayed::class.qualifiedName
            )
        )
    }

    val trimmedQuery = query.trim()
    val showHome = trimmedQuery.isEmpty() || homeLabel.contains(trimmedQuery, ignoreCase = true)
    val showLibrary = trimmedQuery.isEmpty() || libraryLabel.contains(trimmedQuery, ignoreCase = true)
    val filteredShortcuts = remember(shortcuts, trimmedQuery) {
        if (trimmedQuery.isEmpty()) shortcuts
        else shortcuts.filter { it.label.contains(trimmedQuery, ignoreCase = true) }
    }
    val showSettings = trimmedQuery.isEmpty() || settingsLabel.contains(trimmedQuery, ignoreCase = true)

    val isSettingsSelected = activeRouteKey?.contains("Settings") == true ||
        activeRouteKey == AppDestination.About::class.qualifiedName ||
        activeRouteKey == AppDestination.LibraryOverview::class.qualifiedName

    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(if (colors.isDark) Color(0xFF121214) else Color(0xFFF3F3F7))
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 10.dp)
        ) {
            // Top bar: App title + collapse toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.app_name),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = colors.onBackground,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colors.onBackground.copy(alpha = if (colors.isDark) 0.08f else 0.06f))
                        .clickable {
                            FlamingoHaptics.tick(view, hapticEnabled)
                            onCollapse()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = ShioriIcons.ViewSidebar,
                        contentDescription = stringResource(id = R.string.sidebar_hide),
                        tint = colors.onBackground.copy(alpha = 0.78f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Compact filter field
            SidebarFilterField(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(id = R.string.sidebar_search_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 3.dp)
            )

            Spacer(modifier = Modifier.height(5.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (showHome) {
                    item(key = "tab_home") {
                        SidebarNavRow(
                            label = homeLabel,
                            selected = isHomeRoot && selectedTab == HomeTab.HOME,
                            leading = { tint ->
                                Icon(
                                    painter = painterResource(id = R.drawable.shiori_icon),
                                    contentDescription = homeLabel,
                                    tint = tint,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                FlamingoHaptics.tick(view, hapticEnabled)
                                onSelectTab(HomeTab.HOME)
                            }
                        )
                    }
                }
                if (showLibrary) {
                    item(key = "tab_library") {
                        SidebarNavRow(
                            label = libraryLabel,
                            selected = isHomeRoot && selectedTab == HomeTab.LIBRARY,
                            leading = { tint ->
                                Icon(
                                    imageVector = ShioriIcons.LibraryMusic,
                                    contentDescription = libraryLabel,
                                    tint = tint,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                FlamingoHaptics.tick(view, hapticEnabled)
                                onSelectTab(HomeTab.LIBRARY)
                            }
                        )
                    }
                }

                if (filteredShortcuts.isNotEmpty()) {
                    item(key = "header_library") {
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (libraryExpanded) 0f else -90f,
                            label = "sidebar_lib_chevron"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 11.dp, bottom = 3.dp, start = 8.dp, end = 6.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    libraryExpanded = !libraryExpanded
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = libraryLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = ShioriIcons.ExpandMore,
                                contentDescription = null,
                                tint = colors.textSecondary.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .rotate(chevronRotation)
                            )
                        }
                    }

                    if (libraryExpanded || trimmedQuery.isNotEmpty()) {
                        items(filteredShortcuts, key = { "shortcut_${it.id}" }) { item ->
                            SidebarNavRow(
                                label = item.label,
                                selected = item.isSelected,
                                leading = { tint ->
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label,
                                        tint = tint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    FlamingoHaptics.tick(view, hapticEnabled)
                                    onNavigateDestination(item.destination)
                                }
                            )
                        }
                    }
                }

                if (showSettings) {
                    item(key = "header_settings") {
                        Text(
                            text = settingsLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(top = 11.dp, bottom = 3.dp, start = 8.dp)
                        )
                    }
                    item(key = "row_settings") {
                        SidebarNavRow(
                            label = settingsLabel,
                            selected = isSettingsSelected,
                            leading = { tint ->
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = settingsLabel,
                                    tint = tint,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                FlamingoHaptics.tick(view, hapticEnabled)
                                onNavigateDestination(AppDestination.SettingsMain)
                            }
                        )
                    }
                }
            }
        }

        // Hairline vertical separator
        Box(
            modifier = Modifier
                .width(0.5.dp)
                .fillMaxHeight()
                .background(colors.divider)
        )
    }
}

@Composable
private fun SidebarFilterField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val shape = remember { FlamingoRoundedCornerShape(9.dp) }
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .background(colors.onBackground.copy(alpha = if (colors.isDark) 0.08f else 0.06f))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = colors.textSecondary.copy(alpha = 0.72f),
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 12.5.sp,
                    color = colors.textSecondary.copy(alpha = 0.72f),
                    maxLines = 1
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 12.5.sp,
                    color = colors.onBackground
                ),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = colors.textSecondary.copy(alpha = 0.72f),
                modifier = Modifier
                    .size(15.dp)
                    .clickable { onQueryChange("") }
            )
        }
    }
}

@Composable
private fun SidebarNavRow(
    label: String,
    selected: Boolean,
    leading: @Composable (tint: Color) -> Unit,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val shape = remember { FlamingoRoundedCornerShape(9.dp) }
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
        } else {
            Color.Transparent
        },
        label = "sidebar_row_bg"
    )
    val contentTint by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackground.copy(alpha = 0.84f),
        label = "sidebar_row_tint"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading(if (selected) colors.primary else colors.primary.copy(alpha = 0.85f))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = contentTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Floating top glass navigation capsule & sidebar expand button shown on tablets when
 * the left sidebar is collapsed (inspired by iPadOS 18 / XiaoZhi0729/Sonify).
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun ShioriTabletCollapsedTopBar(
    selectedTab: HomeTab,
    showTabCapsule: Boolean,
    onSelectTab: (HomeTab) -> Unit,
    onExpandSidebar: () -> Unit,
    hazeState: HazeState?,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val density = LocalDensity.current
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    val barBlurEnabled = LocalBarBlurEnabled.current
    val shadowPx = with(density) { 8.dp.toPx() }
    val borderCol = if (colors.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .height(38.dp)
    ) {
        // Sidebar expand toggle: placed at top-start on root tabs, or top-end on detail pages so Back is unobstructed
        Box(
            modifier = Modifier
                .align(if (showTabCapsule) Alignment.CenterStart else Alignment.CenterEnd)
                .size(34.dp)
                .graphicsLayer {
                    shadowElevation = shadowPx
                    spotShadowColor = Color.Black.copy(alpha = if (colors.isDark) 0.32f else 0.12f)
                    shape = CircleShape
                    clip = true
                }
                .background(
                    colors.cardBackground.copy(
                        alpha = if (barBlurEnabled && hazeState != null) 0.60f else 0.94f
                    )
                )
                .then(
                    if (barBlurEnabled && hazeState != null) {
                        Modifier.hazeEffect(
                            state = hazeState,
                            style = HazeMaterials.regular(colors.cardBackground).copy(blurRadius = 28.dp)
                        )
                    } else {
                        Modifier
                    }
                )
                .hairlineBorder(CircleShape, color = borderCol)
                .clickable {
                    FlamingoHaptics.tick(view, hapticEnabled)
                    onExpandSidebar()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = ShioriIcons.ViewSidebar,
                contentDescription = stringResource(id = R.string.sidebar_show),
                tint = colors.onBackground.copy(alpha = 0.85f),
                modifier = Modifier.size(17.dp)
            )
        }

        // Centered floating Home / Library switcher pill on root screens
        AnimatedVisibility(
            visible = showTabCapsule,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            val selectedIndex = if (selectedTab == HomeTab.HOME) 0f else 1f
            val indicatorFraction by animateFloatAsState(
                targetValue = selectedIndex,
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                label = "tablet_top_pill_x"
            )
            Box(
                modifier = Modifier
                    .width(192.dp)
                    .height(36.dp)
                    .graphicsLayer {
                        shadowElevation = shadowPx
                        spotShadowColor = Color.Black.copy(alpha = if (colors.isDark) 0.34f else 0.12f)
                        shape = CircleShape
                        clip = true
                    }
                    .background(
                        colors.cardBackground.copy(
                            alpha = if (barBlurEnabled && hazeState != null) 0.60f else 0.94f
                        )
                    )
            ) {
                if (barBlurEnabled && hazeState != null) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeEffect(
                                state = hazeState,
                                style = HazeMaterials.regular(colors.cardBackground).copy(blurRadius = 28.dp)
                            )
                    )
                }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .hairlineBorder(CircleShape, color = borderCol)
                        .padding(3.dp)
                ) {
                    val slotW = maxWidth / 2f
                    Box(
                        modifier = Modifier
                            .offset(x = slotW * indicatorFraction)
                            .width(slotW)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f))
                    )
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TabletTopPillItem(
                            label = stringResource(id = R.string.page_home_title),
                            selected = selectedTab == HomeTab.HOME,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                FlamingoHaptics.tick(view, hapticEnabled)
                                onSelectTab(HomeTab.HOME)
                            }
                        )
                        TabletTopPillItem(
                            label = stringResource(id = R.string.page_library_title),
                            selected = selectedTab == HomeTab.LIBRARY,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                FlamingoHaptics.tick(view, hapticEnabled)
                                onSelectTab(HomeTab.LIBRARY)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletTopPillItem(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val tint by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackground.copy(alpha = 0.68f),
        label = "tablet_top_pill_tint"
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}

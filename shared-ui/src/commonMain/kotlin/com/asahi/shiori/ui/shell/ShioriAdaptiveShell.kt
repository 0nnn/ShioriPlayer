package com.asahi.shiori.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.strings.ShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.ShioriWindowMetrics
import com.asahi.shiori.ui.theme.computeAdaptiveSidebarWidth

/**
 * Shared top-level navigation destinations used across Samsung DeX, Android Tablets,
 * and Desktop (Windows / Linux).
 */
enum class ShioriNavDestination {
    HOME,
    ALL_SONGS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
    FAVORITES,
    RECENTLY_PLAYED,
    SETTINGS
}

@Immutable
data class ShioriShellLabels(
    val appTitle: String,
    val librarySection: String,
    val home: String,
    val allSongs: String,
    val albums: String,
    val artists: String,
    val playlists: String,
    val favorites: String,
    val recentlyPlayed: String,
    val settings: String,
    val collapseSidebar: String,
    val expandSidebar: String
) {
    fun titleFor(destination: ShioriNavDestination): String = when (destination) {
        ShioriNavDestination.HOME -> home
        ShioriNavDestination.ALL_SONGS -> allSongs
        ShioriNavDestination.ALBUMS -> albums
        ShioriNavDestination.ARTISTS -> artists
        ShioriNavDestination.PLAYLISTS -> playlists
        ShioriNavDestination.FAVORITES -> favorites
        ShioriNavDestination.RECENTLY_PLAYED -> recentlyPlayed
        ShioriNavDestination.SETTINGS -> settings
    }

    companion object {
        fun from(strings: ShioriStrings): ShioriShellLabels = ShioriShellLabels(
            appTitle = strings.appName,
            librarySection = strings.navLibrarySection,
            home = strings.navHome,
            allSongs = strings.navSongs,
            albums = strings.navAlbums,
            artists = strings.navArtists,
            playlists = strings.navPlaylists,
            favorites = strings.navFavorites,
            recentlyPlayed = strings.navRecentlyPlayed,
            settings = strings.navSettings,
            collapseSidebar = strings.sidebarCollapse,
            expandSidebar = strings.sidebarExpand
        )
    }
}

private val CompactRailWidthDp = 72.dp

/**
 * Unified adaptive shell shared by Desktop (Windows / Linux) and large-screen Android (DeX / Tablet).
 * Mirrors Android's [ShioriTabletSidebar] visual language while avoiding duplicate Home/Library roots.
 */
@Composable
fun ShioriAdaptiveShell(
    selectedDestination: ShioriNavDestination,
    onSelectDestination: (ShioriNavDestination) -> Unit,
    modifier: Modifier = Modifier,
    labels: ShioriShellLabels? = null,
    useGroupedBackground: Boolean = selectedDestination == ShioriNavDestination.SETTINGS,
    sidebarFooter: (@Composable () -> Unit)? = null,
    floatingBottomBar: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val effectiveLabels = labels ?: remember(strings) { ShioriShellLabels.from(strings) }
    var sidebarExpanded by rememberSaveable { mutableStateOf(true) }
    val paneBackground = if (useGroupedBackground) colors.groupedBackground else colors.background

    Surface(
        modifier = modifier.fillMaxSize(),
        color = paneBackground
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val windowMetrics = remember(maxWidth, maxHeight) {
                ShioriWindowMetrics(widthDp = maxWidth, heightDp = maxHeight)
            }
            val useSidebar = windowMetrics.useTabletSidebar
            val useRail = !useSidebar && windowMetrics.widthDp >= 560.dp
            val fullSidebarWidth = remember(windowMetrics.widthDp, windowMetrics.heightDp) {
                computeAdaptiveSidebarWidth(windowMetrics.widthDp, windowMetrics.heightDp)
            }
            val animatedSidebarWidth by animateDpAsState(
                targetValue = if (useSidebar && sidebarExpanded) fullSidebarWidth else 0.dp,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
                label = "shiori_adaptive_sidebar_width"
            )
            val stablePaneWidthDp = remember(
                windowMetrics.widthDp,
                useSidebar,
                useRail,
                sidebarExpanded,
                fullSidebarWidth
            ) {
                val sideInset = when {
                    useSidebar && sidebarExpanded -> fullSidebarWidth
                    useRail -> CompactRailWidthDp
                    else -> 0.dp
                }
                (windowMetrics.widthDp - sideInset).coerceAtLeast(320.dp)
            }

            CompositionLocalProvider(
                LocalWindowMetrics provides windowMetrics,
                LocalStablePaneWidthDp provides stablePaneWidthDp
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useSidebar && animatedSidebarWidth > 1.dp) {
                        Box(
                            modifier = Modifier
                                .width(animatedSidebarWidth)
                                .fillMaxHeight()
                                .clipToBounds()
                        ) {
                            ShioriSharedSidebar(
                                selected = selectedDestination,
                                onSelect = onSelectDestination,
                                onCollapse = { sidebarExpanded = false },
                                labels = effectiveLabels,
                                footer = sidebarFooter,
                                modifier = Modifier.width(fullSidebarWidth)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .fillMaxHeight()
                                .background(colors.divider)
                        )
                    } else if (useRail) {
                        ShioriCompactRail(
                            selected = selectedDestination,
                            onSelect = onSelectDestination,
                            labels = effectiveLabels
                        )
                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .fillMaxHeight()
                                .background(colors.divider)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(paneBackground)
                    ) {
                        content()

                        if (useSidebar && !sidebarExpanded) {
                            SidebarExpandChip(
                                contentDescription = effectiveLabels.expandSidebar,
                                onClick = { sidebarExpanded = true },
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 18.dp, top = 16.dp)
                            )
                        }

                        if (floatingBottomBar != null) {
                            floatingBottomBar()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShioriSharedSidebar(
    selected: ShioriNavDestination,
    onSelect: (ShioriNavDestination) -> Unit,
    onCollapse: () -> Unit,
    labels: ShioriShellLabels,
    footer: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val sidebarBg = if (colors.isDark) Color(0xFF121214) else Color(0xFFF3F3F7)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(sidebarBg)
            .padding(horizontal = 12.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = ShioriIcons.ShioriMark,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = labels.appTitle,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(colors.onBackground.copy(alpha = if (colors.isDark) 0.08f else 0.06f))
                    .clickable(onClick = onCollapse),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = ShioriIcons.ViewSidebar,
                    contentDescription = labels.collapseSidebar,
                    tint = colors.onBackground.copy(alpha = 0.78f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SidebarNavItem(
                label = labels.home,
                icon = ShioriIcons.ShioriMark,
                selected = selected == ShioriNavDestination.HOME,
                onClick = { onSelect(ShioriNavDestination.HOME) }
            )

            Spacer(modifier = Modifier.height(10.dp))
            SidebarSectionHeader(labels.librarySection)
            SidebarNavItem(
                label = labels.allSongs,
                icon = ShioriIcons.MusicNote,
                selected = selected == ShioriNavDestination.ALL_SONGS,
                onClick = { onSelect(ShioriNavDestination.ALL_SONGS) }
            )
            SidebarNavItem(
                label = labels.albums,
                icon = ShioriIcons.Album,
                selected = selected == ShioriNavDestination.ALBUMS,
                onClick = { onSelect(ShioriNavDestination.ALBUMS) }
            )
            SidebarNavItem(
                label = labels.artists,
                icon = ShioriIcons.Person,
                selected = selected == ShioriNavDestination.ARTISTS,
                onClick = { onSelect(ShioriNavDestination.ARTISTS) }
            )
            SidebarNavItem(
                label = labels.playlists,
                icon = ShioriIcons.PlaylistPlay,
                selected = selected == ShioriNavDestination.PLAYLISTS,
                onClick = { onSelect(ShioriNavDestination.PLAYLISTS) }
            )
            SidebarNavItem(
                label = labels.favorites,
                icon = ShioriIcons.Favorite,
                selected = selected == ShioriNavDestination.FAVORITES,
                onClick = { onSelect(ShioriNavDestination.FAVORITES) }
            )
            SidebarNavItem(
                label = labels.recentlyPlayed,
                icon = ShioriIcons.History,
                selected = selected == ShioriNavDestination.RECENTLY_PLAYED,
                onClick = { onSelect(ShioriNavDestination.RECENTLY_PLAYED) }
            )

            Spacer(modifier = Modifier.height(10.dp))
            SidebarSectionHeader(labels.settings)
            SidebarNavItem(
                label = labels.settings,
                icon = ShioriIcons.Settings,
                selected = selected == ShioriNavDestination.SETTINGS,
                onClick = { onSelect(ShioriNavDestination.SETTINGS) }
            )
        }

        if (footer != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(colors.divider)
            )
            Spacer(modifier = Modifier.height(10.dp))
            footer()
        }
    }
}

@Composable
private fun SidebarSectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = FlamingoTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

@Composable
private fun SidebarNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val itemShape = remember { FlamingoRoundedCornerShape(10.dp) }
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
        } else {
            Color.Transparent
        },
        label = "sidebar_item_bg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackground.copy(alpha = 0.86f),
        label = "sidebar_item_text"
    )
    val iconTint = if (selected) colors.primary else colors.primary.copy(alpha = 0.85f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(itemShape)
            .background(bgColor, itemShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ShioriCompactRail(
    selected: ShioriNavDestination,
    onSelect: (ShioriNavDestination) -> Unit,
    labels: ShioriShellLabels
) {
    val colors = FlamingoTheme.colors
    val railBg = if (colors.isDark) Color(0xFF121214) else Color(0xFFF3F3F7)
    val railItems = remember {
        listOf(
            ShioriNavDestination.HOME to ShioriIcons.ShioriMark,
            ShioriNavDestination.ALL_SONGS to ShioriIcons.MusicNote,
            ShioriNavDestination.ALBUMS to ShioriIcons.Album,
            ShioriNavDestination.PLAYLISTS to ShioriIcons.PlaylistPlay,
            ShioriNavDestination.FAVORITES to ShioriIcons.Favorite,
            ShioriNavDestination.SETTINGS to ShioriIcons.Settings
        )
    }

    Column(
        modifier = Modifier
            .width(CompactRailWidthDp)
            .fillMaxHeight()
            .background(railBg)
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        railItems.forEach { (dest, icon) ->
            val isSelected = dest == selected
            val shape = remember { FlamingoRoundedCornerShape(12.dp) }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(shape)
                    .background(
                        if (isSelected) colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
                        else Color.Transparent
                    )
                    .clickable { onSelect(dest) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = labels.titleFor(dest),
                    tint = if (isSelected) colors.primary else colors.textSecondary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

@Composable
private fun SidebarExpandChip(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(colors.cardBackground)
            .hairlineBorder(CircleShape, color = borderColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = ShioriIcons.ViewSidebar,
            contentDescription = contentDescription,
            tint = colors.onBackground,
            modifier = Modifier.size(18.dp)
        )
    }
}

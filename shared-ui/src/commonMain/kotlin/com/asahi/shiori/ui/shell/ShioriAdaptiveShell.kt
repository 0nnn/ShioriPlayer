package com.asahi.shiori.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.screens.rememberSyncedTextFieldState
import com.asahi.shiori.ui.screens.workspaceTextInputFocus
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.strings.ShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.ShioriMotion
import com.asahi.shiori.ui.theme.ShioriWindowMetrics
import com.asahi.shiori.ui.theme.computeAdaptiveSidebarWidth
import kotlin.math.roundToInt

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
    val filterHint: String,
    val collapseSidebar: String = "",
    val expandSidebar: String = ""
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
            filterHint = strings.sidebarFilterHint,
            collapseSidebar = strings.sidebarCollapse,
            expandSidebar = strings.sidebarExpand
        )
    }
}

internal enum class WorkspaceNavigation { MENU, SHORT_RAIL, RAIL, SIDEBAR }

internal fun ShioriWindowMetrics.workspaceNavigation(): WorkspaceNavigation = when {
    useTabletSidebar -> WorkspaceNavigation.SIDEBAR
    // Five 44 dp targets, four 8 dp gaps, 36 dp padding and clearance for the player.
    !useCompactRail || heightDp < 384.dp -> WorkspaceNavigation.MENU
    heightDp < 570.dp -> WorkspaceNavigation.SHORT_RAIL
    else -> WorkspaceNavigation.RAIL
}

private val CompactRailWidthDp = 72.dp

/**
 * Unified adaptive shell shared by Desktop (Windows / Linux) and large-screen Android (DeX / Tablet).
 * Features the Shiori「栞」liquid bookmark indicator, clean non-collapsible sidebar (automatically
 * adapting to compact rail on narrow windows), and a full-window centered floating bottom bar slot.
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
    val paneBackground = if (useGroupedBackground) colors.groupedBackground else colors.background

    Surface(
        modifier = modifier.fillMaxSize(),
        color = paneBackground
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val windowMetrics = remember(maxWidth, maxHeight) {
                ShioriWindowMetrics(widthDp = maxWidth, heightDp = maxHeight)
            }
            val navigation = windowMetrics.workspaceNavigation()
            val sideInset = when (navigation) {
                WorkspaceNavigation.SIDEBAR -> computeAdaptiveSidebarWidth(maxWidth, maxHeight)
                WorkspaceNavigation.RAIL, WorkspaceNavigation.SHORT_RAIL -> CompactRailWidthDp
                WorkspaceNavigation.MENU -> 0.dp
            }
            val stablePaneWidthDp = (maxWidth - sideInset).coerceAtLeast(320.dp)

            CompositionLocalProvider(
                LocalWindowMetrics provides windowMetrics,
                LocalStablePaneWidthDp provides stablePaneWidthDp
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (navigation == WorkspaceNavigation.SIDEBAR) {
                            ShioriSharedSidebar(
                                selected = selectedDestination,
                                onSelect = onSelectDestination,
                                labels = effectiveLabels,
                                footer = sidebarFooter,
                                modifier = Modifier.width(sideInset)
                            )
                            Box(
                                modifier = Modifier
                                    .width(0.5.dp)
                                    .fillMaxHeight()
                                    .background(colors.divider)
                            )
                        } else if (navigation != WorkspaceNavigation.MENU) {
                            ShioriCompactRail(
                                short = navigation == WorkspaceNavigation.SHORT_RAIL,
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

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(paneBackground)
                        ) {
                            if (navigation == WorkspaceNavigation.MENU) {
                                CompactHeader(selectedDestination, onSelectDestination, effectiveLabels)
                            }
                            Box(Modifier.weight(1f).fillMaxWidth(), content = content)
                        }
                    }

                    // Overlay floating bar at full-window scope so Alignment.BottomCenter
                    // aligns visually to the geometric center of the entire window.
                    if (floatingBottomBar != null) {
                        floatingBottomBar()
                    }
                }
            }
        }
    }
}

private val ShioriNavDestination.icon: ImageVector
    get() = when (this) {
        ShioriNavDestination.HOME -> ShioriIcons.ShioriMark
        ShioriNavDestination.ALL_SONGS -> ShioriIcons.MusicNote
        ShioriNavDestination.ALBUMS -> ShioriIcons.Album
        ShioriNavDestination.ARTISTS -> ShioriIcons.Person
        ShioriNavDestination.PLAYLISTS -> ShioriIcons.PlaylistPlay
        ShioriNavDestination.FAVORITES -> ShioriIcons.Favorite
        ShioriNavDestination.RECENTLY_PLAYED -> ShioriIcons.History
        ShioriNavDestination.SETTINGS -> ShioriIcons.Settings
    }

@Composable
private fun CompactHeader(
    selected: ShioriNavDestination,
    onSelect: (ShioriNavDestination) -> Unit,
    labels: ShioriShellLabels
) {
    val colors = FlamingoTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            DestinationMenu(selected, onSelect, labels) { open ->
                Row(
                    Modifier.height(48.dp).clickable(onClick = open).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(selected.icon, null, Modifier.size(20.dp), tint = colors.primary)
                    Text(labels.titleFor(selected), Modifier.weight(1f, fill = false),
                        color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(ShioriIcons.ExpandMore, null, Modifier.size(18.dp), tint = colors.textSecondary)
                }
            }
        }
        Box(
            Modifier.size(48.dp).clickable { onSelect(ShioriNavDestination.SETTINGS) },
            contentAlignment = Alignment.Center
        ) {
            Icon(ShioriIcons.Settings, labels.settings, Modifier.size(21.dp), tint = colors.primary)
        }
    }
}

@Composable
private fun DestinationMenu(
    selected: ShioriNavDestination,
    onSelect: (ShioriNavDestination) -> Unit,
    labels: ShioriShellLabels,
    trigger: @Composable (open: () -> Unit) -> Unit
) {
    val colors = FlamingoTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        trigger { expanded = true }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = colors.cardBackground
        ) {
            ShioriNavDestination.entries.forEach { destination ->
                val tint = if (selected == destination) colors.primary else colors.onBackground
                DropdownMenuItem(
                    text = { Text(labels.titleFor(destination), color = tint) },
                    leadingIcon = { Icon(destination.icon, null, Modifier.size(20.dp), tint = tint) },
                    onClick = {
                        expanded = false
                        onSelect(destination)
                    }
                )
            }
        }
    }
}

@Composable
private fun ShioriSharedSidebar(
    selected: ShioriNavDestination,
    onSelect: (ShioriNavDestination) -> Unit,
    labels: ShioriShellLabels,
    footer: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val density = LocalDensity.current
    val sidebarBg = if (colors.isDark) Color(0xFF121214) else Color(0xFFF3F3F7)
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var libraryExpanded by rememberSaveable { mutableStateOf(true) }
    val itemOffsets = remember { mutableStateMapOf<ShioriNavDestination, Float>() }

    val trimmed = filterQuery.trim()
    val visibleLibraryEntries = remember(labels, trimmed) {
        ShioriNavDestination.entries.filter {
            it != ShioriNavDestination.HOME && it != ShioriNavDestination.SETTINGS &&
                labels.titleFor(it).contains(trimmed, ignoreCase = true)
        }
    }
    val showHome = trimmed.isEmpty() || labels.home.contains(trimmed, ignoreCase = true)
    val showSettings = trimmed.isEmpty() || labels.settings.contains(trimmed, ignoreCase = true)

    val ribbonHeightPx = with(density) { 22.dp.toPx() }
    val rowHeightPx = with(density) { 40.dp.toPx() }
    val targetRibbonY = itemOffsets[selected]
    val animatedRibbonY by animateFloatAsState(
        targetValue = (targetRibbonY ?: 0f) + (rowHeightPx - ribbonHeightPx) / 2f,
        animationSpec = ShioriMotion.bookmarkRibbonSpring(),
        label = "shiori_bookmark_ribbon_y"
    )
    val showRibbon = targetRibbonY != null && (
        selected == ShioriNavDestination.HOME && showHome ||
            selected == ShioriNavDestination.SETTINGS && showSettings ||
            ((libraryExpanded || trimmed.isNotEmpty()) && selected in visibleLibraryEntries)
        )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(sidebarBg)
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        // Brand Header (clean, no redundant collapse toggle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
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

        // Compact Sidebar Filter Field
        SidebarFilterField(
            query = filterQuery,
            onQueryChange = { filterQuery = it },
            placeholder = labels.filterHint,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 4.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (showHome) {
                    SidebarNavItem(
                        label = labels.home,
                        icon = ShioriIcons.ShioriMark,
                        selected = selected == ShioriNavDestination.HOME,
                        onClick = { onSelect(ShioriNavDestination.HOME) },
                        modifier = Modifier.onGloballyPositioned { coords ->
                            itemOffsets[ShioriNavDestination.HOME] = coords.positionInParent().y
                        }
                    )
                }

                if (visibleLibraryEntries.isNotEmpty()) {
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (libraryExpanded || trimmed.isNotEmpty()) 0f else -90f,
                        animationSpec = ShioriMotion.navSpring(),
                        label = "sidebar_lib_chevron"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 4.dp, start = 10.dp, end = 6.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { libraryExpanded = !libraryExpanded },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = labels.librarySection,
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

                    if (libraryExpanded || trimmed.isNotEmpty()) {
                        visibleLibraryEntries.forEach { entry ->
                            SidebarNavItem(
                                label = labels.titleFor(entry),
                                icon = entry.icon,
                                selected = selected == entry,
                                onClick = { onSelect(entry) },
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    itemOffsets[entry] = coords.positionInParent().y
                                }
                            )
                        }
                    }
                }

                if (showSettings) {
                    Text(
                        text = labels.settings,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp, start = 10.dp)
                    )
                    SidebarNavItem(
                        label = labels.settings,
                        icon = ShioriIcons.Settings,
                        selected = selected == ShioriNavDestination.SETTINGS,
                        onClick = { onSelect(ShioriNavDestination.SETTINGS) },
                        modifier = Modifier.onGloballyPositioned { coords ->
                            itemOffsets[ShioriNavDestination.SETTINGS] = coords.positionInParent().y
                        }
                    )
                }
                // Let the last destination scroll above the floating player on small tablets.
                Spacer(Modifier.height(96.dp))
            }

            // 「栞」Liquid Bookmark Indicator gliding cleanly along active item
            if (showRibbon) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(0, animatedRibbonY.roundToInt()) }
                        .width(3.5.dp)
                        .height(22.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(colors.primary, colors.primary.copy(alpha = 0.82f))
                            )
                        )
                )
            }
        }

        if (footer != null) {
            Spacer(modifier = Modifier.height(10.dp))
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
private fun SidebarFilterField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val shape = remember { FlamingoRoundedCornerShape(10.dp) }
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .background(colors.onBackground.copy(alpha = if (colors.isDark) 0.08f else 0.06f))
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = ShioriIcons.Search,
            contentDescription = null,
            tint = colors.textSecondary.copy(alpha = 0.72f),
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            val (fieldValue, onFieldValueChange) = rememberSyncedTextFieldState(query, onQueryChange)
            if (fieldValue.text.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 13.sp,
                    color = colors.textSecondary.copy(alpha = 0.72f),
                    maxLines = 1
                )
            }
            BasicTextField(
                value = fieldValue,
                onValueChange = onFieldValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    color = colors.onBackground
                ),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .workspaceTextInputFocus(composing = fieldValue.composition != null)
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = ShioriIcons.Close,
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
private fun SidebarNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val hoverSource = remember { MutableInteractionSource() }
    val isHovered by hoverSource.collectIsHoveredAsState()
    val itemShape = remember { FlamingoRoundedCornerShape(10.dp) }

    val bgColor by animateColorAsState(
        targetValue = when {
            selected -> colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
            isHovered -> colors.onBackground.copy(alpha = if (colors.isDark) 0.07f else 0.05f)
            else -> Color.Transparent
        },
        animationSpec = ShioriMotion.lyricalTween(260),
        label = "sidebar_item_bg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackground.copy(alpha = 0.86f),
        animationSpec = ShioriMotion.lyricalTween(260),
        label = "sidebar_item_text"
    )
    val iconTint = if (selected) colors.primary else colors.primary.copy(alpha = 0.85f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(itemShape)
            .background(bgColor, itemShape)
            .hoverable(hoverSource)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 10.dp),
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
            fontSize = 14.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ShioriCompactRail(
    short: Boolean,
    selected: ShioriNavDestination,
    onSelect: (ShioriNavDestination) -> Unit,
    labels: ShioriShellLabels
) {
    val colors = FlamingoTheme.colors
    val railBg = if (colors.isDark) Color(0xFF121214) else Color(0xFFF3F3F7)
    val railItems = if (short) shortRailItems else ShioriNavDestination.entries

    Column(
        modifier = Modifier
            .width(CompactRailWidthDp)
            .fillMaxHeight()
            .background(railBg)
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        railItems.forEach { dest ->
            if (short && dest == ShioriNavDestination.SETTINGS) {
                DestinationMenu(selected, onSelect, labels) { open ->
                    RailButton(ShioriIcons.MoreHoriz, labels.librarySection, selected !in railItems, open)
                }
            }
            RailButton(dest.icon, labels.titleFor(dest), dest == selected) { onSelect(dest) }
        }
    }
}

private val shortRailItems = listOf(
    ShioriNavDestination.HOME,
    ShioriNavDestination.ALL_SONGS,
    ShioriNavDestination.ALBUMS,
    ShioriNavDestination.SETTINGS
)

@Composable
private fun RailButton(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = FlamingoTheme.colors
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(FlamingoRoundedCornerShape(12.dp))
            .background(
                if (selected) colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
                else Color.Transparent
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, Modifier.size(21.dp), tint = if (selected) colors.primary else colors.textSecondary)
    }
}

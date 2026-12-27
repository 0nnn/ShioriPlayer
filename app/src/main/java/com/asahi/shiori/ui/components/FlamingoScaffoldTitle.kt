package com.asahi.shiori.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInCirc
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalTopTabBarActive
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.ShioriWindowMetrics
import com.cormor.overscroll.core.overScrollVertical
import com.cormor.overscroll.core.rememberOverscrollFlingBehavior
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

/**
 * Dynamic bottom inset (mini-player + bottom navigation bar height + nav bar inset)
 * provided by `NowPlayingSheet`. Already includes system navigation bar height.
 */
val LocalBottomBarInset = compositionLocalOf { 0.dp }

/**
 * Whether frosted Haze blur effects are enabled for top/bottom bars.
 */
val LocalBarBlurEnabled = compositionLocalOf { false }

fun adaptiveTopBarHeight(metrics: ShioriWindowMetrics): Dp = when {
    !metrics.isLandscape -> 44.dp
    metrics.heightDp < 520.dp -> 34.dp
    else -> 38.dp
}

fun adaptiveTopBarTotalHeight(metrics: ShioriWindowMetrics): Dp = when {
    !metrics.isLandscape -> 48.dp
    metrics.heightDp < 520.dp -> 36.dp
    else -> 41.dp
}

private fun adaptiveContentTopPadding(
    metrics: ShioriWindowMetrics,
    isSecondary: Boolean,
    compactHeader: Boolean
): Dp {
    val barTotal = adaptiveTopBarTotalHeight(metrics)
    if (!metrics.isLandscape || compactHeader) return barTotal
    if (!isSecondary) {
        return if (metrics.heightDp < 520.dp) (barTotal - 4.dp) else (barTotal - 2.dp)
    }
    return if (metrics.heightDp < 520.dp) (barTotal - 6.dp) else (barTotal - 4.dp)
}

@Composable
fun FlamingoListScreen(
    title: String,
    modifier: Modifier = Modifier,
    subTitle: String? = null,
    onBack: (() -> Unit)? = null,
    rightIcon: ImageVector? = null,
    onRightIcon: (() -> Unit)? = null,
    rightActions: (@Composable RowScope.() -> Unit)? = null,
    searchBar: (@Composable () -> Unit)? = null,
    headerActions: (@Composable () -> Unit)? = null,
    backgroundColor: Color = FlamingoTheme.colors.background,
    compactHeader: Boolean = false,
    bottomPadding: Dp? = null,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit
) {
    val hazeState = remember(title) { HazeState() }
    val barBlurEnabled = LocalBarBlurEnabled.current
    val bottomInset = bottomPadding ?: LocalBottomBarInset.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val metrics = LocalWindowMetrics.current
    val isSecondary = onBack != null
    val contentTopPadding = adaptiveContentTopPadding(metrics, isSecondary, compactHeader)

    val titleAlpha = rememberListTitleAlpha(listState)
    val showSmallTitle = remember(listState, compactHeader) {
        derivedStateOf {
            if (compactHeader) true
            else titleAlpha.value <= 0f && listState.layoutInfo.visibleItemsInfo.isNotEmpty()
        }
    }
    val showBackdrop = remember(listState, compactHeader) {
        derivedStateOf {
            if (compactHeader) {
                listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8
            } else {
                showSmallTitle.value
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {
        LazyColumn(
            state = listState,
            flingBehavior = rememberOverscrollFlingBehavior { listState },
            contentPadding = PaddingValues(
                top = contentTopPadding,
                bottom = bottomInset
            ),
            modifier = Modifier
                .fillMaxSize()
                .then(if (barBlurEnabled) Modifier.hazeSource(hazeState) else Modifier)
                .overScrollVertical()
        ) {
            if (compactHeader) {
                item(key = "__flamingo_compact_spacer__") {
                    Spacer(modifier = Modifier.height(statusTop + 6.dp))
                }
            } else {
                item(key = "__flamingo_large_header__") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(statusTop))
                        LargeTitleItem(
                            title = title,
                            subTitle = subTitle,
                            rightIcon = rightIcon,
                            onRightIcon = onRightIcon,
                            alpha = titleAlpha,
                            grid = false,
                            isSecondary = isSecondary
                        )
                    }
                }
            }
            if (searchBar != null) {
                item(key = "__flamingo_search_bar__") {
                    searchBar()
                }
            }
            if (headerActions != null) {
                item(key = "__flamingo_header_actions__") {
                    headerActions()
                }
            }
            content()
        }

        FlamingoTitleBar(
            title = title,
            onBack = onBack,
            rightBarActions = rightActions,
            showSmallTitle = showSmallTitle,
            showBackdrop = showBackdrop,
            surfaceColor = backgroundColor,
            hazeState = hazeState
        )
    }
}

@Composable
fun FlamingoGridScreen(
    title: String,
    modifier: Modifier = Modifier,
    subTitle: String? = null,
    onBack: (() -> Unit)? = null,
    rightIcon: ImageVector? = null,
    onRightIcon: (() -> Unit)? = null,
    rightActions: (@Composable RowScope.() -> Unit)? = null,
    searchBar: (@Composable () -> Unit)? = null,
    columns: Int = 2,
    backgroundColor: Color = FlamingoTheme.colors.background,
    bottomPadding: Dp? = null,
    horizontalPadding: Dp = 18.dp,
    horizontalSpacing: Dp = 15.dp,
    verticalSpacing: Dp = 20.dp,
    gridState: LazyGridState = rememberLazyGridState(),
    content: LazyGridScope.() -> Unit
) {
    val hazeState = remember(title) { HazeState() }
    val barBlurEnabled = LocalBarBlurEnabled.current
    val bottomInset = bottomPadding ?: LocalBottomBarInset.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val metrics = LocalWindowMetrics.current
    val isSecondary = onBack != null
    val contentTopPadding = adaptiveContentTopPadding(metrics, isSecondary, compactHeader = false)

    val titleAlpha = rememberGridTitleAlpha(gridState)
    val showSmallTitle = remember(gridState) {
        derivedStateOf {
            titleAlpha.value <= 0f && gridState.layoutInfo.visibleItemsInfo.isNotEmpty()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns.coerceAtLeast(1)),
            state = gridState,
            flingBehavior = rememberOverscrollFlingBehavior { gridState },
            horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = contentTopPadding,
                bottom = bottomInset
            ),
            modifier = Modifier
                .fillMaxSize()
                .then(if (barBlurEnabled) Modifier.hazeSource(hazeState) else Modifier)
                .overScrollVertical()
        ) {
            item(
                key = "__flamingo_grid_header__",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(statusTop))
                    LargeTitleItem(
                        title = title,
                        subTitle = subTitle,
                        rightIcon = rightIcon,
                        onRightIcon = onRightIcon,
                        alpha = titleAlpha,
                        grid = true,
                        isSecondary = isSecondary
                    )
                }
            }
            if (searchBar != null) {
                item(
                    key = "__flamingo_grid_search__",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    searchBar()
                }
            }
            content()
        }

        FlamingoTitleBar(
            title = title,
            onBack = onBack,
            rightBarActions = rightActions,
            showSmallTitle = showSmallTitle,
            showBackdrop = showSmallTitle,
            surfaceColor = backgroundColor,
            hazeState = hazeState
        )
    }
}

@Composable
fun FlamingoColumnScreen(
    title: String,
    modifier: Modifier = Modifier,
    subTitle: String? = null,
    onBack: (() -> Unit)? = null,
    rightIcon: ImageVector? = null,
    onRightIcon: (() -> Unit)? = null,
    rightActions: (@Composable RowScope.() -> Unit)? = null,
    backgroundColor: Color = FlamingoTheme.colors.groupedBackground,
    compactHeader: Boolean = false,
    constrainMaxWidth: Boolean = true,
    bottomPadding: Dp? = null,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit
) {
    val hazeState = remember(title) { HazeState() }
    val barBlurEnabled = LocalBarBlurEnabled.current
    val bottomInset = bottomPadding ?: LocalBottomBarInset.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val metrics = LocalWindowMetrics.current
    val density = LocalDensity.current
    val headerThresholdPx = remember(density, metrics.isLandscape) {
        with(density) { (if (metrics.isLandscape) 48.dp else 72.dp).toPx() }
    }
    // All FlamingoColumnScreen instances are settings/secondary detail screens; keeping isSecondary = true
    // aligns master and detail baselines horizontally in two-pane Settings.
    val contentTopPadding = adaptiveContentTopPadding(metrics, isSecondary = true, compactHeader = compactHeader)

    val titleAlpha = remember(scrollState, headerThresholdPx) {
        derivedStateOf {
            (1f - (scrollState.value / headerThresholdPx) * 1.15f).coerceIn(0f, 1f)
        }
    }
    val showSmallTitle = remember(scrollState, compactHeader) {
        derivedStateOf {
            compactHeader || titleAlpha.value <= 0f
        }
    }
    val showBackdrop = remember(scrollState, compactHeader) {
        derivedStateOf {
            if (compactHeader) scrollState.value > 8 else showSmallTitle.value
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {
        val applyConstraint = constrainMaxWidth && metrics.widthDp >= 840.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (barBlurEnabled) Modifier.hazeSource(hazeState) else Modifier)
                .overScrollVertical()
                .verticalScroll(
                    state = scrollState,
                    flingBehavior = rememberOverscrollFlingBehavior { scrollState }
                )
                .padding(top = contentTopPadding, bottom = bottomInset),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (applyConstraint) Modifier.widthIn(max = 720.dp) else Modifier)
            ) {
                if (compactHeader) {
                    Spacer(modifier = Modifier.height(statusTop + 6.dp))
                } else {
                    Spacer(modifier = Modifier.height(statusTop))
                    LargeTitleItem(
                        title = title,
                        subTitle = subTitle,
                        rightIcon = rightIcon,
                        onRightIcon = onRightIcon,
                        alpha = titleAlpha,
                        grid = false,
                        isSecondary = true
                    )
                }
                content()
            }
        }

        FlamingoTitleBar(
            title = title,
            onBack = onBack,
            rightBarActions = rightActions,
            showSmallTitle = showSmallTitle,
            showBackdrop = showBackdrop,
            surfaceColor = backgroundColor,
            hazeState = hazeState
        )
    }
}

@Composable
private fun rememberListTitleAlpha(state: LazyListState): State<Float> {
    return remember(state) {
        derivedStateOf {
            val headerItem = state.layoutInfo.visibleItemsInfo.find { it.index == 0 }
                ?: return@derivedStateOf 0f
            val height = headerItem.size
            if (height <= 0) return@derivedStateOf 1f
            val offsetY = headerItem.offset
            if (offsetY + height <= 0) {
                0f
            } else {
                (1f + (offsetY.toFloat() / height) * 1.8f).coerceIn(0f, 1f)
            }
        }
    }
}

@Composable
private fun rememberGridTitleAlpha(state: LazyGridState): State<Float> {
    return remember(state) {
        derivedStateOf {
            val headerItem = state.layoutInfo.visibleItemsInfo.find { it.index == 0 }
                ?: return@derivedStateOf 0f
            val height = headerItem.size.height
            if (height <= 0) return@derivedStateOf 1f
            val offsetY = headerItem.offset.y
            if (offsetY + height <= 0) {
                0f
            } else {
                (1f + (offsetY.toFloat() / height) * 1.8f).coerceIn(0f, 1f)
            }
        }
    }
}

@Composable
private fun LargeTitleItem(
    title: String,
    subTitle: String?,
    rightIcon: ImageVector?,
    onRightIcon: (() -> Unit)?,
    alpha: State<Float>,
    grid: Boolean,
    isSecondary: Boolean = false
) {
    val colors = FlamingoTheme.colors
    val metrics = LocalWindowMetrics.current
    val isShortLandscape = metrics.isLandscape && metrics.heightDp < 520.dp

    val titleFontSize = when {
        !metrics.isLandscape -> 35.sp
        isSecondary && isShortLandscape -> 22.sp
        isSecondary -> 26.sp
        isShortLandscape -> 26.sp
        else -> 30.sp
    }
    val titleLineHeight = when {
        !metrics.isLandscape -> 40.sp
        isSecondary && isShortLandscape -> 26.sp
        isSecondary -> 30.sp
        isShortLandscape -> 30.sp
        else -> 34.sp
    }
    val topPadding = when {
        !metrics.isLandscape -> 8.dp
        isSecondary -> 0.dp
        isShortLandscape -> 2.dp
        else -> 4.dp
    }
    val bottomPadding = when {
        grid -> 0.dp
        !metrics.isLandscape -> 12.dp
        isShortLandscape -> 6.dp
        else -> 8.dp
    }
    val actionIconBoxSize = if (isShortLandscape) 32.dp else 36.dp
    val actionIconSize = if (isShortLandscape) 23.dp else 26.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (grid) 0.dp else 20.dp)
            .padding(top = topPadding, bottom = bottomPadding)
            .graphicsLayer {
                this.alpha = alpha.value
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = titleFontSize,
                fontWeight = FontWeight.Bold,
                lineHeight = titleLineHeight,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subTitle.isNullOrBlank()) {
                Text(
                    text = subTitle,
                    fontSize = if (metrics.isLandscape && isSecondary) 13.sp else 14.sp,
                    color = colors.onBackground,
                    modifier = Modifier
                        .alpha(0.5f)
                        .padding(horizontal = 2.5.dp)
                )
            }
        }

        if (rightIcon != null && onRightIcon != null) {
            Box(
                modifier = Modifier
                    .size(actionIconBoxSize)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onRightIcon
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = rightIcon,
                    contentDescription = null,
                    modifier = Modifier.size(actionIconSize),
                    tint = colors.primary
                )
            }
        }
    }
}

/**
 * Sole owner of top-bar Back navigation and right-bar action pills,
 * faithfully matching original Flamingo `TitleBar`.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun FlamingoTitleBar(
    title: String,
    onBack: (() -> Unit)?,
    rightBarActions: (@Composable RowScope.() -> Unit)? = null,
    showSmallTitle: State<Boolean>,
    showBackdrop: State<Boolean> = showSmallTitle,
    surfaceColor: Color = FlamingoTheme.colors.background,
    hazeState: HazeState? = null
) {
    val colors = FlamingoTheme.colors
    val barBlurEnabled = LocalBarBlurEnabled.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val metrics = LocalWindowMetrics.current
    val isShortLandscape = metrics.isLandscape && metrics.heightDp < 520.dp
    val topBarHeight = adaptiveTopBarHeight(metrics)
    val topBarTotalHeight = adaptiveTopBarTotalHeight(metrics)
    val barTopOffset = if (metrics.isLandscape) 1.dp else 3.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(statusTop + topBarTotalHeight)
    ) {
        AnimatedVisibility(
            visible = showBackdrop.value,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(120))
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (barBlurEnabled && hazeState != null) {
                            Modifier.hazeEffect(
                                state = hazeState,
                                style = HazeMaterials.thick(surfaceColor).copy(
                                    blurRadius = 32.dp,
                                    backgroundColor = surfaceColor,
                                    tints = listOf(dev.chrisbanes.haze.HazeTint(surfaceColor.copy(alpha = 0.7f)))
                                )
                            )
                        } else {
                            Modifier.background(surfaceColor)
                        }
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusTop + barTopOffset)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topBarHeight),
                contentAlignment = Alignment.CenterStart
            ) {
                if (onBack != null) {
                    Box(
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(topBarHeight.coerceIn(34.dp, 40.dp))
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onBack
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_back),
                            contentDescription = "Back",
                            modifier = Modifier.size(if (isShortLandscape) 15.dp else 17.dp),
                            tint = colors.primary
                        )
                    }
                }

                val topTabBarActive = LocalTopTabBarActive.current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topBarHeight)
                        .padding(horizontal = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showSmallTitle.value && !topTabBarActive,
                        enter = fadeIn(animationSpec = tween(120, easing = EaseOut)) +
                            expandVertically(
                                expandFrom = Alignment.Top,
                                clip = false,
                                animationSpec = tween(120, easing = EaseOut)
                            ),
                        exit = fadeOut(animationSpec = tween(120, easing = EaseInCirc)) +
                            shrinkVertically(
                                shrinkTowards = Alignment.Top,
                                clip = false,
                                animationSpec = tween(120, easing = EaseInCirc)
                            )
                    ) {
                        Text(
                            text = title,
                            fontSize = if (isShortLandscape) 15.5.sp else 17.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (rightBarActions != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        rightBarActions()
                    }
                }
            }

            AnimatedVisibility(
                visible = showBackdrop.value,
                enter = fadeIn(animationSpec = tween(120, easing = EaseOut)),
                exit = fadeOut(animationSpec = tween(120, easing = EaseInCirc))
            ) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(0.12f)
                        .height(0.8.dp)
                        .background(colors.onBackground)
                )
            }
        }
    }
}

/**
 * Translucent circular action button matching original Flamingo `TitleBarIcon`.
 */
@Composable
fun TitleBarActionPill(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    Box(
        modifier = modifier
            .padding(end = 8.dp)
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.Gray.copy(alpha = 0.20f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(17.dp),
            tint = colors.primary
        )
    }
}

@Composable
fun FlamingoSpacerBottom() {
    Spacer(modifier = Modifier.height(LocalBottomBarInset.current))
}

package com.asahi.shiori.ui.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.ui.components.FlamingoBottomBar
import com.asahi.shiori.ui.components.HomeTab
import com.asahi.shiori.ui.components.LocalBarBlurEnabled
import com.asahi.shiori.ui.components.LocalBottomBarInset
import com.asahi.shiori.ui.components.ShioriNavigationRail
import com.asahi.shiori.ui.components.ShioriTabletCollapsedTopBar
import com.asahi.shiori.ui.components.ShioriTabletSidebar
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.navigation.AppDestination
import com.asahi.shiori.ui.nowplaying.NowPlayingScreen
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalTopTabBarActive
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.computeAdaptiveSidebarWidth
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val MiniPlayerHeightDp = 62.dp
private val BottomBarHeightDp = 64.dp
private val MiniPlayerGapDp = 8.dp
private val CompactRailWidthDp = 70.5.dp
private val ShortLandscapeRailWidthDp = 64.5.dp

/**
 * Root adaptive shell combining:
 * - Phone portrait: floating frosted bottom bar + full GPU-morphed NowPlaying sheet.
 * - Phone landscape: compact left [ShioriNavigationRail] + floating MiniPlayer + NowPlaying sheet.
 * - Tablet (`widthDp >= 700.dp && isTablet`): collapsible iPadOS-style [ShioriTabletSidebar] and
 *   collapsed floating top pill (inspired by XiaoZhi0729/Sonify).
 *
 * Uses [movableContentOf] for both the navigation host and [NowPlayingScreen] so rotating between
 * portrait, landscape, and tablet split-screen never disposes or reloads the current screen.
 */
@Composable
fun NowPlayingSheet(
    currentTrack: Track?,
    isPlaying: Boolean,
    settings: AppSettings,
    showBottomBar: Boolean,
    selectedTab: HomeTab,
    isHomeRoot: Boolean,
    activeRouteKey: String?,
    initialExpanded: Boolean = false,
    onSelectTab: (HomeTab) -> Unit,
    onNavigateDestination: (AppDestination) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onExpandedChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val barBlurEnabled = LocalBarBlurEnabled.current
    val windowMetrics = LocalWindowMetrics.current
    val useTabletSidebar = windowMetrics.useTabletSidebar
    val useCompactRail = windowMetrics.useCompactRail
    val useRail = windowMetrics.useNavigationRail
    val hazeState = remember { HazeState() }

    // Default tablet sidebar expanded in landscape, collapsed in portrait (user can freely toggle)
    var tabletSidebarExpanded by rememberSaveable { mutableStateOf(windowMetrics.isLandscape) }

    var parentWidthPx by remember { mutableIntStateOf(0) }
    var parentHeightPx by remember { mutableIntStateOf(0) }

    val expandProgress = remember { Animatable(if (initialExpanded && currentTrack != null) 1f else 0f) }
    val predictiveShiftXPx = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragTargetProgress by remember { mutableFloatStateOf(expandProgress.value) }
    var animJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(currentTrack == null) {
        if (currentTrack == null && expandProgress.value > 0f) {
            isDragging = false
            dragTargetProgress = 0f
            expandProgress.snapTo(0f)
            predictiveShiftXPx.snapTo(0f)
        }
    }

    val isNowPlayingDominant by remember(currentTrack) {
        derivedStateOf { expandProgress.value > 0.70f && currentTrack != null }
    }
    val isNowPlayingVisible by remember(currentTrack) {
        derivedStateOf { expandProgress.value > 0.001f && currentTrack != null }
    }

    DisposableEffect(isNowPlayingDominant) {
        onExpandedChanged(isNowPlayingDominant)
        val window = context.findActivity()?.window
        if (isNowPlayingDominant) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onExpandedChanged(false)
        }
    }

    val miniHeightPx = with(density) { MiniPlayerHeightDp.toPx() }
    val bottomBarHeightPx = with(density) { BottomBarHeightDp.toPx() }
    val miniGapPx = with(density) { MiniPlayerGapDp.toPx() }
    val navBarHeightDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val navBarHeightPx = with(density) { navBarHeightDp.toPx() }
    val predictiveMaxShiftXPx = with(density) { 14.dp.toPx() }

    val sheetSpring = remember {
        spring<Float>(
            dampingRatio = 1f,
            stiffness = 400f,
            visibilityThreshold = 0.001f
        )
    }
    val dragReleaseSpring = remember {
        spring<Float>(
            dampingRatio = 1f,
            stiffness = 460f,
            visibilityThreshold = 0.001f
        )
    }

    val hasTrack by rememberUpdatedState(currentTrack != null)

    fun animateExpand(initialVelocity: Float = 0f, fromDrag: Boolean = false) {
        if (!hasTrack) return
        animJob?.cancel()
        animJob = scope.launch {
            expandProgress.animateTo(
                targetValue = 1f,
                animationSpec = if (fromDrag) dragReleaseSpring else sheetSpring,
                initialVelocity = initialVelocity
            )
        }
    }

    fun animateCollapse(initialVelocity: Float = 0f, fromDrag: Boolean = false) {
        animJob?.cancel()
        animJob = scope.launch {
            expandProgress.animateTo(
                targetValue = 0f,
                animationSpec = if (fromDrag) dragReleaseSpring else sheetSpring,
                initialVelocity = initialVelocity
            )
        }
    }

    val onSheetDragStart = remember(scope, expandProgress, predictiveShiftXPx) {
        {
            isDragging = true
            dragTargetProgress = expandProgress.value
            animJob?.cancel()
            animJob = scope.launch {
                expandProgress.stop()
                predictiveShiftXPx.snapTo(0f)
            }
            Unit
        }
    }

    val onSheetDragDelta = remember(scope, expandProgress, parentHeightPx, miniHeightPx) {
        { windowDeltaY: Float ->
            val travel = (parentHeightPx - miniHeightPx).coerceAtLeast(1f)
            val next = (dragTargetProgress - windowDeltaY / travel).coerceIn(0f, 1f)
            dragTargetProgress = next
            animJob?.cancel()
            animJob = scope.launch { expandProgress.snapTo(next) }
            Unit
        }
    }

    val onSheetDragEnd = remember(scope, expandProgress, parentHeightPx, miniHeightPx) {
        { velocityY: Float ->
            isDragging = false
            val travel = (parentHeightPx - miniHeightPx).coerceAtLeast(1f)
            val safeVelY = if (velocityY.isFinite()) velocityY else 0f
            val normalizedVelocity = (-safeVelY / travel).coerceIn(-6f, 6f)
            val shouldCollapse = safeVelY > 500f ||
                (safeVelY > -350f && dragTargetProgress < 0.50f)
            if (shouldCollapse) {
                animateCollapse(normalizedVelocity, fromDrag = true)
            } else {
                animateExpand(normalizedVelocity, fromDrag = true)
            }
        }
    }

    // Preserve exact NavHost & NowPlayingScreen subtrees across portrait <-> landscape <-> tablet changes
    val latestContent by rememberUpdatedState(content)
    val movableMainContent = remember {
        movableContentOf {
            latestContent()
        }
    }
    val latestIsNowPlayingVisible by rememberUpdatedState(isNowPlayingVisible)
    val movableNowPlaying = remember {
        movableContentOf {
            NowPlayingScreen(
                isVisible = latestIsNowPlayingVisible,
                onDismiss = { animateCollapse() },
                onDragStart = onSheetDragStart,
                onDragDelta = onSheetDragDelta,
                onDragEnd = onSheetDragEnd
            )
        }
    }

    val targetCornerDpVal = settings.screenCornerDp.coerceIn(0, 130)
    val layer1CornerShape = remember(targetCornerDpVal) {
        FlamingoRoundedCornerShape(targetCornerDpVal.dp)
    }

    val fullSidebarWidth = remember(windowMetrics.widthDp, windowMetrics.heightDp) {
        computeAdaptiveSidebarWidth(windowMetrics.widthDp, windowMetrics.heightDp)
    }
    val animatedSidebarWidth by animateDpAsState(
        targetValue = if (useTabletSidebar && showBottomBar && tabletSidebarExpanded) fullSidebarWidth else 0.dp,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 380f),
        label = "tablet_sidebar_width"
    )
    // Stable target pane width prevents mid-animation grid/card thrash (inspired by Sonify)
    val stablePaneWidthDp = remember(windowMetrics.widthDp, useTabletSidebar, useCompactRail, showBottomBar, tabletSidebarExpanded, fullSidebarWidth) {
        val sideInset = when {
            !showBottomBar -> 0.dp
            useTabletSidebar && tabletSidebarExpanded -> fullSidebarWidth
            useCompactRail -> if (windowMetrics.isLandscape && windowMetrics.heightDp < 520.dp) ShortLandscapeRailWidthDp else CompactRailWidthDp
            else -> 0.dp
        }
        (windowMetrics.widthDp - sideInset).coerceAtLeast(320.dp)
    }
    val showCollapsedTopBar = useTabletSidebar && showBottomBar && !tabletSidebarExpanded
    val topTabBarActive = showCollapsedTopBar && isHomeRoot

    val bottomInsetDp = if (useRail) {
        navBarHeightDp + (if (currentTrack != null) MiniPlayerHeightDp + 28.dp else 16.dp)
    } else {
        navBarHeightDp +
            (if (showBottomBar) BottomBarHeightDp else 0.dp) +
            (if (currentTrack != null) MiniPlayerHeightDp + MiniPlayerGapDp + 8.dp else 8.dp)
    }

    val isSettingsSelected = activeRouteKey?.contains("Settings") == true ||
        activeRouteKey == AppDestination.About::class.qualifiedName ||
        activeRouteKey == AppDestination.LibraryOverview::class.qualifiedName

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged {
                parentWidthPx = it.width
                parentHeightPx = it.height
            }
    ) {
        // Layer 1: App Navigation Host + Adaptive Chrome (Tablet Sidebar / Landscape Rail / Portrait Bottom Bar)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = expandProgress.value.coerceIn(0f, 1f)
                    val scale = 1f - p * 0.10f
                    scaleX = scale
                    scaleY = scale
                    alpha = if (p >= 0.999f) 0f else 1f
                    compositingStrategy = if (p > 0.001f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                    clip = p > 0.001f
                    shape = if (p > 0.001f) layer1CornerShape else RectangleShape
                }
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Left adaptive navigation: Tablet collapsible sidebar OR compact phone-landscape rail
                if (useTabletSidebar && showBottomBar && animatedSidebarWidth > 1.dp) {
                    Box(
                        modifier = Modifier
                            .width(animatedSidebarWidth)
                            .fillMaxHeight()
                            .clipToBounds()
                    ) {
                        ShioriTabletSidebar(
                            selectedTab = selectedTab,
                            isHomeRoot = isHomeRoot,
                            activeRouteKey = activeRouteKey,
                            onSelectTab = onSelectTab,
                            onNavigateDestination = onNavigateDestination,
                            onCollapse = { tabletSidebarExpanded = false },
                            modifier = Modifier.width(fullSidebarWidth)
                        )
                    }
                } else if (useCompactRail && showBottomBar) {
                    ShioriNavigationRail(
                        selectedTab = selectedTab,
                        onSelectTab = onSelectTab,
                        isSettingsSelected = isSettingsSelected,
                        onOpenSettings = { onNavigateDestination(AppDestination.SettingsMain) }
                    )
                }

                // Primary content pane (single persistent slot across ALL screen sizes & orientations!)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (barBlurEnabled && !isNowPlayingDominant) Modifier.hazeSource(hazeState) else Modifier)
                    ) {
                        CompositionLocalProvider(
                            LocalBottomBarInset provides bottomInsetDp,
                            LocalStablePaneWidthDp provides stablePaneWidthDp,
                            LocalTopTabBarActive provides topTabBarActive
                        ) {
                            movableMainContent()
                        }
                    }

                    // Tablet collapsed floating top navigation bar & sidebar expand trigger
                    if (showCollapsedTopBar) {
                        ShioriTabletCollapsedTopBar(
                            selectedTab = selectedTab,
                            showTabCapsule = isHomeRoot,
                            onSelectTab = onSelectTab,
                            onExpandSidebar = { tabletSidebarExpanded = true },
                            hazeState = hazeState,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }

                    // Floating MiniPlayer on wide screens (tablet sidebar & phone landscape rail)
                    if (useRail && currentTrack != null) {
                        val railMiniShape = remember { FlamingoRoundedCornerShape(16.dp) }
                        val shadowPx = with(density) { 10.dp.toPx() }
                        MiniPlayerBar(
                            track = currentTrack,
                            isPlaying = isPlaying,
                            hazeState = hazeState,
                            expandProgress = expandProgress.value.coerceIn(0f, 1f),
                            onExpand = { animateExpand() },
                            onDragStart = onSheetDragStart,
                            onDragDelta = onSheetDragDelta,
                            onDragEnd = onSheetDragEnd,
                            onTogglePlayPause = onTogglePlayPause,
                            onNext = onNext,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 20.dp)
                                .padding(bottom = navBarHeightDp + 12.dp)
                                .widthIn(max = 560.dp)
                                .fillMaxWidth()
                                .height(MiniPlayerHeightDp)
                                .graphicsLayer {
                                    val curP = expandProgress.value.coerceIn(0f, 1f)
                                    val s = lerp(1f, 0.94f, (curP * 2.5f).coerceIn(0f, 1f))
                                    scaleX = s
                                    scaleY = s
                                    translationY = -curP * 24.dp.toPx()
                                    alpha = (1f - curP * 3f).coerceIn(0f, 1f)
                                    shadowElevation = shadowPx * (1f - curP).coerceIn(0f, 1f)
                                    spotShadowColor = Color.Black.copy(alpha = if (isDark) 0.34f else 0.14f)
                                    clip = true
                                    shape = railMiniShape
                                }
                                .hairlineBorder(
                                    shape = railMiniShape,
                                    color = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)
                                )
                        )
                    }

                    // Phone portrait bottom floating tab capsule + scrim
                    if (!useRail && showBottomBar) {
                        val fadeHeightDp = 116.dp + navBarHeightDp
                        val fadeColor = if (isDark) Color.Black else Color(0xFFF5F5F5)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(fadeHeightDp)
                                    .background(
                                        Brush.verticalGradient(
                                            0f to fadeColor.copy(alpha = 0f),
                                            0.55f to fadeColor.copy(alpha = if (isDark) 0.58f else 0.64f),
                                            1f to fadeColor.copy(alpha = if (isDark) 0.88f else 0.92f)
                                        )
                                    )
                            )

                            FlamingoBottomBar(
                                selectedTab = selectedTab,
                                onSelectTab = onSelectTab,
                                hazeState = hazeState,
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }
                    }
                }
            }

            // Block stray touches to underlying screens while sheet is expanding or expanded
            if (expandProgress.value > 0.01f && currentTrack != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        }
                )
            }
        }

        // Register dynamically ONLY while NowPlaying is visible (keyed by activeRouteKey) so its
        // callback is pushed onto OnBackPressedDispatcher strictly AFTER NavHost's own
        // PredictiveBackHandler (which may register on a later frame), and strictly BEFORE Layer 2's
        // inner NowPlayingScreen/MoreSheet handlers.
        if (isNowPlayingVisible) {
            key(activeRouteKey) {
                PredictiveBackHandler(enabled = true) { progressFlow ->
                    try {
                        progressFlow.collect { event ->
                            val rawP = event.progress.coerceIn(0f, 1f)
                            val curvedP = 1f - (1f - rawP) * (1f - rawP)
                            val direction = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                            expandProgress.snapTo((1f - curvedP * 0.28f).coerceIn(0.70f, 1f))
                            predictiveShiftXPx.snapTo(direction * curvedP * predictiveMaxShiftXPx)
                        }
                        scope.launch {
                            predictiveShiftXPx.animateTo(0f, sheetSpring)
                        }
                        animateCollapse()
                    } catch (_: CancellationException) {
                        scope.launch {
                            predictiveShiftXPx.animateTo(0f, sheetSpring)
                        }
                        animateExpand()
                    }
                }
            }
        }

        // Layer 2: Full-screen NowPlaying sheet (single movable subtree preserved across rotation!)
        if (currentTrack != null && parentWidthPx > 0 && parentHeightPx > 0) {
            val fullH = parentHeightPx.toFloat()
            val collapsedBottomOffsetPx = navBarHeightPx +
                (if (showBottomBar) bottomBarHeightPx else 0f) +
                miniGapPx
            val shadowPx = with(density) { 10.dp.toPx() }
            val p = expandProgress.value.coerceIn(0f, 1f)

            if (useRail) {
                if (p > 0.001f || isDragging) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val curP = expandProgress.value.coerceIn(0f, 1f)
                                val s = lerp(0.955f, 1f, curP)
                                transformOrigin = TransformOrigin(0.5f, 0.85f)
                                scaleX = s
                                scaleY = s
                                translationY = (1f - curP) * fullH
                                translationX = predictiveShiftXPx.value
                                alpha = (curP * 4f).coerceIn(0f, 1f)
                                compositingStrategy = if (curP < 0.995f) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                                clip = curP < 0.995f
                                shape = if (curP < 0.995f) {
                                    FlamingoRoundedCornerShape(
                                        roundSize = lerp(24f, 0f, curP).dp,
                                        mSize = Size(size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                                    )
                                } else {
                                    RectangleShape
                                }
                            }
                    ) {
                        movableNowPlaying()
                    }
                }
            } else {
                val collapsedMiniShape = remember { FlamingoRoundedCornerShape(16.dp) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val curP = expandProgress.value.coerceIn(0f, 1f)
                            val menuAlpha = 1f - curP
                            val scale = 0.93f + 0.07f * curP
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            scaleX = scale
                            scaleY = scale
                            translationY = -collapsedBottomOffsetPx * menuAlpha
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val curP = expandProgress.value.coerceIn(0f, 1f)
                                val menuAlpha = 1f - curP
                                val visibleH = (miniHeightPx + (fullH - miniHeightPx) * curP).coerceAtLeast(1f)
                                translationY = (fullH - miniHeightPx) * menuAlpha
                                translationX = predictiveShiftXPx.value
                                shadowElevation = if (curP < 0.995f) shadowPx else 0f
                                spotShadowColor = Color.Black.copy(alpha = if (isDark) 0.34f else 0.14f)
                                ambientShadowColor = Color.Black.copy(alpha = if (isDark) 0.24f else 0.08f)
                                compositingStrategy = if (curP < 0.995f) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                                clip = curP < 0.995f
                                shape = if (curP < 0.995f) {
                                    FlamingoRoundedCornerShape(
                                        roundSize = lerp(16f, targetCornerDpVal.toFloat(), curP).dp,
                                        mSize = Size(size.width.coerceAtLeast(1f), visibleH)
                                    )
                                } else {
                                    RectangleShape
                                }
                            }
                    ) {
                        movableNowPlaying()

                        if (p < 0.995f || isDragging) {
                            MiniPlayerBar(
                                track = currentTrack,
                                isPlaying = isPlaying,
                                hazeState = hazeState,
                                expandProgress = p,
                                onExpand = { animateExpand() },
                                onDragStart = onSheetDragStart,
                                onDragDelta = onSheetDragDelta,
                                onDragEnd = onSheetDragEnd,
                                onTogglePlayPause = onTogglePlayPause,
                                onNext = onNext,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .height(MiniPlayerHeightDp)
                                    .graphicsLayer {
                                        alpha = (1f - expandProgress.value.coerceIn(0f, 1f) * 1.6f).coerceIn(0f, 1f)
                                    }
                                    .hairlineBorder(
                                        shape = collapsedMiniShape,
                                        color = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

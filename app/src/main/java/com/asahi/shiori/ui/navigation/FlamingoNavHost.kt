package com.asahi.shiori.ui.navigation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.HomeTab
import com.asahi.shiori.ui.home.HomeScreen
import com.asahi.shiori.ui.library.AlbumDetailScreen
import com.asahi.shiori.ui.library.AlbumsScreen
import com.asahi.shiori.ui.library.ArtistDetailScreen
import com.asahi.shiori.ui.library.ArtistsScreen
import com.asahi.shiori.ui.library.LibraryScreen
import com.asahi.shiori.ui.library.LibraryViewModel
import com.asahi.shiori.ui.library.PlaylistsScreen
import com.asahi.shiori.ui.library.TrackListScreen
import com.asahi.shiori.ui.settings.AboutScreen
import com.asahi.shiori.ui.settings.AutoFuriganaSettingsScreen
import com.asahi.shiori.ui.settings.ColorOsLyricSettingsScreen
import com.asahi.shiori.ui.settings.CrossfadeSettingsScreen
import com.asahi.shiori.ui.settings.ExoPlayerSettingsScreen
import com.asahi.shiori.ui.settings.FfmpegCodecListScreen
import com.asahi.shiori.ui.settings.FluidShaderSettingsScreen
import com.asahi.shiori.ui.settings.LandscapePlayerSettingsScreen
import com.asahi.shiori.ui.settings.LibraryOverviewScreen
import com.asahi.shiori.ui.settings.ListeningHistorySettingsScreen
import com.asahi.shiori.ui.settings.LyricSettingsScreen
import com.asahi.shiori.ui.settings.LyriconSettingsScreen
import com.asahi.shiori.ui.settings.MediaCodecListScreen
import com.asahi.shiori.ui.settings.NotificationSettingsScreen
import com.asahi.shiori.ui.settings.ReplayGainSettingsScreen
import com.asahi.shiori.ui.settings.SettingsScreen
import com.asahi.shiori.ui.settings.UiSettingsScreen
import com.asahi.shiori.ui.settings.VocalSeparationSettingsScreen
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlin.math.abs

private const val PushDurationMs = 380
private const val PopDurationMs = 360
private const val UnderlyingParallaxFraction = 0.26f

// Crisp launch + long silk deceleration for forward right-to-left push
private val PushEasing = CubicBezierEasing(0.18f, 0.90f, 0.22f, 1.0f)

// Tactile, direct thumb tracking early in interactive predictive back scrub,
// gliding into a weightless ease-out tail upon commit
private val PredictivePopEasing = CubicBezierEasing(0.35f, 0.32f, 0.38f, 1.0f)

private val PopCardTransformOrigin = TransformOrigin(0.88f, 0.5f)
private val PopCardMaxCornerDp = 28.dp
private val PopCardMaxElevationDp = 24.dp
private val EdgeCastShadowWidthDp = 32.dp
private val GlassRimStrokeDp = 0.75.dp

private class NavTransitionDirection {
    var isPop: Boolean = false
}

private fun NavHostController.navigateSingleTop(dest: AppDestination) {
    navigate(dest) {
        launchSingleTop = true
    }
}

private fun NavHostController.safePopBackStack() {
    if (previousBackStackEntry != null) {
        popBackStack()
    }
}

private inline fun <reified T : Any> NavGraphBuilder.shioriComposable(
    direction: NavTransitionDirection,
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit
) {
    composable<T> { entry ->
        PredictiveBackPageContainer(direction = direction) {
            content(entry)
        }
    }
}

/**
 * Wraps each navigation destination to render optical depth cues synced frame-for-frame
 * with Navigation Compose's SeekableTransitionState (zero recompositions during 120Hz scrub):
 * - Exiting top card (Pop / Predictive Back): lifts into a rounded card with native elevation,
 *   directional left-edge cast shadow, and a whisper-thin hairline glass rim.
 * - Entering top sheet (Push): sweeps a soft directional left-edge cast shadow across the
 *   receding page.
 * - Underlying page (Push exit / Pop enter): stays full-bleed opaque under a smooth optical
 *   dim veil instead of muddy alpha fading.
 */
@Composable
private fun AnimatedContentScope.PredictiveBackPageContainer(
    direction: NavTransitionDirection,
    content: @Composable () -> Unit
) {
    val isDark = FlamingoTheme.colors.isDark
    val progressState = transition.animateFloat(
        transitionSpec = {
            if (direction.isPop) {
                tween(durationMillis = PopDurationMs, easing = PredictivePopEasing)
            } else {
                tween(durationMillis = PushDurationMs, easing = PushEasing)
            }
        },
        label = "nav_page_transition"
    ) { state ->
        if (state == EnterExitState.Visible) 0f else 1f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val p = progressState.value.coerceIn(0f, 1f)
                if (p <= 0.001f || p >= 0.999f) return@drawBehind
                val isExiting = transition.targetState == EnterExitState.PostExit
                val isTopCard = if (direction.isPop) isExiting else !isExiting
                if (!isTopCard) return@drawBehind

                // Soft directional shadow cast to the left of the moving top page
                val fadeIn = (p / 0.08f).coerceIn(0f, 1f)
                val fadeOut = (1f - ((p - 0.72f) / 0.28f).coerceIn(0f, 1f))
                val peakAlpha = if (isDark) 0.44f else 0.16f
                val shadowAlpha = peakAlpha * fadeIn * fadeOut
                if (shadowAlpha <= 0.002f) return@drawBehind

                val shadowWidthPx = EdgeCastShadowWidthDp.toPx()
                val verticalInsetPx = if (direction.isPop) {
                    val peel = (p / 0.14f).coerceIn(0f, 1f)
                    val smoothPeel = peel * peel * (3f - 2f * peel)
                    PopCardMaxCornerDp.toPx() * smoothPeel * 0.55f
                } else {
                    0f
                }
                val shadowHeight = (size.height - verticalInsetPx * 2f).coerceAtLeast(0f)
                if (shadowHeight <= 0f) return@drawBehind

                drawRect(
                    brush = Brush.horizontalGradient(
                        0.0f to Color.Transparent,
                        0.45f to Color.Black.copy(alpha = shadowAlpha * 0.28f),
                        1.0f to Color.Black.copy(alpha = shadowAlpha),
                        startX = -shadowWidthPx,
                        endX = 0f
                    ),
                    topLeft = Offset(-shadowWidthPx, verticalInsetPx),
                    size = Size(shadowWidthPx, shadowHeight)
                )
            }
            .graphicsLayer {
                val p = progressState.value.coerceIn(0f, 1f)
                val isExiting = transition.targetState == EnterExitState.PostExit
                val isPopPeelCard = p > 0.001f && direction.isPop && isExiting

                if (isPopPeelCard) {
                    val peel = (p / 0.14f).coerceIn(0f, 1f)
                    val smoothPeel = peel * peel * (3f - 2f * peel)
                    val cornerPx = PopCardMaxCornerDp.toPx() * smoothPeel
                    val releaseFade = (1f - ((p - 0.80f) / 0.20f).coerceIn(0f, 1f))
                    shadowElevation = PopCardMaxElevationDp.toPx() * smoothPeel * releaseFade
                    ambientShadowColor = Color.Black.copy(alpha = if (isDark) 0.50f else 0.20f)
                    spotShadowColor = Color.Black.copy(alpha = if (isDark) 0.62f else 0.26f)
                    if (cornerPx > 0.5f) {
                        shape = RoundedCornerShape(cornerPx)
                        clip = true
                    } else {
                        shape = RectangleShape
                        clip = false
                    }
                } else {
                    shadowElevation = 0f
                    shape = RectangleShape
                    clip = false
                }
            }
            .drawWithContent {
                drawContent()

                val p = progressState.value.coerceIn(0f, 1f)
                if (p <= 0.001f) return@drawWithContent

                val isExiting = transition.targetState == EnterExitState.PostExit
                val isTopCard = if (direction.isPop) isExiting else !isExiting

                if (!isTopCard) {
                    // Real optical dim veil over the full-bleed underlying page
                    val maxScrim = if (isDark) 0.44f else 0.16f
                    val scrimAlpha = (p * maxScrim).coerceIn(0f, maxScrim)
                    if (scrimAlpha > 0.002f) {
                        drawRect(color = Color.Black.copy(alpha = scrimAlpha))
                    }
                } else if (direction.isPop) {
                    // Subtle hairline glass rim around the elevated peeling card
                    val peel = (p / 0.14f).coerceIn(0f, 1f)
                    val smoothPeel = peel * peel * (3f - 2f * peel)
                    val releaseFade = (1f - ((p - 0.82f) / 0.18f).coerceIn(0f, 1f))
                    val rimAlpha = (if (isDark) 0.14f else 0.08f) * smoothPeel * releaseFade
                    if (rimAlpha > 0.002f) {
                        val cornerPx = PopCardMaxCornerDp.toPx() * smoothPeel
                        val strokePx = GlassRimStrokeDp.toPx()
                        val halfStroke = strokePx * 0.5f
                        drawRoundRect(
                            color = (if (isDark) Color.White else Color.Black).copy(alpha = rimAlpha),
                            topLeft = Offset(halfStroke, halfStroke),
                            size = Size(
                                (size.width - strokePx).coerceAtLeast(0f),
                                (size.height - strokePx).coerceAtLeast(0f)
                            ),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = strokePx)
                        )
                    }
                }
            }
    ) {
        content()
    }
}

@Composable
fun FlamingoNavHost(
    navController: NavHostController,
    selectedTab: HomeTab,
    modifier: Modifier = Modifier
) {
    val direction = remember { NavTransitionDirection() }
    val stageBackground = if (FlamingoTheme.colors.isDark) {
        Color.Black
    } else {
        FlamingoTheme.colors.groupedBackground
    }

    NavHost(
        navController = navController,
        startDestination = AppDestination.HomeRoot,
        modifier = modifier.background(stageBackground),
        enterTransition = {
            direction.isPop = false
            slideInHorizontally(tween(PushDurationMs, easing = PushEasing)) { it }
        },
        exitTransition = {
            direction.isPop = false
            slideOutHorizontally(tween(PushDurationMs, easing = PushEasing)) {
                (-it * UnderlyingParallaxFraction).toInt()
            }
        },
        popEnterTransition = {
            direction.isPop = true
            slideInHorizontally(tween(PopDurationMs, easing = PredictivePopEasing)) {
                (-it * UnderlyingParallaxFraction).toInt()
            }
        },
        popExitTransition = {
            direction.isPop = true
            slideOutHorizontally(tween(PopDurationMs, easing = PredictivePopEasing)) { it } +
                scaleOut(
                    animationSpec = tween(PopDurationMs, easing = PredictivePopEasing),
                    targetScale = 0.94f,
                    transformOrigin = PopCardTransformOrigin
                )
        }
    ) {
        shioriComposable<AppDestination.HomeRoot>(direction) {
            val pagerState = rememberPagerState(
                initialPage = selectedTab.ordinal,
                pageCount = { HomeTab.entries.size }
            )

            LaunchedEffect(selectedTab) {
                val target = selectedTab.ordinal
                if (pagerState.currentPage != target) {
                    if (abs(pagerState.currentPage - target) == 1) {
                        pagerState.animateScrollToPage(
                            page = target,
                            animationSpec = tween(240, easing = EaseOutQuart)
                        )
                    } else {
                        pagerState.scrollToPage(target)
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                userScrollEnabled = false
            ) { page ->
                when (HomeTab.entries[page]) {
                    HomeTab.HOME -> HomeScreen(
                        onOpenSettings = { navController.navigateSingleTop(AppDestination.SettingsMain) },
                        onOpenRecentlyPlayed = { navController.navigateSingleTop(AppDestination.RecentlyPlayed) }
                    )
                    HomeTab.LIBRARY -> LibraryScreen(
                        onOpenSettings = { navController.navigateSingleTop(AppDestination.SettingsMain) },
                        onOpenPlaylists = { navController.navigateSingleTop(AppDestination.Playlists) },
                        onOpenArtists = { navController.navigateSingleTop(AppDestination.Artists) },
                        onOpenAlbums = { navController.navigateSingleTop(AppDestination.Albums) },
                        onOpenAllSongs = { navController.navigateSingleTop(AppDestination.AllSongs) }
                    )
                }
            }
        }

        shioriComposable<AppDestination.AllSongs>(direction) {
            val viewModel: LibraryViewModel = hiltViewModel()
            val tracks by viewModel.sortedTracks.collectAsState()
            TrackListScreen(
                title = stringResource(id = R.string.page_library_songs),
                tracks = tracks,
                enableSort = true,
                viewModel = viewModel,
                onBack = { navController.safePopBackStack() }
            )
        }

        shioriComposable<AppDestination.RecentlyPlayed>(direction) {
            val viewModel: LibraryViewModel = hiltViewModel()
            val tracks by viewModel.recentTracks.collectAsState()
            TrackListScreen(
                title = stringResource(id = R.string.home_recently_played_title),
                tracks = tracks,
                enableSort = false,
                viewModel = viewModel,
                onBack = { navController.safePopBackStack() }
            )
        }

        shioriComposable<AppDestination.Favorites>(direction) {
            val viewModel: LibraryViewModel = hiltViewModel()
            val tracks by viewModel.favoriteTracks.collectAsState()
            TrackListScreen(
                title = stringResource(id = R.string.page_library_playlists_fav_title),
                tracks = tracks,
                enableSort = false,
                isFavorites = true,
                viewModel = viewModel,
                onBack = { navController.safePopBackStack() }
            )
        }

        shioriComposable<AppDestination.Albums>(direction) {
            AlbumsScreen(
                onBack = { navController.safePopBackStack() },
                onAlbumClick = { albumName ->
                    navController.navigateSingleTop(AppDestination.AlbumDetail(albumName))
                }
            )
        }

        shioriComposable<AppDestination.AlbumDetail>(direction) { entry ->
            val route = entry.toRoute<AppDestination.AlbumDetail>()
            AlbumDetailScreen(
                albumName = route.albumName,
                onBack = { navController.safePopBackStack() },
                onOpenArtist = { artistName ->
                    navController.navigateSingleTop(AppDestination.ArtistDetail(artistName))
                }
            )
        }

        shioriComposable<AppDestination.Artists>(direction) {
            ArtistsScreen(
                onBack = { navController.safePopBackStack() },
                onArtistClick = { artistName ->
                    navController.navigateSingleTop(AppDestination.ArtistDetail(artistName))
                }
            )
        }

        shioriComposable<AppDestination.ArtistDetail>(direction) { entry ->
            val route = entry.toRoute<AppDestination.ArtistDetail>()
            ArtistDetailScreen(
                artistName = route.artistName,
                onBack = { navController.safePopBackStack() }
            )
        }

        shioriComposable<AppDestination.Playlists>(direction) {
            PlaylistsScreen(
                onBack = { navController.safePopBackStack() },
                onOpenFavorites = { navController.navigateSingleTop(AppDestination.Favorites) },
                onOpenPlaylist = { playlistId, playlistName ->
                    navController.navigateSingleTop(AppDestination.PlaylistDetail(playlistId, playlistName))
                }
            )
        }

        shioriComposable<AppDestination.PlaylistDetail>(direction) { entry ->
            val route = entry.toRoute<AppDestination.PlaylistDetail>()
            val viewModel: LibraryViewModel = hiltViewModel()
            val tracksFlow = remember(route.playlistId) { viewModel.observePlaylistTracks(route.playlistId) }
            val tracks by tracksFlow.collectAsState(initial = emptyList())
            TrackListScreen(
                title = route.playlistName,
                tracks = tracks,
                enableSort = false,
                playlistId = route.playlistId,
                viewModel = viewModel,
                onBack = { navController.safePopBackStack() }
            )
        }

        shioriComposable<AppDestination.FolderTracks>(direction) { entry ->
            val route = entry.toRoute<AppDestination.FolderTracks>()
            val viewModel: LibraryViewModel = hiltViewModel()
            val tracksFlow = remember(route.folderPath) { viewModel.observeFolderTracks(route.folderPath) }
            val tracks by tracksFlow.collectAsState(initial = emptyList())
            TrackListScreen(
                title = route.folderName,
                tracks = tracks,
                enableSort = false,
                viewModel = viewModel,
                onBack = { navController.safePopBackStack() }
            )
        }

        // Settings Destinations
        shioriComposable<AppDestination.SettingsMain>(direction) {
            SettingsScreen(
                onBack = { navController.safePopBackStack() },
                onNavigate = { navController.navigateSingleTop(it) }
            )
        }

        shioriComposable<AppDestination.LibraryOverview>(direction) {
            LibraryOverviewScreen(
                onBack = { navController.safePopBackStack() },
                onOpenFolder = { path, name ->
                    navController.navigateSingleTop(AppDestination.FolderTracks(path, name))
                }
            )
        }

        shioriComposable<AppDestination.UiSettings>(direction) {
            UiSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.LyricSettings>(direction) {
            LyricSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.NotificationSettings>(direction) {
            NotificationSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.ExoPlayerSettings>(direction) {
            ExoPlayerSettingsScreen(
                onBack = { navController.safePopBackStack() },
                onOpenMediaCodec = { navController.navigateSingleTop(AppDestination.MediaCodecList) },
                onOpenFfmpegCodec = { navController.navigateSingleTop(AppDestination.FfmpegCodecList) }
            )
        }

        shioriComposable<AppDestination.MediaCodecList>(direction) {
            MediaCodecListScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.FfmpegCodecList>(direction) {
            FfmpegCodecListScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.CrossfadeSettings>(direction) {
            CrossfadeSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.ReplayGainSettings>(direction) {
            ReplayGainSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.ListeningHistorySettings>(direction) {
            ListeningHistorySettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.ColorOsLyricSettings>(direction) {
            ColorOsLyricSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.LyriconSettings>(direction) {
            LyriconSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.FluidShaderSettings>(direction) {
            FluidShaderSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.VocalSeparationSettings>(direction) {
            VocalSeparationSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.LandscapePlayerSettings>(direction) {
            LandscapePlayerSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.AutoFuriganaSettings>(direction) {
            AutoFuriganaSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        shioriComposable<AppDestination.About>(direction) {
            AboutScreen(onBack = { navController.safePopBackStack() })
        }
    }
}


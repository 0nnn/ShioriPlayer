package com.asahi.shiori.ui.navigation

import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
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
import com.asahi.shiori.ui.settings.ColorOsLyricSettingsScreen
import com.asahi.shiori.ui.settings.CrossfadeSettingsScreen
import com.asahi.shiori.ui.settings.ExoPlayerSettingsScreen
import com.asahi.shiori.ui.settings.FfmpegCodecListScreen
import com.asahi.shiori.ui.settings.FluidShaderSettingsScreen
import com.asahi.shiori.ui.settings.AutoFuriganaSettingsScreen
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
import kotlin.math.abs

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

@Composable
fun FlamingoNavHost(
    navController: NavHostController,
    selectedTab: HomeTab,
    modifier: Modifier = Modifier
) {
    NavHost(
        navController = navController,
        startDestination = AppDestination.HomeRoot,
        modifier = modifier,
        enterTransition = {
            slideInHorizontally(tween(340, easing = EaseOutQuart)) { it } +
                fadeIn(tween(180, easing = EaseOutQuart), initialAlpha = 0.94f)
        },
        exitTransition = {
            slideOutHorizontally(tween(340, easing = EaseOutQuart)) { -it / 3 } +
                fadeOut(tween(340, easing = EaseOutQuart), targetAlpha = 0.78f)
        },
        popEnterTransition = {
            scaleIn(
                animationSpec = tween(320, easing = EaseOutQuart),
                initialScale = 0.94f,
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            ) + fadeIn(tween(260, easing = EaseOutQuart), initialAlpha = 0.72f)
        },
        popExitTransition = {
            scaleOut(
                animationSpec = tween(300, easing = EaseOutQuart),
                targetScale = 0.88f,
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            ) + fadeOut(tween(240, easing = EaseOutQuart))
        }
    ) {
        composable<AppDestination.HomeRoot> {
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

        composable<AppDestination.AllSongs> {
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

        composable<AppDestination.RecentlyPlayed> {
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

        composable<AppDestination.Favorites> {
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

        composable<AppDestination.Albums> {
            AlbumsScreen(
                onBack = { navController.safePopBackStack() },
                onAlbumClick = { albumName ->
                    navController.navigateSingleTop(AppDestination.AlbumDetail(albumName))
                }
            )
        }

        composable<AppDestination.AlbumDetail> { entry ->
            val route = entry.toRoute<AppDestination.AlbumDetail>()
            AlbumDetailScreen(
                albumName = route.albumName,
                onBack = { navController.safePopBackStack() },
                onOpenArtist = { artistName ->
                    navController.navigateSingleTop(AppDestination.ArtistDetail(artistName))
                }
            )
        }

        composable<AppDestination.Artists> {
            ArtistsScreen(
                onBack = { navController.safePopBackStack() },
                onArtistClick = { artistName ->
                    navController.navigateSingleTop(AppDestination.ArtistDetail(artistName))
                }
            )
        }

        composable<AppDestination.ArtistDetail> { entry ->
            val route = entry.toRoute<AppDestination.ArtistDetail>()
            ArtistDetailScreen(
                artistName = route.artistName,
                onBack = { navController.safePopBackStack() }
            )
        }

        composable<AppDestination.Playlists> {
            PlaylistsScreen(
                onBack = { navController.safePopBackStack() },
                onOpenFavorites = { navController.navigateSingleTop(AppDestination.Favorites) },
                onOpenPlaylist = { playlistId, playlistName ->
                    navController.navigateSingleTop(AppDestination.PlaylistDetail(playlistId, playlistName))
                }
            )
        }

        composable<AppDestination.PlaylistDetail> { entry ->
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

        composable<AppDestination.FolderTracks> { entry ->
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
        composable<AppDestination.SettingsMain> {
            SettingsScreen(
                onBack = { navController.safePopBackStack() },
                onNavigate = { navController.navigateSingleTop(it) }
            )
        }

        composable<AppDestination.LibraryOverview> {
            LibraryOverviewScreen(
                onBack = { navController.safePopBackStack() },
                onOpenFolder = { path, name ->
                    navController.navigateSingleTop(AppDestination.FolderTracks(path, name))
                }
            )
        }

        composable<AppDestination.UiSettings> {
            UiSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.LyricSettings> {
            LyricSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.NotificationSettings> {
            NotificationSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.ExoPlayerSettings> {
            ExoPlayerSettingsScreen(
                onBack = { navController.safePopBackStack() },
                onOpenMediaCodec = { navController.navigateSingleTop(AppDestination.MediaCodecList) },
                onOpenFfmpegCodec = { navController.navigateSingleTop(AppDestination.FfmpegCodecList) }
            )
        }

        composable<AppDestination.MediaCodecList> {
            MediaCodecListScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.FfmpegCodecList> {
            FfmpegCodecListScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.CrossfadeSettings> {
            CrossfadeSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.ReplayGainSettings> {
            ReplayGainSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.ListeningHistorySettings> {
            ListeningHistorySettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.ColorOsLyricSettings> {
            ColorOsLyricSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.LyriconSettings> {
            LyriconSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.FluidShaderSettings> {
            FluidShaderSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.VocalSeparationSettings> {
            VocalSeparationSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.LandscapePlayerSettings> {
            LandscapePlayerSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.AutoFuriganaSettings> {
            AutoFuriganaSettingsScreen(onBack = { navController.safePopBackStack() })
        }

        composable<AppDestination.About> {
            AboutScreen(onBack = { navController.safePopBackStack() })
        }
    }
}

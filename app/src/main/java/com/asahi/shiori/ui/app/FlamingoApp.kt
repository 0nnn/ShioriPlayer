package com.asahi.shiori.ui.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoOptionSheet
import com.asahi.shiori.ui.components.HomeTab
import com.asahi.shiori.ui.components.LocalBarBlurEnabled
import com.asahi.shiori.ui.components.LocalShioriFormFactor
import com.asahi.shiori.ui.components.ShioriFormFactor
import com.asahi.shiori.ui.navigation.AppDestination
import com.asahi.shiori.ui.navigation.FlamingoNavHost
import com.asahi.shiori.ui.nowplaying.shouldHideLandscapeSystemBars
import com.asahi.shiori.ui.settings.ScreenCornerSetDialog
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.strings.ShioriLanguage
import com.asahi.shiori.ui.strings.resolveShioriStrings
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.ShioriWindowMetrics

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlamingoApp(
    viewModel: MainAppViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by viewModel.settings.collectAsState()
    val isSettingsLoaded by viewModel.isSettingsLoaded.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val isHomeRoot = backStackEntry?.destination?.hasRoute<AppDestination.HomeRoot>() ?: true
    val activeRouteKey = backStackEntry?.destination?.route?.substringBefore("/")?.substringBefore("?")

    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.HOME) }
    var isNowPlayingExpanded by rememberSaveable { mutableStateOf(false) }

    val audioPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDismissed by rememberSaveable { mutableStateOf(false) }
    var cornerDialogDismissed by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[audioPermission] == true ||
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = granted
        permissionDismissed = true
        if (granted) {
            viewModel.onPermissionsGranted(forceScan = true)
        }
    }

    // Re-check audio permission when returning from system Settings
    DisposableEffect(lifecycleOwner, audioPermission) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val grantedNow = ContextCompat.checkSelfPermission(
                    context,
                    audioPermission
                ) == PackageManager.PERMISSION_GRANTED
                if (grantedNow && !hasAudioPermission) {
                    hasAudioPermission = true
                    permissionDismissed = true
                    viewModel.onPermissionsGranted(forceScan = true)
                } else {
                    hasAudioPermission = grantedNow
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isSettingsLoaded, hasAudioPermission) {
        if (isSettingsLoaded && hasAudioPermission) {
            viewModel.onPermissionsGranted()
        }
    }

    val showCornerSheet = isSettingsLoaded && !settings.screenCornerSet && !cornerDialogDismissed
    val showPermissionSheet = isSettingsLoaded &&
        settings.screenCornerSet &&
        !hasAudioPermission &&
        !permissionDismissed

    val baseDensity = LocalDensity.current
    val uiScale = settings.uiScale.coerceIn(0.80f, 1.25f)
    val scaledDensity = remember(baseDensity, uiScale) {
        Density(
            density = baseDensity.density * uiScale,
            fontScale = baseDensity.fontScale
        )
    }

    FlamingoTheme(
        themeMode = settings.themeMode,
        hapticEnabled = settings.hapticFeedback,
        forceDarkSystemBars = isNowPlayingExpanded
    ) {
        CompositionLocalProvider(
            LocalDensity provides scaledDensity,
            LocalBarBlurEnabled provides settings.barBlurEffect
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val windowMetrics = remember(maxWidth, maxHeight) {
                    ShioriWindowMetrics(widthDp = maxWidth, heightDp = maxHeight)
                }
                val view = LocalView.current
                val activity = remember(view) { view.context.findActivity() }
                val arrModifier = rememberAdaptiveRefreshRateModifier(
                    enabled = settings.adaptiveRefreshRateEnabled,
                    isNowPlayingExpanded = isNowPlayingExpanded,
                    isPlaying = playbackState.isPlaying,
                    hasAmbientMotion = settings.fluidShaderEnabled || settings.nowPlayingBackgroundEffect,
                    view = view,
                    activity = activity,
                    rotationBoostKey = windowMetrics.isLandscape
                )
                DisposableEffect(isNowPlayingExpanded, activity) {
                    val window = activity?.window
                    if (window != null) {
                        val targetAnim = if (isNowPlayingExpanded) {
                            WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
                        } else {
                            WindowManager.LayoutParams.ROTATION_ANIMATION_ROTATE
                        }
                        if (window.attributes.rotationAnimation != targetAnim) {
                            val lp = window.attributes
                            lp.rotationAnimation = targetAnim
                            window.attributes = lp
                        }
                    }
                    onDispose {
                        if (window != null &&
                            window.attributes.rotationAnimation != WindowManager.LayoutParams.ROTATION_ANIMATION_ROTATE
                        ) {
                            val lp = window.attributes
                            lp.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_ROTATE
                            window.attributes = lp
                        }
                    }
                }
                val shouldHideSystemBars = shouldHideLandscapeSystemBars(
                    isNowPlayingExpanded = isNowPlayingExpanded,
                    isLandscape = windowMetrics.isLandscape,
                    isTablet = windowMetrics.isTablet,
                    immersiveEnabled = settings.landscapePhoneImmersiveEnabled
                )
                DisposableEffect(shouldHideSystemBars, lifecycleOwner, view) {
                    fun applySystemBars(hide: Boolean) {
                        val window = activity?.window ?: return
                        val controller = WindowCompat.getInsetsController(window, view)
                        controller.systemBarsBehavior =
                            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        if (hide) {
                            controller.hide(WindowInsetsCompat.Type.systemBars())
                        } else {
                            controller.show(WindowInsetsCompat.Type.systemBars())
                        }
                    }

                    applySystemBars(shouldHideSystemBars)
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME && shouldHideSystemBars) {
                            applySystemBars(true)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        if (shouldHideSystemBars) {
                            applySystemBars(false)
                        }
                    }
                }
                val shioriStrings = remember(context.resources.configuration) {
                    resolveShioriStrings(ShioriLanguage.AUTO)
                }
                val formFactor = if (windowMetrics.isTablet) {
                    ShioriFormFactor.TABLET_DEX
                } else {
                    ShioriFormFactor.PHONE
                }
                CompositionLocalProvider(
                    LocalWindowMetrics provides windowMetrics,
                    LocalShioriStrings provides shioriStrings,
                    LocalShioriFormFactor provides formFactor
                ) {
                    NowPlayingSheet(
                        currentTrack = playbackState.currentTrack,
                        isPlaying = playbackState.isPlaying,
                        settings = settings,
                        showBottomBar = true,
                        selectedTab = selectedTab,
                        isHomeRoot = isHomeRoot,
                        activeRouteKey = activeRouteKey,
                        initialExpanded = isNowPlayingExpanded,
                        onSelectTab = { tab ->
                            selectedTab = tab
                            if (!isHomeRoot) {
                                navController.popBackStack(AppDestination.HomeRoot, inclusive = false)
                            }
                        },
                        onNavigateDestination = { dest ->
                            navController.navigate(dest) {
                                popUpTo(AppDestination.HomeRoot) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onNext = viewModel::seekToNext,
                        onExpandedChanged = { isNowPlayingExpanded = it },
                        modifier = Modifier
                            .fillMaxSize()
                            .then(arrModifier)
                    ) {
                        FlamingoNavHost(
                            navController = navController,
                            selectedTab = selectedTab,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (showCornerSheet) {
                        ScreenCornerSetDialog(
                            initialCornerDp = settings.screenCornerDp,
                            dismissOnBackPress = false,
                            onSave = { corner ->
                                viewModel.saveScreenCorner(corner)
                                cornerDialogDismissed = true
                            },
                            onDismiss = {
                                cornerDialogDismissed = true
                            }
                        )
                    }

                    if (showPermissionSheet) {
                        FlamingoOptionSheet(
                            title = stringResource(id = R.string.permission_grant_title),
                            subTitle = stringResource(id = R.string.permission_grant_subtitle),
                            cornerRadius = settings.screenCornerDp.dp,
                            positiveText = stringResource(id = R.string.permission_grant_button_positive),
                            negativeText = stringResource(id = R.string.permission_grant_button_negative),
                            icon = {
                                Icon(
                                    imageVector = ShioriIcons.LibraryMusic,
                                    contentDescription = null,
                                    tint = FlamingoTheme.colors.primary,
                                    modifier = Modifier.size(56.dp)
                                )
                            },
                            onPositive = {
                                val permissions = buildList {
                                    add(audioPermission)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }.toTypedArray()
                                permissionLauncher.launch(permissions)
                            },
                            onNegative = { permissionDismissed = true },
                            onDismissRequest = { permissionDismissed = true }
                        ) {
                            Text(
                                text = stringResource(id = R.string.permission_grant_desc),
                                fontSize = 14.5.sp,
                                color = FlamingoTheme.colors.textSecondary,
                                textAlign = TextAlign.Center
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

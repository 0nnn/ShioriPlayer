package com.asahi.shiori.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Density
import com.asahi.shiori.ui.settings.*
import com.asahi.shiori.desktop.data.resetLyricSettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopOutputNotice
import com.asahi.shiori.desktop.audio.DesktopOutputNoticeKind
import com.asahi.shiori.desktop.audio.DesktopPlaybackController
import com.asahi.shiori.desktop.data.DesktopAppPaths
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopResourceRegistry
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.desktop.ui.DesktopFullscreenController
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.lyrics.ai.AiTranslationCache
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.ruby.RubyDictRepository
import com.asahi.shiori.playback.FilePlaybackSessionStore
import com.asahi.shiori.playback.SleepTimerManager
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoValueSlider
import com.asahi.shiori.ui.components.LocalShioriFormFactor
import com.asahi.shiori.ui.components.LocalShioriPlatformHost
import com.asahi.shiori.ui.components.ShioriFormFactor
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.ShioriPlatformHost
import com.asahi.shiori.ui.screens.RegisterWorkspaceModal
import com.asahi.shiori.ui.screens.ShioriWorkspaceScreen
import com.asahi.shiori.ui.screens.WorkspaceShortcutController
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.strings.ShioriLanguage
import com.asahi.shiori.ui.strings.ShioriStrings
import com.asahi.shiori.ui.strings.resolveShioriStrings
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image as SkiaImage
import java.awt.Desktop
import java.awt.Dimension
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import java.net.URI
import java.util.Locale
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import kotlin.math.roundToInt

fun main(args: Array<String>) {
    if ("--verify-packaged-runtime" in args) {
        val resultFile = args.firstOrNull { it.startsWith("--verify-result-file=") }
            ?.removePrefix("--verify-result-file=")
            ?.takeIf { it.isNotBlank() }
        PackagedRuntimeSelfCheck.runAndExit(resultFile)
        return
    }
    application {
    val appScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val settingsStore = remember { DesktopSettingsStore() }
    val shortcutController = remember { WorkspaceShortcutController() }
    val scanner = remember { DesktopAudioScanner() }
    val libraryRepo = remember {
        DesktopLibraryRepository(
            settingsStore = settingsStore,
            scanner = scanner,
            scope = appScope,
            indexCacheFile = DesktopAppPaths.libraryIndexFile
        )
    }
    val rubyDictRepository = remember { RubyDictRepository(DesktopAppPaths.rubyDictCacheDir) }
    val aiTranslationService = remember { AiTranslationService() }
    val aiTranslationCache = remember { AiTranslationCache(DesktopAppPaths.aiTranslationCacheDir) }
    val sleepTimerManager = remember { SleepTimerManager(appScope, System::currentTimeMillis) }
    val sessionStore = remember { FilePlaybackSessionStore(DesktopAppPaths.playbackSessionFile) }
    val resourceRegistry = remember { DesktopResourceRegistry(DesktopAppPaths.resourceMapFile) }
    val audioEngine = remember { DesktopAudioEngine() }
    val playbackController = remember {
        DesktopPlaybackController(
            engine = audioEngine,
            scanner = scanner,
            libraryRepository = libraryRepo,
            settingsStore = settingsStore,
            scope = appScope,
            rubyDictRepository = rubyDictRepository,
            aiTranslationService = aiTranslationService,
            aiTranslationCache = aiTranslationCache,
            sleepTimerManager = sleepTimerManager,
            sessionStore = sessionStore,
            resourceRegistry = resourceRegistry
        )
    }
    val windowIcon = remember { loadDesktopWindowIcon() }
    val closeApp: () -> Unit = {
        playbackController.close()
        appScope.cancel()
        exitApplication()
    }

    LaunchedEffect(sleepTimerManager) {
        sleepTimerManager.exitAppEvents.collect {
            closeApp()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            playbackController.close()
            appScope.cancel()
        }
    }

    val windowState = rememberWindowState(
        size = DpSize(1260.dp, 840.dp),
        position = WindowPosition(Alignment.Center)
    )
    val fullscreenController = remember { DesktopFullscreenController() }
    var hostWindow by remember { mutableStateOf<java.awt.Window?>(null) }
    var currentUseDark by remember { mutableStateOf(true) }

    Window(
        onCloseRequest = closeApp,
        state = windowState,
        title = "Shiori",
        icon = windowIcon,
        onKeyEvent = { event ->
            if (event.type != KeyEventType.KeyDown) return@Window false
            when (event.key) {
                Key.F11 -> {
                    if (shortcutController.isImeComposing || shortcutController.isModalOpen) {
                        false
                    } else {
                        hostWindow?.let { fullscreenController.toggleFullscreen(it, currentUseDark) }
                        true
                    }
                }
                Key.Escape -> {
                    if (shortcutController.isImeComposing || shortcutController.isModalOpen || shortcutController.isTextInputFocused) {
                        false
                    } else if (fullscreenController.isFullscreen) {
                        hostWindow?.let { fullscreenController.toggleFullscreen(it, currentUseDark) }
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
    ) {
        val appSettings by settingsStore.settings.collectAsState()
        val systemDark = isSystemInDarkTheme()
        val useDark = when (appSettings.themeMode) {
            ThemeMode.AUTO -> systemDark
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
        }
        SideEffect {
            hostWindow = window
            currentUseDark = useDark
        }
        LaunchedEffect(window, useDark, fullscreenController.isFullscreen) {
            if (!fullscreenController.isFullscreen) {
                fullscreenController.applyTitleBarTheme(window, useDark)
            }
        }
        window.minimumSize = Dimension(680, 540)

        DisposableEffect(window) {
            val dropTarget = DropTarget(
                window.contentPane,
                DnDConstants.ACTION_COPY,
                object : DropTargetAdapter() {
                    override fun drop(dtde: DropTargetDropEvent) {
                        runCatching {
                            if (!dtde.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                                dtde.rejectDrop()
                                return
                            }
                            dtde.acceptDrop(DnDConstants.ACTION_COPY)
                            @Suppress("UNCHECKED_CAST")
                            val dropped = dtde.transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>
                                ?: emptyList()
                            dtde.dropComplete(true)
                            if (dropped.isNotEmpty()) {
                                appScope.launch {
                                    val dirs = linkedSetOf<File>()
                                    val audioFiles = mutableListOf<File>()
                                    for (entry in dropped) {
                                        if (entry.isDirectory) {
                                            dirs.add(entry)
                                        } else if (entry.isFile && entry.extension.lowercase() in DesktopAudioScanner.SUPPORTED_EXTENSIONS) {
                                            audioFiles.add(entry)
                                            entry.parentFile?.let(dirs::add)
                                        }
                                    }
                                    for (dir in dirs) {
                                        libraryRepo.addMusicFolder(dir)
                                    }
                                    val firstDroppedUri = audioFiles.firstOrNull()?.toURI()?.toString()
                                    if (firstDroppedUri != null) {
                                        val all = libraryRepo.tracks.value
                                        val match = all.firstOrNull { it.uri == firstDroppedUri }
                                        if (match != null) {
                                            playbackController.playTrack(match, all)
                                        }
                                    }
                                }
                            }
                        }.onFailure {
                            runCatching { dtde.dropComplete(false) }
                        }
                    }
                },
                true
            )
            onDispose {
                dropTarget.isActive = false
                window.contentPane.dropTarget = null
            }
        }

        ShioriDesktopApp(
            settingsStore = settingsStore,
            libraryRepo = libraryRepo,
            playbackController = playbackController,
            rubyDictRepository = rubyDictRepository,
            aiTranslationCache = aiTranslationCache,
            aiTranslationService = aiTranslationService,
            shortcutController = shortcutController,
            isFullscreen = fullscreenController.isFullscreen,
            onToggleFullscreen = { fullscreenController.toggleFullscreen(window, useDark) }
        )
    }
    }
}

internal fun formatDesktopOutputBanner(
    notice: DesktopOutputNotice?,
    lastError: String?,
    strings: ShioriStrings
): String? {
    if (notice == null) return lastError
    val name = notice.deviceName?.takeIf { it.isNotBlank() }
    return when (notice.kind) {
        DesktopOutputNoticeKind.DEVICE_DISCONNECTED ->
            if (name != null) strings.outputDisconnectedNamedFormat(name)
            else strings.outputDisconnectedUnknown
        DesktopOutputNoticeKind.DEVICE_GONE -> strings.outputDeviceGone
        DesktopOutputNoticeKind.SWITCH_FAILED ->
            if (name != null) strings.outputSwitchFailedNamedFormat(name)
            else strings.outputSwitchFailed
        DesktopOutputNoticeKind.OUTPUT_FAILED ->
            notice.detail?.takeIf { it.isNotBlank() } ?: strings.outputSwitchFailed
    }
}

@Composable
fun ShioriDesktopApp(
    settingsStore: DesktopSettingsStore,
    libraryRepo: DesktopLibraryRepository,
    playbackController: DesktopPlaybackController,
    rubyDictRepository: RubyDictRepository,
    aiTranslationCache: AiTranslationCache,
    aiTranslationService: AiTranslationService,
    shortcutController: WorkspaceShortcutController = remember { WorkspaceShortcutController() },
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val persistedConfig by settingsStore.config.collectAsState()
    val appSettings by settingsStore.settings.collectAsState()
    val credentialPersistenceAvailable by settingsStore.credentialPersistenceAvailable.collectAsState()
    val lastError by playbackController.lastError.collectAsState()
    val outputNotice by playbackController.outputNotice.collectAsState()
    val language = remember(persistedConfig.appLanguage) {
        ShioriLanguage.fromStored(persistedConfig.appLanguage)
    }
    val resolvedStrings = remember(language) { resolveShioriStrings(language) }
    val effectiveErrorBanner = remember(outputNotice, lastError, resolvedStrings) {
        formatDesktopOutputBanner(outputNotice, lastError, resolvedStrings)
    }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2200L)
            toastMessage = null
        }
    }

    LaunchedEffect(Unit) {
        libraryRepo.initializeLibrary()
        playbackController.restoreSavedSession()
    }

    val platformHost = remember(isFullscreen, onToggleFullscreen) {
        ShioriPlatformHost(
            formFactor = ShioriFormFactor.DESKTOP,
            isFullscreen = isFullscreen,
            supportsFullscreenToggle = true,
            onToggleFullscreen = onToggleFullscreen,
            onCopyToClipboard = { _, text ->
                runCatching {
                    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                    clipboard.setContents(StringSelection(text), null)
                }
            },
            onOpenExternalUrl = { url ->
                runCatching {
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().browse(URI(url))
                    }
                }
            },
            onShowMessage = { msg ->
                toastMessage = msg
            }
        )
    }

    val pickFolderAction: () -> Unit = {
        pickDirectoryAsync { chosen ->
            if (chosen != null) {
                scope.launch { libraryRepo.addMusicFolder(chosen) }
            }
        }
    }

    CompositionLocalProvider(
        LocalShioriFormFactor provides ShioriFormFactor.DESKTOP,
        LocalShioriPlatformHost provides platformHost
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val base = LocalDensity.current
            val scaled = Density(base.density * appSettings.uiScale.coerceIn(0.8f, 1.25f), base.fontScale)
            CompositionLocalProvider(LocalDensity provides scaled) {
                ShioriWorkspaceScreen(
                    playbackPort = playbackController,
                    libraryPort = libraryRepo,
                    settingsPort = settingsStore,
                    language = language,
                    errorBanner = effectiveErrorBanner,
                    onDismissErrorBanner = { playbackController.clearLastError() },
                    onRefreshAudioOutputs = {
                        scope.launch(Dispatchers.IO) {
                            playbackController.refreshAudioOutputs()
                        }
                    },
                    showVolumeSlider = true,
                    shortcutController = shortcutController,
                    emptyState = {
                        DesktopEmptyLibraryCard(onAddFolder = pickFolderAction)
                    },
                    settingsContent = {
                        DesktopSettingsPane(
                            settings = appSettings,
                            language = language,
                            musicFolders = persistedConfig.musicFolders,
                            backendLabel = playbackController.backendLabel,
                            library = libraryRepo,
                            dictionary = rubyDictRepository,
                            translations = aiTranslationCache,
                            service = aiTranslationService,
                            credentialPersistenceAvailable = credentialPersistenceAvailable,
                            clearTranslationSession = playbackController::clearAutoTranslationSession,
                            onSelectLanguage = { lang ->
                                scope.launch { settingsStore.updateConfig { it.copy(appLanguage = lang.tag) } }
                            },
                            onUpdateSettings = { transform ->
                                scope.launch {
                                    val previous = settingsStore.settings.value
                                    settingsStore.update(transform)
                                    val next = settingsStore.settings.value
                                    if (previous.excludeUnderOneMinute != next.excludeUnderOneMinute ||
                                        previous.readEmbeddedCover != next.readEmbeddedCover
                                    ) libraryRepo.refreshLibrary()
                                }
                            },
                            onAddFolder = pickFolderAction,
                            onRemoveFolder = { path -> scope.launch { libraryRepo.removeMusicFolder(path) } },
                            onRescan = { scope.launch { libraryRepo.refreshLibrary() } }
                        )
                    }
                )
            }

            AnimatedVisibility(
                visible = toastMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .shadow(14.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.4f))
                        .clip(CircleShape)
                        .background(Color(0xE61F2028))
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = toastMessage.orEmpty(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.94f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopSettingsPane(
    settings: AppSettings,
    language: ShioriLanguage,
    musicFolders: List<String>,
    backendLabel: String,
    library: DesktopLibraryRepository,
    dictionary: RubyDictRepository,
    translations: AiTranslationCache,
    service: AiTranslationService,
    credentialPersistenceAvailable: Boolean,
    clearTranslationSession: () -> Unit,
    onSelectLanguage: (ShioriLanguage) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onAddFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRescan: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current

    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val scope = rememberCoroutineScope()
    AnimatedContent(targetState = page, label = "settings_page") { target ->
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 132.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                if (target != null) {
                    val title = when (target) {
                        SettingsPage.LIBRARY -> strings.settingsOverview
                        SettingsPage.APPEARANCE -> strings.settingsAppearance
                        SettingsPage.TRANSLATION -> strings.lyricServices.translation
                        SettingsPage.LYRICS -> strings.settingsLyrics
                        SettingsPage.ABOUT -> strings.settingsAbout
                    }
                    SettingsPageHeader(title) { page = null }
                }
                when (target) {
                    null -> SettingsRootContent(null, { page = it }) {
                        SettingsGroupSpacer()
                        LegacyPlaybackSettings(
                            settings = settings,
                            backendLabel = backendLabel,
                            onUpdateSettings = onUpdateSettings,
                            onClearHistory = { scope.launch { library.clearHistory() } }
                        )
                    }
                    SettingsPage.TRANSLATION -> {
                        LaunchedEffect(translations) { translations.loadLocalStats() }
                        val count by translations.entryCount.collectAsState()
                        TranslationSettingsContent(
                            settings, count,
                            onEnable = { v -> onUpdateSettings { it.copy(aiAutoTranslateEnabled = v) } },
                            onTarget = { v -> onUpdateSettings { it.copy(aiTargetLanguage = v) } },
                            onSave = { config ->
                                onUpdateSettings {
                                    it.copy(aiApiBaseUrl = config.baseUrl, aiApiKey = config.apiKey, aiModel = config.model)
                                }
                            },
                            onTest = service::testConnection,
                            onClear = {
                                scope.launch {
                                    kotlinx.coroutines.withContext(Dispatchers.IO) { translations.clearAll() }
                                    clearTranslationSession()
                                }
                            },
                            credentialPersistenceAvailable = credentialPersistenceAvailable
                        )
                    }
                    SettingsPage.LYRICS -> {
                        LyricSettingsContent(
                            settings = settings,
                            onLyricFontSizeSp = { v -> onUpdateSettings { it.copy(lyricFontSizeSp = v) } },
                            onLyricWeight = { v -> onUpdateSettings { it.copy(lyricWeight = v) } },
                            onLyricLineBalance = { v -> onUpdateSettings { it.copy(lyricLineBalance = v) } },
                            onLyricBlurEffect = { v -> onUpdateSettings { it.copy(lyricBlurEffect = v) } },
                            onNowPlayingTranslation = { v -> onUpdateSettings { it.copy(nowPlayingTranslation = v) } },
                            onLyricFuriganaEnabled = { v -> onUpdateSettings { it.copy(lyricFuriganaEnabled = v) } },
                            onLyricCleanRedundantRuby = { v -> onUpdateSettings { it.copy(lyricCleanRedundantRuby = v) } },
                            onEmbeddedLyricsFirst = { v -> onUpdateSettings { it.copy(embeddedLyricsFirst = v) } },
                            onLyricFilterCredits = { v -> onUpdateSettings { it.copy(lyricFilterCredits = v) } },
                            onLandscapeVerticalCjkEnabled = { v -> onUpdateSettings { it.copy(landscapeVerticalCjkEnabled = v) } },
                            onReset = { onUpdateSettings { it.resetLyricSettings() } }
                        )
                        LaunchedEffect(dictionary) { dictionary.loadLocalStats() }
                        val info by dictionary.cacheInfo.collectAsState()
                        val handler = LocalUriHandler.current
                        RubyDictionaryContent(
                            settings, info.cachedSongCount,
                            onEnable = { v -> onUpdateSettings { it.copy(onlineRubyDictEnabled = v) } },
                            onSource = { repo, api ->
                                onUpdateSettings { it.copy(rubyDictRepoUrl = repo, rubyDictApiUrl = api) }
                            },
                            onClear = { scope.launch { dictionary.clearCache() } },
                            onOpen = { url -> runCatching { handler.openUri(url) } }
                        )
                    }
                    SettingsPage.APPEARANCE -> UiSettingsContent(
                        settings, PlatformSettingsCapabilities(), language, onSelectLanguage,
                        onTheme = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
                        onScale = { scale -> onUpdateSettings { it.copy(uiScale = scale) } },
                        onVolume = { show -> onUpdateSettings { it.copy(nowPlayingShowVolumeBar = show) } },
                        onStatic = { enable -> onUpdateSettings { it.copy(fullScreenStaticCover = enable) } },
                        onMotion = { enable -> onUpdateSettings { it.copy(nowPlayingBackgroundEffect = enable) } }
                    )
                    SettingsPage.LIBRARY -> {
                        val tracks by library.tracks.collectAsState()
                        val albums by library.albums.collectAsState()
                        val artists by library.artists.collectAsState()
                        val folders by library.folders.collectAsState()
                        val scanning by library.isScanning.collectAsState()
                        LibraryOverviewContent(
                            settings, tracks.size, albums.size, artists.size, folders, scanning,
                            onRefreshEveryTime = { value -> onUpdateSettings { it.copy(refreshEveryTime = value) } },
                            onExcludeShort = { value -> onUpdateSettings { it.copy(excludeUnderOneMinute = value) } },
                            onEmbeddedCover = { value -> onUpdateSettings { it.copy(readEmbeddedCover = value) } },
                            onRescan = onRescan,
                            onSetHidden = { path, hidden -> scope.launch { library.setFolderHidden(path, hidden) } },
                            roots = musicFolders, onAdd = onAddFolder, onRemove = onRemoveFolder
                        )
                    }
                    SettingsPage.ABOUT -> {
                        val handler = LocalUriHandler.current
                        val icon = remember { loadDesktopWindowIcon() }
                        AboutContent(
                            version = "1.2.0",
                            platform = System.getProperty("os.name") + " · JVM " + System.getProperty("java.version"),
                            engine = backendLabel,
                            onOpenUrl = { runCatching { handler.openUri(it) } },
                            header = {
                                Column(Modifier.fillMaxWidth().padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (icon != null) Image(icon, strings.appName, Modifier.size(78.dp))
                                    Text(strings.appName, color = colors.onBackground, fontSize = 22.sp)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegacyPlaybackSettings(
    settings: AppSettings,
    backendLabel: String,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onClearHistory: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val historyStrings = strings.playbackHistory
    val platformHost = LocalShioriPlatformHost.current
    var showClearHistoryConfirm by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Playback
        SettingsSectionHeader(historyStrings.sectionTitle)
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = historyStrings.searchNotAsPlaylist,
                checked = settings.searchResultNotAsPlaylist,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(searchResultNotAsPlaylist = enabled) }
                }
            )
        }

        // Listening History
        SettingsGroupSpacer(6.dp)
        SettingsSectionHeader(historyStrings.historyTitle)
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = historyStrings.useHistory,
                checked = settings.listenHistoryEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(listenHistoryEnabled = enabled) }
                }
            )
            FlamingoDivider()
            var ratioDraft by remember(settings.historyMinRatioPercent) {
                mutableStateOf(settings.historyMinRatioPercent)
            }
            FlamingoValueSlider(
                title = historyStrings.ratioThreshold,
                valueText = "$ratioDraft%",
                value = ratioDraft.toFloat(),
                valueRange = 10f..100f,
                enabled = settings.listenHistoryEnabled,
                onValueChange = { raw ->
                    ratioDraft = ((raw / 5f).roundToInt() * 5).coerceIn(10, 100)
                },
                onValueChangeFinished = {
                    if (ratioDraft != settings.historyMinRatioPercent) {
                        onUpdateSettings { it.copy(historyMinRatioPercent = ratioDraft) }
                    }
                }
            )
            FlamingoDivider()
            var durationDraft by remember(settings.historyMinDurationSec) {
                mutableStateOf(settings.historyMinDurationSec)
            }
            FlamingoValueSlider(
                title = historyStrings.durationThreshold,
                valueText = String.format(Locale.US, "%02d:%02d", durationDraft / 60, durationDraft % 60),
                value = durationDraft.toFloat(),
                valueRange = 10f..300f,
                enabled = settings.listenHistoryEnabled,
                onValueChange = { raw ->
                    durationDraft = raw.roundToInt().coerceIn(10, 300)
                },
                onValueChangeFinished = {
                    if (durationDraft != settings.historyMinDurationSec) {
                        onUpdateSettings { it.copy(historyMinDurationSec = durationDraft) }
                    }
                }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = historyStrings.clearHistory,
                accentTitle = true,
                onClick = { showClearHistoryConfirm = true }
            )
        }
        SettingsSectionFooter(historyStrings.rulesDesc)

        // Audio
        SettingsGroupSpacer(6.dp)
        SettingsSectionHeader(strings.settingsAudio)
        FlamingoGroupedCard {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(strings.settingsReplayGain, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ReplayGainMode.OFF to strings.replayGainOff,
                        ReplayGainMode.TRACK to strings.replayGainTrack,
                        ReplayGainMode.ALBUM to strings.replayGainAlbum,
                        ReplayGainMode.AUTO to strings.replayGainAuto
                    ).forEach { (mode, label) ->
                        DesktopActionChip(
                            label = label,
                            emphasized = settings.replayGainMode == mode,
                            onClick = { onUpdateSettings { it.copy(replayGainMode = mode) } }
                        )
                    }
                }
            }
            FlamingoDivider(startIndent = 18.dp)
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = strings.settingsAudioBackend,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground
                )
                Text(
                    text = backendLabel,
                    fontSize = 13.sp,
                    color = colors.textSecondary
                )
            }
        }
    }

    if (showClearHistoryConfirm) {
        RegisterWorkspaceModal()
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            containerColor = colors.cardBackground,
            title = {
                Text(
                    text = historyStrings.clearHistory,
                    color = colors.onBackground,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = historyStrings.clearHistoryConfirm,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryConfirm = false
                        onClearHistory()
                        platformHost.onShowMessage(historyStrings.clearedNotice)
                    }
                ) {
                    Text(strings.actionConfirm, color = colors.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) {
                    Text(strings.actionCancel, color = colors.textSecondary)
                }
            }
        )
    }
}

private fun loadDesktopWindowIcon(): Painter? = runCatching {
    val stream = Thread.currentThread().contextClassLoader?.getResourceAsStream("icons/shiori_icon.png")
        ?: return null
    stream.use { input ->
        val bytes = input.readBytes()
        BitmapPainter(SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap())
    }
}.getOrNull()

@Composable
private fun DesktopEmptyLibraryCard(onAddFolder: () -> Unit) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = ShioriIcons.ShioriMark,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = strings.libraryEmptyTitle,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground
            )
            Text(
                text = strings.libraryEmptySubtitle,
                fontSize = 13.5.sp,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            DesktopActionChip(label = strings.libraryChooseFolder, emphasized = true, onClick = onAddFolder)
        }
    }
}

@Composable
private fun DesktopActionChip(
    label: String,
    emphasized: Boolean = false,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (emphasized) colors.primary else colors.surfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (emphasized) Color.White else colors.onBackground
        )
    }
}

private fun pickDirectoryAsync(onResult: (File?) -> Unit) {
    SwingUtilities.invokeLater {
        val chooser = JFileChooser().apply {
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        val approved = chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION
        onResult(if (approved) chooser.selectedFile else null)
    }
}

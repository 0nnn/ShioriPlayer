package com.asahi.shiori.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopPlaybackController
import com.asahi.shiori.desktop.data.DesktopAppPaths
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.desktop.ui.DesktopTitleBar
import com.asahi.shiori.desktop.ui.DesktopWindowController
import com.asahi.shiori.desktop.ui.DesktopWindowResizeHandles
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.lyrics.ai.AiTranslationCache
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.ruby.RubyDictRepository
import com.asahi.shiori.playback.SleepTimerManager
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoSwitch
import com.asahi.shiori.ui.components.LocalShioriFormFactor
import com.asahi.shiori.ui.components.LocalShioriPlatformHost
import com.asahi.shiori.ui.components.ShioriFormFactor
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.ShioriPlatformHost
import com.asahi.shiori.ui.screens.ShioriWorkspaceScreen
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.strings.ShioriLanguage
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
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.io.File
import java.net.URI
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

fun main() = application {
    val appScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val settingsStore = remember { DesktopSettingsStore() }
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
            sleepTimerManager = sleepTimerManager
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
    val windowController = remember { DesktopWindowController() }
    var hostWindow by remember { mutableStateOf<java.awt.Window?>(null) }

    Window(
        onCloseRequest = closeApp,
        state = windowState,
        title = "Shiori",
        icon = windowIcon,
        undecorated = true,
        onKeyEvent = { event ->
            if (event.type != KeyEventType.KeyDown) return@Window false
            when (event.key) {
                Key.F11 -> {
                    hostWindow?.let { windowController.toggleFullscreen(it) }
                    true
                }
                Key.Escape -> if (windowController.isFullscreen) {
                    hostWindow?.let { windowController.toggleFullscreen(it) }
                    true
                } else {
                    false
                }
                else -> false
            }
        }
    ) {
        val appSettings by settingsStore.settings.collectAsState()
        SideEffect {
            hostWindow = window
        }
        window.minimumSize = Dimension(680, 540)

        DisposableEffect(window) {
            val moveListener = object : ComponentAdapter() {
                override fun componentMoved(e: ComponentEvent?) {
                    windowController.onUserDraggedWindow(window)
                }
            }
            window.addComponentListener(moveListener)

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
                window.removeComponentListener(moveListener)
                dropTarget.isActive = false
                window.contentPane.dropTarget = null
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!windowController.isFullscreen) {
                    FlamingoTheme(themeMode = appSettings.themeMode) {
                        DesktopTitleBar(
                            isMaximized = windowController.isMaximized,
                            onMinimize = { windowController.minimize(window) },
                            onToggleMaximize = { windowController.toggleMaximize(window) },
                            onClose = closeApp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    ShioriDesktopApp(
                        settingsStore = settingsStore,
                        libraryRepo = libraryRepo,
                        playbackController = playbackController,
                        isFullscreen = windowController.isFullscreen,
                        onToggleFullscreen = { windowController.toggleFullscreen(window) }
                    )
                }
            }

            DesktopWindowResizeHandles(
                window = window,
                enabled = !windowController.isFullscreen && !windowController.isMaximized
            )
        }
    }
}

@Composable
fun ShioriDesktopApp(
    settingsStore: DesktopSettingsStore,
    libraryRepo: DesktopLibraryRepository,
    playbackController: DesktopPlaybackController,
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val persistedConfig by settingsStore.config.collectAsState()
    val appSettings by settingsStore.settings.collectAsState()
    val lastError by playbackController.lastError.collectAsState()
    val language = remember(persistedConfig.appLanguage) {
        ShioriLanguage.fromStored(persistedConfig.appLanguage)
    }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2200L)
            toastMessage = null
        }
    }

    LaunchedEffect(Unit) {
        libraryRepo.refreshLibrary()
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
            ShioriWorkspaceScreen(
                playbackPort = playbackController,
                libraryPort = libraryRepo,
                settingsPort = settingsStore,
                language = language,
                errorBanner = lastError,
                showVolumeSlider = true,
                emptyState = {
                    DesktopEmptyLibraryCard(onAddFolder = pickFolderAction)
                },
                settingsContent = {
                    DesktopSettingsPane(
                        settings = appSettings,
                        language = language,
                        musicFolders = persistedConfig.musicFolders,
                        backendLabel = playbackController.backendLabel,
                        onSelectTheme = { mode ->
                            scope.launch { settingsStore.update { it.copy(themeMode = mode) } }
                        },
                        onSelectLanguage = { lang ->
                            scope.launch { settingsStore.updateConfig { it.copy(appLanguage = lang.tag) } }
                        },
                        onUpdateSettings = { transform ->
                            scope.launch { settingsStore.update(transform) }
                        },
                        onAddFolder = pickFolderAction,
                        onRemoveFolder = { path -> scope.launch { libraryRepo.removeMusicFolder(path) } },
                        onRescan = { scope.launch { libraryRepo.refreshLibrary() } }
                    )
                }
            )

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
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectLanguage: (ShioriLanguage) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onAddFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRescan: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 28.dp, end = 28.dp, top = 4.dp, bottom = 132.dp)
    ) {
        Column(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Appearance
            SettingsSectionLabel(strings.settingsAppearance)
            FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.settingsTheme, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeMode.AUTO to strings.themeAuto,
                            ThemeMode.LIGHT to strings.themeLight,
                            ThemeMode.DARK to strings.themeDark
                        ).forEach { (mode, label) ->
                            DesktopActionChip(
                                label = label,
                                emphasized = settings.themeMode == mode,
                                onClick = { onSelectTheme(mode) }
                            )
                        }
                    }
                }
                FlamingoDivider(startIndent = 18.dp)
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.settingsLanguage, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ShioriLanguage.AUTO to strings.languageAuto,
                            ShioriLanguage.ZH_CN to "简体中文",
                            ShioriLanguage.ZH_TW to "繁體中文",
                            ShioriLanguage.JA to "日本語",
                            ShioriLanguage.EN to "English"
                        ).forEach { (lang, label) ->
                            DesktopActionChip(
                                label = label,
                                emphasized = language == lang,
                                onClick = { onSelectLanguage(lang) }
                            )
                        }
                    }
                }
            }

            // Library
            SettingsSectionLabel(strings.settingsLibrary)
            FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${strings.settingsMusicFolders} (${musicFolders.size})",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DesktopActionChip(label = strings.actionRescan, onClick = onRescan)
                            DesktopActionChip(label = strings.actionAddFolder, emphasized = true, onClick = onAddFolder)
                        }
                    }
                    if (musicFolders.isEmpty()) {
                        Text(
                            text = strings.settingsNoFoldersHint,
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        musicFolders.forEach { folderPath ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = folderPath,
                                    fontSize = 13.5.sp,
                                    color = colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                DesktopActionChip(label = strings.actionRemove, onClick = { onRemoveFolder(folderPath) })
                            }
                        }
                    }
                }
                FlamingoDivider(startIndent = 18.dp)
                SettingsToggleRow(
                    title = strings.settingsExcludeShort,
                    checked = settings.excludeUnderOneMinute,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(excludeUnderOneMinute = enabled) }
                        onRescan()
                    }
                )
            }

            // Lyrics
            SettingsSectionLabel(strings.settingsLyrics)
            FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
                SettingsToggleRow(
                    title = strings.settingsShowTranslation,
                    checked = settings.nowPlayingTranslation,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(nowPlayingTranslation = v) } }
                )
                FlamingoDivider(startIndent = 18.dp)
                SettingsToggleRow(
                    title = strings.settingsShowRuby,
                    checked = settings.lyricFuriganaEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(lyricFuriganaEnabled = v) } }
                )
                FlamingoDivider(startIndent = 18.dp)
                SettingsToggleRow(
                    title = strings.settingsCleanRedundantRuby,
                    checked = settings.lyricCleanRedundantRuby,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(lyricCleanRedundantRuby = v) } }
                )
                FlamingoDivider(startIndent = 18.dp)
                SettingsToggleRow(
                    title = strings.settingsVerticalCjk,
                    checked = settings.landscapeVerticalCjkEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(landscapeVerticalCjkEnabled = v) } }
                )
                FlamingoDivider(startIndent = 18.dp)
                SettingsToggleRow(
                    title = strings.settingsFilterCredits,
                    checked = settings.lyricFilterCredits,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(lyricFilterCredits = v) } }
                )
                FlamingoDivider(startIndent = 18.dp)
                SettingsToggleRow(
                    title = strings.settingsEmbeddedLyricsFirst,
                    checked = settings.embeddedLyricsFirst,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(embeddedLyricsFirst = v) } }
                )
            }

            // Audio
            SettingsSectionLabel(strings.settingsAudio)
            FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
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
    }
}

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = FlamingoTheme.colors.textSecondary,
        modifier = Modifier.padding(start = 14.dp, top = 2.dp)
    )
}

@Composable
private fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = FlamingoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            color = colors.onBackground,
            modifier = Modifier.weight(1f)
        )
        FlamingoSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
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

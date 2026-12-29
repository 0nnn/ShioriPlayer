package com.asahi.shiori.desktop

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.screens.ShioriWorkspaceScreen
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.awt.Dimension
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

fun main() = application {
    val appScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val settingsStore = remember { DesktopSettingsStore() }
    val scanner = remember { DesktopAudioScanner() }
    val libraryRepo = remember { DesktopLibraryRepository(settingsStore, scanner, appScope) }
    val audioEngine = remember { DesktopAudioEngine() }
    val playbackController = remember {
        DesktopPlaybackController(audioEngine, scanner, libraryRepo, settingsStore, appScope)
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

    Window(
        onCloseRequest = {
            playbackController.close()
            appScope.cancel()
            exitApplication()
        },
        state = windowState,
        title = "Shiori"
    ) {
        window.minimumSize = Dimension(680, 540)
        ShioriDesktopApp(
            settingsStore = settingsStore,
            libraryRepo = libraryRepo,
            playbackController = playbackController
        )
    }
}

@Composable
fun ShioriDesktopApp(
    settingsStore: DesktopSettingsStore,
    libraryRepo: DesktopLibraryRepository,
    playbackController: DesktopPlaybackController
) {
    val scope = rememberCoroutineScope()
    val persistedConfig by settingsStore.config.collectAsState()
    val isScanning by libraryRepo.isScanning.collectAsState()
    val lastError by playbackController.lastError.collectAsState()

    val hostSubtitle = remember {
        "${System.getProperty("os.name")} · ${System.getProperty("os.arch")}"
    }

    LaunchedEffect(Unit) {
        libraryRepo.refreshLibrary()
    }

    val pickFolderAction: () -> Unit = {
        pickDirectoryAsync { chosen ->
            if (chosen != null) {
                scope.launch { libraryRepo.addMusicFolder(chosen) }
            }
        }
    }

    ShioriWorkspaceScreen(
        playbackPort = playbackController,
        libraryPort = libraryRepo,
        settingsPort = settingsStore,
        subtitle = hostSubtitle,
        statusText = playbackController.backendLabel,
        errorBanner = lastError,
        showVolumeSlider = true,
        headerActions = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DesktopChip(label = "Add Folder", emphasized = true, onClick = pickFolderAction)
                DesktopChip(
                    label = if (isScanning) "Scanning..." else "Rescan",
                    onClick = { scope.launch { libraryRepo.refreshLibrary() } }
                )
            }
        },
        emptyState = {
            DesktopEmptyLibraryCard(onAddFolder = pickFolderAction)
        },
        settingsContent = {
            DesktopSettingsPane(
                musicFolders = persistedConfig.musicFolders,
                backendLabel = playbackController.backendLabel,
                onAddFolder = pickFolderAction,
                onRemoveFolder = { path -> scope.launch { libraryRepo.removeMusicFolder(path) } }
            )
        }
    )
}

@Composable
private fun DesktopSettingsPane(
    musicFolders: List<String>,
    backendLabel: String,
    onAddFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit
) {
    val colors = FlamingoTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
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
                        text = "Music Folders (${musicFolders.size})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground
                    )
                    DesktopChip(label = "Add Folder", emphasized = true, onClick = onAddFolder)
                }
                if (musicFolders.isEmpty()) {
                    Text(
                        text = "No folders configured yet. Add a folder containing FLAC, MP3, M4A, OGG, OPUS, or WAV files.",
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
                                fontSize = 13.sp,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            DesktopChip(label = "Remove", onClick = { onRemoveFolder(folderPath) })
                        }
                    }
                }
            }
            FlamingoDivider(startIndent = 18.dp)
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Desktop Audio Backend",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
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

@Composable
private fun DesktopEmptyLibraryCard(onAddFolder: () -> Unit) {
    val colors = FlamingoTheme.colors
    FlamingoGroupedCard(modifier = Modifier.padding(horizontal = 0.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = ShioriIcons.LibraryMusic,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = "Your Shiori Desktop Library is Empty",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground
            )
            Text(
                text = "Add a local folder to browse albums, artists, cover art, and Japanese ruby lyrics.",
                fontSize = 13.sp,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            DesktopChip(label = "Choose Music Folder", emphasized = true, onClick = onAddFolder)
        }
    }
}

@Composable
private fun DesktopChip(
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
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (emphasized) Color.White else colors.onBackground
        )
    }
}

private fun pickDirectoryAsync(onResult: (File?) -> Unit) {
    SwingUtilities.invokeLater {
        val chooser = JFileChooser().apply {
            dialogTitle = "Select Music Folder"
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        val approved = chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION
        onResult(if (approved) chooser.selectedFile else null)
    }
}

package com.asahi.shiori.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.Folder
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.ui.components.*
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.strings.ShioriLanguage
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlin.math.roundToInt

enum class SettingsPage { LIBRARY, APPEARANCE, LYRICS, TRANSLATION, ABOUT }

data class PlatformSettingsCapabilities(
    val haptics: Boolean = false,
    val barBlur: Boolean = false,
    val languagePicker: Boolean = true
)

@Composable
fun SettingsRootContent(
    selected: SettingsPage?,
    onNavigate: (SettingsPage) -> Unit,
    platformExtraEntries: @Composable () -> Unit = {}
) {
    val s = LocalShioriStrings.current
    FlamingoGroupedCard {
        SettingsNavigationRow(s.settingsOverview, selected = selected == SettingsPage.LIBRARY) {
            onNavigate(SettingsPage.LIBRARY)
        }
        FlamingoDivider()
        SettingsNavigationRow(s.settingsAppearance, selected = selected == SettingsPage.APPEARANCE) {
            onNavigate(SettingsPage.APPEARANCE)
        }
        FlamingoDivider()
        SettingsNavigationRow(s.settingsLyrics, selected = selected == SettingsPage.LYRICS) {
            onNavigate(SettingsPage.LYRICS)
        }
        FlamingoDivider()
        SettingsNavigationRow(s.lyricServices.translation, selected = selected == SettingsPage.TRANSLATION) {
            onNavigate(SettingsPage.TRANSLATION)
        }
    }
    platformExtraEntries()
    SettingsGroupSpacer()
    FlamingoGroupedCard {
        SettingsNavigationRow(s.settingsAbout, selected = selected == SettingsPage.ABOUT) {
            onNavigate(SettingsPage.ABOUT)
        }
    }
    SettingsGroupSpacer(24.dp)
}

@Composable
fun SettingsPageHeader(title: String, onBack: () -> Unit) {
    val s = LocalShioriStrings.current
    SettingsNavigationRow(title, accentTitle = true, trailing = {
        Text(s.actionBack, color = FlamingoTheme.colors.primary)
    }, onClick = onBack)
}

@Composable
fun LibraryOverviewContent(
    settings: AppSettings,
    trackCount: Int,
    albumCount: Int,
    artistCount: Int,
    folders: List<Folder>,
    scanning: Boolean,
    onRefreshEveryTime: (Boolean) -> Unit,
    onExcludeShort: (Boolean) -> Unit,
    onEmbeddedCover: (Boolean) -> Unit,
    onRescan: () -> Unit,
    onSetHidden: (String, Boolean) -> Unit,
    roots: List<String> = emptyList(),
    onAdd: (() -> Unit)? = null,
    onRemove: (String) -> Unit = {},
    onOpen: ((String, String) -> Unit)? = null,
    folderIcon: @Composable () -> Unit = {}
) {
    val s = LocalShioriStrings.current
    FlamingoGroupedCard {
        Row(Modifier.fillMaxWidth().padding(16.dp)) {
            listOf(s.navSongs to trackCount, s.navAlbums to albumCount,
                s.navArtists to artistCount, s.settingsFolders to folders.size).forEach { (label, count) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(count.toString(), color = FlamingoTheme.colors.primary, fontSize = 18.sp)
                    Text(label, color = FlamingoTheme.colors.textSecondary, fontSize = 12.sp)
                }
            }
        }
        FlamingoDivider()
        SettingsSwitchRow(s.settingsRefresh, settings.refreshEveryTime, onRefreshEveryTime)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsExcludeShort, settings.excludeUnderOneMinute, onExcludeShort)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsCover, settings.readEmbeddedCover, onEmbeddedCover)
        FlamingoDivider()
        SettingsNavigationRow(
            title = if (scanning) s.actionScanning else s.actionRescan,
            accentTitle = true, enabled = !scanning, onClick = onRescan,
            trailing = if (scanning) ({
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            }) else null
        )
    }
    if (onAdd != null) {
        SettingsGroupSpacer()
        SettingsSectionHeader(s.settingsMusicFolders)
        FlamingoGroupedCard {
            SettingsNavigationRow(s.actionAddFolder, accentTitle = true, onClick = onAdd)
            roots.forEach { path ->
                FlamingoDivider()
                SettingsNavigationRow(path, trailing = {
                    Text(s.actionRemove, color = FlamingoTheme.colors.primary)
                }) { onRemove(path) }
            }
        }
        if (roots.isEmpty()) SettingsSectionFooter(s.settingsNoFoldersHint)
    }
    SettingsGroupSpacer()
    SettingsSectionHeader(s.settingsFolders)
    FlamingoGroupedCard {
        folders.forEachIndexed { index, folder ->
            key(folder.path) {
                if (index > 0) FlamingoDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    folderIcon()
                    val toggle: (Boolean) -> Unit = { onSetHidden(folder.path, !it) }
                    if (onOpen == null) {
                        SettingsSwitchRow(folder.name, !folder.isHidden, toggle,
                            desc = s.songsCountFormat(folder.trackCount) + " · " + folder.path)
                    } else {
                        SettingsNavigationRow(folder.name, s.songsCountFormat(folder.trackCount),
                            trailing = { FlamingoSwitch(!folder.isHidden, toggle) }
                        ) { onOpen(folder.path, folder.name) }
                    }
                }
            }
        }
    }
    SettingsGroupSpacer(24.dp)
}

@Composable
fun UiSettingsContent(
    settings: AppSettings,
    capabilities: PlatformSettingsCapabilities,
    language: ShioriLanguage,
    onLanguage: (ShioriLanguage) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onScale: (Float) -> Unit,
    onVolume: (Boolean) -> Unit,
    onStatic: (Boolean) -> Unit,
    onMotion: (Boolean) -> Unit,
    onHaptic: (Boolean) -> Unit = {},
    onBlur: (Boolean) -> Unit = {},
    platformRows: @Composable () -> Unit = {}
) {
    val s = LocalShioriStrings.current
    FlamingoGroupedCard {
        SettingsSelectRow(s.settingsTheme, listOf(ThemeMode.AUTO to s.themeAuto,
            ThemeMode.DARK to s.themeDark, ThemeMode.LIGHT to s.themeLight), settings.themeMode, onTheme)
        if (capabilities.languagePicker) {
            FlamingoDivider()
            SettingsSelectRow(s.settingsLanguage, listOf(ShioriLanguage.AUTO to s.languageAuto,
                ShioriLanguage.ZH_CN to "简体中文", ShioriLanguage.ZH_TW to "繁體中文",
                ShioriLanguage.JA to "日本語", ShioriLanguage.EN to "English"), language, onLanguage)
        }
        if (capabilities.haptics) {
            FlamingoDivider()
            SettingsSwitchRow(s.settingsHaptic, settings.hapticFeedback, onHaptic)
        }
        if (capabilities.barBlur) {
            FlamingoDivider()
            SettingsSwitchRow(s.settingsBlur, settings.barBlurEffect, onBlur)
        }
        platformRows()
    }
    SettingsGroupSpacer()
    FlamingoGroupedCard {
        // Commit on release so changing density cannot move the slider during a drag.
        var draft by remember(settings.uiScale) { mutableFloatStateOf(settings.uiScale) }
        FlamingoValueSlider(
            title = s.settingsScale, valueText = "${(draft * 100).roundToInt()}%",
            value = draft, valueRange = 0.80f..1.25f,
            onValueChange = { draft = (it * 20).roundToInt() / 20f },
            onValueChangeFinished = { onScale(draft) }
        )
        if (settings.uiScale != 1f) {
            FlamingoDivider()
            SettingsNavigationRow(s.actionReset, accentTitle = true) { onScale(1f) }
        }
    }
    SettingsSectionFooter(s.settingsScaleHint)
    SettingsGroupSpacer()
    FlamingoGroupedCard {
        SettingsSwitchRow(s.settingsVolume, settings.nowPlayingShowVolumeBar, onVolume)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsStatic, settings.fullScreenStaticCover, onStatic)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsMotion, settings.nowPlayingBackgroundEffect, onMotion)
    }
    SettingsGroupSpacer(24.dp)
}

@Composable
fun AboutContent(
    version: String,
    platform: String,
    engine: String,
    onOpenUrl: (String) -> Unit,
    header: @Composable () -> Unit,
    extraRows: @Composable () -> Unit = {}
) {
    val s = LocalShioriStrings.current
    header()
    FlamingoGroupedCard {
        SettingsInfoRow(s.settingsPlatform, "$platform · Shiori $version")
        FlamingoDivider()
        SettingsInfoRow(s.settingsEngine, engine)
        FlamingoDivider()
        SettingsNavigationRow("GitHub", "github.com/0nnn/ShioriPlayer") {
            onOpenUrl("https://github.com/0nnn/ShioriPlayer")
        }
        FlamingoDivider()
        SettingsNavigationRow(s.settingsLicense, "GNU GPL v3.0") {
            onOpenUrl("https://www.gnu.org/licenses/gpl-3.0.html")
        }
        extraRows()
    }
}

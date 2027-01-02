package com.asahi.shiori.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.parser.FuriganaParser
import com.asahi.shiori.lyrics.parser.LyricCreditFilter
import com.asahi.shiori.lyrics.parser.RedundantRubyCleaner
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoStepperSlider
import com.asahi.shiori.ui.lyrics.LyricView
import com.asahi.shiori.ui.lyrics.VerticalLyricView
import com.asahi.shiori.ui.lyrics.lyricStyle
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlin.math.roundToInt

internal fun lyricSizeStep(value: Float): Float = (value.coerceIn(18f, 44f) * 2).roundToInt() / 2f

@Composable
fun LyricSettingsContent(
    settings: AppSettings,
    onLyricFontSizeSp: (Float) -> Unit,
    onLyricWeight: (LyricWeight) -> Unit,
    onLyricLineBalance: (Boolean) -> Unit,
    onLyricBlurEffect: (Boolean) -> Unit,
    onNowPlayingTranslation: (Boolean) -> Unit,
    onLyricFuriganaEnabled: (Boolean) -> Unit,
    onLyricCleanRedundantRuby: (Boolean) -> Unit,
    onEmbeddedLyricsFirst: (Boolean) -> Unit,
    onLyricFilterCredits: (Boolean) -> Unit,
    onLandscapeVerticalCjkEnabled: (Boolean) -> Unit,
    onReset: () -> Unit
) {
    val s = LocalShioriStrings.current
    val weights = LyricWeight.entries
    // Render every drag locally. Only persist the final step, especially for the JSON store.
    var draftSize by remember { mutableStateOf<Float?>(null) }
    var draftWeight by remember { mutableStateOf<LyricWeight?>(null) }
    val size = draftSize ?: settings.lyricFontSizeSp.coerceIn(18f, 44f)
    val weight = draftWeight ?: settings.lyricWeight
    LyricPreview(settings.copy(lyricFontSizeSp = size, lyricWeight = weight))

    SettingsGroupSpacer()
    SettingsSectionHeader(s.settingsLyricSize, "$size sp")
    FlamingoGroupedCard {
        FlamingoStepperSlider(
            value = size, valueRange = 18f..44f, stepAmount = 0.5f,
            onValueChange = { draftSize = lyricSizeStep(it) },
            onValueChangeCancelled = { draftSize = null },
            onValueChangeFinished = {
                draftSize?.let(onLyricFontSizeSp)
                draftSize = null
            }
        )
        if (size != 30.5f) {
            FlamingoDivider()
            SettingsNavigationRow("${s.actionReset} · 30.5 sp", accentTitle = true) {
                onLyricFontSizeSp(30.5f)
            }
        }
    }

    SettingsGroupSpacer()
    val weightLabel = weight.name.split('_').joinToString(" ") {
        it.lowercase().replaceFirstChar { ch -> ch.uppercase() }
    }
    SettingsSectionHeader(s.settingsLyricWeight, weightLabel)
    FlamingoGroupedCard {
        FlamingoStepperSlider(
            value = weight.ordinal.toFloat(),
            valueRange = 0f..weights.lastIndex.toFloat(),
            onValueChange = { draftWeight = weights[it.roundToInt().coerceIn(weights.indices)] },
            onValueChangeCancelled = { draftWeight = null },
            onValueChangeFinished = {
                draftWeight?.let(onLyricWeight)
                draftWeight = null
            }
        )
    }

    SettingsGroupSpacer()
    SettingsSectionHeader(s.settingsLyrics)
    FlamingoGroupedCard {
        SettingsSwitchRow(s.settingsLyricBalance, settings.lyricLineBalance, onLyricLineBalance)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsLyricBlur, settings.lyricBlurEffect, onLyricBlurEffect)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsShowTranslation, settings.nowPlayingTranslation, onNowPlayingTranslation)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsShowRuby, settings.lyricFuriganaEnabled, onLyricFuriganaEnabled)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsVerticalCjk, settings.landscapeVerticalCjkEnabled, onLandscapeVerticalCjkEnabled)
    }

    SettingsGroupSpacer()
    SettingsSectionHeader(s.settingsLyricSource)
    FlamingoGroupedCard {
        SettingsSwitchRow(s.settingsCleanRedundantRuby, settings.lyricCleanRedundantRuby, onLyricCleanRedundantRuby)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsEmbeddedLyricsFirst, settings.embeddedLyricsFirst, onEmbeddedLyricsFirst)
        FlamingoDivider()
        SettingsSwitchRow(s.settingsFilterCredits, settings.lyricFilterCredits, onLyricFilterCredits)
    }
    SettingsSectionFooter(s.settingsLyricNextLoad)
    SettingsGroupSpacer()
    FlamingoGroupedCard {
        SettingsNavigationRow(s.settingsLyricReset, accentTitle = true, onClick = onReset)
    }
}

// Keep the credit shorter than the intro threshold so filtering it leaves no interlude.
private const val FIRST_VERSE_MS = 2_000L

internal fun previewLineIndex(lyrics: ParsedLyrics, positionMs: Long = FIRST_VERSE_MS): Int =
    lyrics.lines.indexOfLast { it.startMs <= positionMs }.coerceAtLeast(0)

internal fun previewLyrics(isDark: Boolean, clean: Boolean, filterCredits: Boolean): ParsedLyrics {
    fun line(start: Long, text: String, translation: String? = null): LyricLine {
        val parsed = FuriganaParser.parse(text)
        return LyricLine(start, start + 4000L, parsed.plainText, rubies = parsed.rubies, translation = translation)
    }
    val first = if (isDark) {
        line(FIRST_VERSE_MS, "{夜|よる}の{風|かぜ}(かぜ)がページをめくる", "夜风翻过书页")
    } else {
        line(FIRST_VERSE_MS, "{朝|あさ}の{光|ひかり}(ひかり)をページに{挟|はさ}む", "把晨光夹进书页里")
    }
    val lyrics = ParsedLyrics.fromLines(listOf(
        LyricLine(0L, FIRST_VERSE_MS, "作曲：Shiori"),
        first,
        line(first.endMs, "{栞|しおり}はここに", "栞(Shiori)就在这里")
    ))
    val filtered = if (filterCredits) LyricCreditFilter.filter(lyrics) else lyrics
    return if (clean) RedundantRubyCleaner.clean(filtered) else filtered
}

@Composable
private fun LyricPreview(settings: AppSettings) {
    val s = LocalShioriStrings.current
    val isDark = FlamingoTheme.colors.isDark
    val lyrics = remember(isDark, settings.lyricCleanRedundantRuby, settings.lyricFilterCredits) {
        previewLyrics(isDark, settings.lyricCleanRedundantRuby, settings.lyricFilterCredits)
    }
    // Line timestamps stay stable when filtering shifts the visible indices.
    var selectedMs by remember { mutableLongStateOf(FIRST_VERSE_MS) }
    val active = previewLineIndex(lyrics, selectedMs)
    val position = lyrics.lines[active].startMs
    if (position != selectedMs) SideEffect { selectedMs = position }
    val seek: (Long) -> Unit = { selectedMs = it }
    val config = settings.lyricStyle()
    var vertical by remember(settings.landscapeVerticalCjkEnabled) {
        mutableStateOf(settings.landscapeVerticalCjkEnabled)
    }
    SettingsSectionHeader(s.settingsLyricPreview)
    FlamingoGroupedCard {
        Box(
            Modifier.fillMaxWidth().height(240.dp)
                .background(Brush.linearGradient(listOf(Color(0xFF60364F), Color(0xFF253550))))
                .padding(horizontal = 16.dp)
        ) {
            if (vertical) {
                VerticalLyricView(
                    lyrics, active, { position }, lyricTimeOffsetMs = 0, isPlaying = false,
                    isVisible = true, config = config, onSeekLine = seek, positionMs = position
                )
            } else {
                LyricView(
                    lyrics, active, { position }, lyricTimeOffsetMs = 0, isPlaying = false,
                    isVisible = true, config = config, compactHeight = false, onSeekLine = seek,
                    onBackgroundTap = {}, positionMs = position
                )
            }
        }
        TextButton(onClick = { vertical = !vertical }) {
            Text(if (vertical) s.settingsPreviewHorizontal else s.settingsPreviewVertical,
                color = FlamingoTheme.colors.primary)
        }
    }
}

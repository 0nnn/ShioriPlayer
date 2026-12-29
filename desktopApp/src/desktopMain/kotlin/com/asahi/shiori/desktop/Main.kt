package com.asahi.shiori.desktop

import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.lyrics.parser.LyricParser
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.shell.ShioriAdaptiveShell
import com.asahi.shiori.ui.shell.ShioriNavDestination
import com.asahi.shiori.ui.shell.ShioriShellLabels
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.calculateAdaptiveImageLayout
import java.awt.Dimension

private const val SampleRubyLrc = """
[00:04.38]だって{本当|ほんとう}はcrazy
[00:04.38]因为其实是很狂热
[00:06.95]{白鳥|はくちょう}たちはそう
[00:06.95]就像天鹅一样
[00:09.31]{見|み}えないとこでバタ{足|あし}するんです
[00:09.31]表面平静却用力在水下拨动双脚
"""

fun main() = application {
    val windowState = rememberWindowState(
        size = DpSize(1220.dp, 800.dp),
        position = WindowPosition(Alignment.Center)
    )

    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "Shiori"
    ) {
        window.minimumSize = Dimension(640, 520)
        ShioriDesktopApp()
    }
}

@Composable
fun ShioriDesktopApp() {
    var darkTheme by remember { mutableStateOf(true) }
    var selectedDestination by remember { mutableStateOf(ShioriNavDestination.HOME) }
    val labels = remember { ShioriShellLabels() }
    val settings = remember { AppSettings() }
    val parsedSample = remember { LyricParser.parse(SampleRubyLrc) }
    val isCjkVertical = remember(parsedSample) { VerticalLyricHelper.isCjkVerticalEligible(parsedSample) }
    val hostSubtitle = remember {
        "${System.getProperty("os.name")} · ${System.getProperty("os.arch")}"
    }

    FlamingoTheme(
        themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT
    ) {
        val colors = FlamingoTheme.colors
        ShioriAdaptiveShell(
            selectedDestination = selectedDestination,
            onSelectDestination = { selectedDestination = it },
            subtitle = hostSubtitle,
            labels = labels,
            sidebarFooter = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Dark Mode",
                        color = colors.textSecondary,
                        fontSize = 13.sp
                    )
                    Switch(
                        checked = darkTheme,
                        onCheckedChange = { darkTheme = it }
                    )
                }
            },
            floatingBottomBar = {
                DesktopMiniPlayerStub(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                )
            }
        ) {
            val metrics = LocalWindowMetrics.current
            val paneWidth = LocalStablePaneWidthDp.current
            val cardLayout = remember(paneWidth, metrics.widthDp) {
                val effectiveWidth = if (paneWidth.value.isFinite()) paneWidth else metrics.widthDp
                calculateAdaptiveImageLayout(
                    containerWidth = effectiveWidth,
                    startPadding = 28.dp,
                    endPadding = 28.dp,
                    minImageSize = 160.dp,
                    spacing = 14.dp
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 28.dp, end = 28.dp, top = 26.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = labels.titleFor(selectedDestination),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    Text(
                        text = "Stage 2 Shared Design System · ${metrics.widthClass} " +
                            "(${metrics.widthDp.value.toInt()}×${metrics.heightDp.value.toInt()}dp · " +
                            "${cardLayout.itemCount} adaptive columns)",
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                }

                // Adaptive squircle cards driven by shared calculateAdaptiveImageLayout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val sampleCards = listOf(
                        "FlamingoTheme" to "Shared Light/Dark Tokens",
                        "FlamingoShape" to "Continuous Squircle Corners",
                        "ShioriIcons" to "18 Inlined Vector Icons",
                        "AdaptiveLayout" to "${cardLayout.itemCount}-col · ${cardLayout.itemSize.value.toInt()}dp",
                        "Shared Lyrics" to "LRC + TTML + Ruby Engine"
                    ).take(cardLayout.itemCount)

                    sampleCards.forEach { (title, desc) ->
                        val cardShape = remember { FlamingoRoundedCornerShape(14.dp) }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(cardShape)
                                .background(colors.cardBackground, cardShape)
                                .hairlineBorder(
                                    shape = cardShape,
                                    color = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = ShioriIcons.Album,
                                contentDescription = title,
                                tint = colors.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = desc,
                                fontSize = 12.sp,
                                color = colors.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Shared FlamingoGroupedCard + shared-core Lyrics verification
                FlamingoGroupedCard(
                    modifier = Modifier.padding(horizontal = 0.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = ShioriIcons.Translate,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Shared Lyrics & Ruby Engine",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground
                            )
                        }
                        Text(
                            text = "Parsed ${parsedSample.lines.size} lines · hasRuby=${parsedSample.hasRuby} · " +
                                "hasTranslation=${parsedSample.hasTranslation} · verticalCjkEligible=$isCjkVertical · " +
                                "defaultFontSize=${settings.lyricFontSizeSp}sp",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    FlamingoDivider(startIndent = 18.dp)
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        parsedSample.lines.filter { !it.isInterlude }.forEach { line ->
                            val rubySummary = line.rubies.joinToString(", ") { span ->
                                "${line.plainText.substring(span.startIndex, span.endIndex + 1)}[${span.rubyText}]"
                            }
                            Text(
                                text = "${line.plainText}  ($rubySummary)",
                                fontSize = 14.sp,
                                color = colors.onBackground
                            )
                            line.translation?.let { tr ->
                                Text(
                                    text = tr,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopMiniPlayerStub(modifier: Modifier = Modifier) {
    val colors = FlamingoTheme.colors
    val barShape = remember { FlamingoRoundedCornerShape(16.dp) }
    val artShape = remember { FlamingoRoundedCornerShape(10.dp) }
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)

    Row(
        modifier = modifier
            .widthIn(max = 720.dp)
            .fillMaxWidth()
            .height(64.dp)
            .clip(barShape)
            .background(colors.cardBackground, barShape)
            .hairlineBorder(barShape, color = borderColor)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(artShape)
                .background(colors.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = ShioriIcons.MusicNote,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Not Playing",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Desktop audio engine coming in Stage 4",
                fontSize = 12.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = ShioriIcons.PlaylistPlay,
            contentDescription = "Queue",
            tint = colors.textSecondary,
            modifier = Modifier.size(22.dp)
        )
    }
}

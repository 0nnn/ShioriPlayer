package com.asahi.shiori.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.lyrics.parser.LyricParser
import java.awt.Dimension

private enum class DesktopSection(val title: String) {
    HOME("Home"),
    LIBRARY("Library"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists"),
    SETTINGS("Settings")
}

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
        size = DpSize(1200.dp, 780.dp),
        position = WindowPosition(Alignment.Center)
    )

    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "Shiori Desktop"
    ) {
        window.minimumSize = Dimension(880, 600)
        ShioriDesktopShell()
    }
}

@Composable
fun ShioriDesktopShell() {
    var darkTheme by remember { mutableStateOf(true) }
    var activeSection by remember { mutableStateOf(DesktopSection.HOME) }
    val settings = remember { AppSettings() }
    val parsedSample = remember { LyricParser.parse(SampleRubyLrc) }
    val isCjkVertical = remember(parsedSample) { VerticalLyricHelper.isCjkVerticalEligible(parsedSample) }

    val primary = if (darkTheme) Color(0xFFE64366) else Color(0xFFF54047)
    val bg = if (darkTheme) Color(0xFF0A0A0C) else Color(0xFFF2F1F6)
    val sidebarBg = if (darkTheme) Color(0xFF141417) else Color(0xFFFFFFFF)
    val cardBg = if (darkTheme) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
    val onBg = if (darkTheme) Color(0xFFFFFFFF) else Color(0xFF000000)
    val secondary = if (darkTheme) Color(0xFF8E8D93) else Color(0xFF6E6D74)

    val scheme = if (darkTheme) {
        darkColorScheme(primary = primary, background = bg, surface = cardBg, onBackground = onBg, onSurface = onBg)
    } else {
        lightColorScheme(primary = primary, background = bg, surface = cardBg, onBackground = onBg, onSurface = onBg)
    }

    MaterialTheme(colorScheme = scheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = bg) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Sidebar mirroring Shiori Tablet / Samsung DeX shell
                Column(
                    modifier = Modifier
                        .width(240.dp)
                        .fillMaxHeight()
                        .background(sidebarBg)
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                ) {
                    Text(
                        text = "Shiori",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = primary
                    )
                    Text(
                        text = "KMP Desktop · ${System.getProperty("os.name")} (${System.getProperty("os.arch")})",
                        fontSize = 11.sp,
                        color = secondary,
                        modifier = Modifier.padding(top = 2.dp, bottom = 20.dp)
                    )

                    DesktopSection.entries.forEach { section ->
                        val selected = section == activeSection
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) primary.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable { activeSection = section }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = section.title,
                                color = if (selected) primary else onBg,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 14.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Dark Mode", color = secondary, fontSize = 13.sp)
                        Switch(checked = darkTheme, onCheckedChange = { darkTheme = it })
                    }
                }

                // Main Content Workspace
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = activeSection.title,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = onBg
                    )
                    Text(
                        text = "Stage 1 KMP Foundation · Shared pure-Kotlin core active on JVM Desktop",
                        fontSize = 13.sp,
                        color = secondary
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBg)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Shared Lyrics & Ruby Engine Verification",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = onBg
                        )
                        Text(
                            text = "Parsed ${parsedSample.lines.size} lines · hasRuby=${parsedSample.hasRuby} · " +
                                "hasTranslation=${parsedSample.hasTranslation} · verticalCjkEligible=$isCjkVertical · " +
                                "defaultFontSize=${settings.lyricFontSizeSp}sp",
                            fontSize = 13.sp,
                            color = secondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        parsedSample.lines.filter { !it.isInterlude }.forEach { line ->
                            val rubySummary = line.rubies.joinToString(", ") { span ->
                                "${line.plainText.substring(span.startIndex, span.endIndex + 1)}[${span.rubyText}]"
                            }
                            Text(
                                text = "${line.plainText}  ($rubySummary)",
                                fontSize = 14.sp,
                                color = onBg
                            )
                        }
                    }
                }
            }
        }
    }
}

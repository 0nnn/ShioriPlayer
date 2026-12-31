package com.asahi.shiori.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme

private data class OpenSourceNotice(
    val name: String,
    val license: String,
    val url: String
)

private val OPEN_SOURCE_NOTICES = listOf(
    OpenSourceNotice(
        name = "FlamingoSank",
        license = "GNU General Public License v3.0",
        url = "https://github.com/Yos-X/FlamingoSank"
    ),
    OpenSourceNotice(
        name = "Sonify",
        license = "GNU General Public License v3.0",
        url = "https://github.com/XiaoZhi0729/Sonify"
    ),
    OpenSourceNotice(
        name = "Lyricon Provider",
        license = "Apache License 2.0",
        url = "https://github.com/tomakino/lyricon"
    ),
    OpenSourceNotice(
        name = "AndroidX, Jetpack Compose & Media3",
        license = "Apache License 2.0",
        url = "https://source.android.com"
    ),
    OpenSourceNotice(
        name = "FFmpeg",
        license = "GNU LGPL v2.1+",
        url = "https://ffmpeg.org"
    ),
    OpenSourceNotice(
        name = "Haze",
        license = "Apache License 2.0",
        url = "https://github.com/chrisbanes/haze"
    ),
    OpenSourceNotice(
        name = "Coil",
        license = "Apache License 2.0",
        url = "https://github.com/coil-kt/coil"
    ),
    OpenSourceNotice(
        name = "TagLib",
        license = "GNU LGPL v2.1 / MPL 1.1",
        url = "https://github.com/Kyant0/taglib"
    ),
    OpenSourceNotice(
        name = "TinyPinyin",
        license = "Apache License 2.0",
        url = "https://github.com/promeG/TinyPinyin"
    ),
    OpenSourceNotice(
        name = "Kotlin & Dagger Hilt",
        license = "Apache License 2.0",
        url = "https://kotlinlang.org"
    )
)

@Composable
fun AboutScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true
) {
    val context = LocalContext.current
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    val colors = FlamingoTheme.colors
    val appName = stringResource(id = R.string.app_name)
    var showLicensesDialog by remember { mutableStateOf(false) }

    val versionName = remember {
        runCatching {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pkgInfo.versionName ?: "unknown"
        }.getOrDefault("unknown")
    }

    fun copyVersion() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(appName, "$appName $versionName"))
        FlamingoHaptics.click(view, hapticEnabled)
        Toast.makeText(context, R.string.tip_copied, Toast.LENGTH_SHORT).show()
    }

    val iconShape = remember { FlamingoRoundedCornerShape(18.dp) }
    val versionPillShape = remember { FlamingoRoundedCornerShape(999.dp) }

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_others_about),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        AboutContent(
            version = versionName,
            platform = "Android ${android.os.Build.VERSION.RELEASE}",
            engine = "Media3 ExoPlayer",
            onOpenUrl = { openExternalUrl(context, it) },
            header = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .shadow(
                                elevation = 8.dp,
                                shape = iconShape,
                                ambientColor = Color.Black.copy(alpha = 0.14f),
                                spotColor = Color.Black.copy(alpha = 0.20f)
                            )
                            .clip(iconShape)
                            .background(Color(0xFFFFFBF7))
                            .border(0.5.dp, colors.onBackground.copy(alpha = 0.08f), iconShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.shiori_icon),
                            contentDescription = appName,
                            modifier = Modifier.size(54.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = appName,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(versionPillShape)
                            .background(colors.onBackground.copy(alpha = 0.06f))
                            .clickable { copyVersion() }
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "v$versionName",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(id = R.string.about_tagline),
                        fontSize = 13.5.sp,
                        color = colors.textSecondary
                    )
                }

            }
        ) {
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.about_version),
                trailing = {
                    Text(
                        text = versionName,
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                },
                onClick = { copyVersion() }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.about_open_source_licenses),
                onClick = { showLicensesDialog = true }
            )
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.about_credits))
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = "FlamingoSank",
                desc = stringResource(id = R.string.about_upstream_desc),
                onClick = { openExternalUrl(context, "https://github.com/Yos-X/FlamingoSank") }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.about_sonify_title),
                desc = stringResource(id = R.string.about_sonify_desc),
                onClick = { openExternalUrl(context, "https://github.com/XiaoZhi0729/Sonify") }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.about_lyricon_title),
                desc = stringResource(id = R.string.about_lyricon_desc),
                onClick = { openExternalUrl(context, "https://github.com/tomakino/lyricon") }
            )
            FlamingoDivider()
            SettingsInfoRow(
                title = "AndroidX Media3 & FFmpeg",
                desc = stringResource(id = R.string.about_lib_media_desc)
            )
            FlamingoDivider()
            SettingsInfoRow(
                title = "Jetpack Compose & Haze",
                desc = stringResource(id = R.string.about_lib_ui_desc)
            )
            FlamingoDivider()
            SettingsInfoRow(
                title = "Coil & TagLib",
                desc = stringResource(id = R.string.about_lib_meta_desc)
            )
            FlamingoDivider()
            SettingsInfoRow(
                title = "TinyPinyin",
                desc = stringResource(id = R.string.about_lib_pinyin_desc)
            )
        }

        SettingsSectionFooter(stringResource(id = R.string.about_footer))
        SettingsGroupSpacer(24.dp)
    }

    if (showLicensesDialog) {
        OpenSourceLicensesDialog(
            onDismiss = { showLicensesDialog = false },
            onOpenUrl = { openExternalUrl(context, it) }
        )
    }
}

@Composable
private fun OpenSourceLicensesDialog(
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val colors = FlamingoTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.cardBackground,
        titleContentColor = colors.onBackground,
        textContentColor = colors.onBackground,
        title = {
            Text(
                text = stringResource(id = R.string.about_open_source_licenses),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
            ) {
                itemsIndexed(OPEN_SOURCE_NOTICES) { index, notice ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenUrl(notice.url) }
                            .padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = notice.name,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground
                        )
                        Text(
                            text = notice.license,
                            fontSize = 12.5.sp,
                            color = colors.textSecondary
                        )
                    }
                    if (index < OPEN_SOURCE_NOTICES.lastIndex) {
                        FlamingoDivider(startIndent = 0.dp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(id = R.string.action_confirm),
                    color = colors.primary
                )
            }
        }
    )
}

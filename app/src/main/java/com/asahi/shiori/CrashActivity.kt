package com.asahi.shiori

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CrashActivity : ComponentActivity() {

    companion object {
        private const val CRASH_INFO_KEY = "CRASH_INFO_KEY"

        fun startActivity(context: Context, log: String) {
            context.startActivity(
                Intent(context, CrashActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra(CRASH_INFO_KEY, log)
                }
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val fullLog = buildCrashReport(details = true, intent = intent)
        val briefLog = buildCrashReport(details = false, intent = intent)

        setContent {
            FlamingoTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = FlamingoTheme.colors.background,
                    contentColor = FlamingoTheme.colors.onBackground
                ) {
                    CrashScreenContent(
                        activity = this,
                        crashInfo = fullLog,
                        briefInfo = briefLog,
                        onRestart = {
                            startActivity(Intent(this, MainActivity::class.java))
                            finish()
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun CrashScreenContent(
        activity: Activity,
        crashInfo: String,
        briefInfo: String,
        onRestart: () -> Unit
    ) {
        val colors = FlamingoTheme.colors
        val copiedMsg = stringResource(R.string.tip_copied)
        val buttonShape = FlamingoRoundedCornerShape(12.dp)

        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f)) {
                FlamingoListScreen(
                    title = stringResource(R.string.crash_title),
                    subTitle = "Σ(っ °Д °;)っ " + stringResource(R.string.crash_subtitle),
                    onBack = { activity.finish() },
                    bottomPadding = 0.dp
                ) {
                    item(key = "crash_log_body") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .clip(FlamingoRoundedCornerShape(14.dp))
                                .background(colors.cardBackground)
                                .padding(horizontal = 18.dp, vertical = 20.dp)
                        ) {
                            SelectionContainer {
                                Text(
                                    text = crashInfo.trim(),
                                    color = colors.onBackground,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.alpha(0.86f)
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 12.dp, bottom = 20.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(buttonShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(colors.primary, colors.primary.copy(alpha = 0.84f))
                            )
                        )
                        .clickable {
                            copyToClipboard(activity, crashInfo)
                            Toast.makeText(activity, copiedMsg, Toast.LENGTH_SHORT).show()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.crash_copy_details),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(buttonShape)
                        .background(colors.surfaceElevated)
                        .clickable {
                            copyToClipboard(activity, briefInfo)
                            Toast.makeText(activity, copiedMsg, Toast.LENGTH_SHORT).show()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.crash_copy_brief),
                        color = colors.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(buttonShape)
                        .background(colors.surfaceElevated)
                        .clickable(onClick = onRestart),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.crash_restart_app),
                        color = colors.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    private fun copyToClipboard(context: Context, text: String) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        manager?.setPrimaryClip(ClipData.newPlainText("crash_log", text))
    }

    private fun buildCrashReport(details: Boolean, intent: Intent): String {
        val dateFormat: DateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
        }.getOrNull()
        val versionName = pkgInfo?.versionName ?: "unknown"
        val versionCode = pkgInfo?.longVersionCode?.toString() ?: "0"
        val rawTrace = intent.extras?.getString(CRASH_INFO_KEY).orEmpty()

        return buildString {
            appendLine("Application Config:")
            appendLine("- Build Version: $versionName")
            appendLine("- Build Code: $versionCode")
            appendLine("- Current Date: ${dateFormat.format(Date())}")
            appendLine()
            appendLine("Device Config:")
            appendLine("- Model: ${Build.MODEL}")
            appendLine("- Manufacturer: ${Build.MANUFACTURER}")
            appendLine("- SDK: ${Build.VERSION.SDK_INT}")
            appendLine("- ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            if (details) {
                appendLine()
                appendLine("Stack Trace:")
                append(rawTrace.trim())
            } else {
                val trace = extractBetween(rawTrace, start = null, end = " at ")
                val cause = extractBetween(rawTrace, start = "Caused by:", end = " at ")
                if (!trace.isNullOrBlank()) {
                    appendLine()
                    appendLine("Stack Trace:")
                    appendLine(trace.trim())
                }
                if (!cause.isNullOrBlank()) {
                    append("Caused by: ")
                    append(cause.trim())
                }
            }
        }
    }

    private fun extractBetween(source: String, start: String?, end: String): String? {
        if (source.isEmpty()) return null
        val fromIdx = if (start == null) {
            0
        } else {
            val found = source.indexOf(start)
            if (found == -1) return null else found + start.length
        }
        val endIdx = source.indexOf(end, fromIdx)
        return if (endIdx == -1) source.substring(fromIdx) else source.substring(fromIdx, endIdx)
    }
}

package com.asahi.shiori.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.lyrics.ai.AiApiConfig
import com.asahi.shiori.lyrics.ai.AiConnectionTestResult
import com.asahi.shiori.lyrics.ruby.DEFAULT_RUBY_DICT_REPO_URL
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.screens.LocalWorkspaceShortcutController
import com.asahi.shiori.ui.screens.RegisterWorkspaceModal
import com.asahi.shiori.ui.screens.rememberSyncedTextFieldState
import com.asahi.shiori.ui.screens.workspaceTextInputFocus
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

@Composable
fun RubyDictionaryContent(
    settings: AppSettings,
    count: Int,
    onEnable: (Boolean) -> Unit,
    onSource: (String, String) -> Unit,
    onClear: () -> Unit,
    onOpen: (String) -> Unit
) {
    val s = LocalShioriStrings.current.lyricServices
    var editing by remember { mutableStateOf(false) }
    SettingsGroupSpacer()
    SettingsSectionHeader(s.dictionary, "${s.cached} · $count")
    FlamingoGroupedCard {
        SettingsSwitchRow(s.enableDictionary, settings.onlineRubyDictEnabled, onEnable)
        FlamingoDivider()
        SettingsNavigationRow(s.source) { editing = true }
        FlamingoDivider()
        SettingsNavigationRow(s.clearDictionary, onClick = onClear)
        FlamingoDivider()
        SettingsNavigationRow(s.openRepository) { onOpen("https://github.com/0nnn/shiori-ruby-dict") }
    }
    if (editing) {
        var repo by remember { mutableStateOf(settings.rubyDictRepoUrl) }
        var api by remember { mutableStateOf(settings.rubyDictApiUrl) }
        ConfigDialog(s.source, { editing = false }, {
            onSource(repo.trim().ifEmpty { DEFAULT_RUBY_DICT_REPO_URL }, api.trim())
            editing = false
        }) {
            ServiceField(s.repository, repo, KeyboardType.Uri) { repo = it }
            ServiceField(s.backend, api, KeyboardType.Uri) { api = it }
            SettingsNavigationRow(LocalShioriStrings.current.actionReset, accentTitle = true) {
                repo = DEFAULT_RUBY_DICT_REPO_URL
                api = ""
            }
        }
    }
}

@Composable
fun TranslationSettingsContent(
    settings: AppSettings,
    count: Int,
    onEnable: (Boolean) -> Unit,
    onTarget: (AiTargetLanguage) -> Unit,
    onSave: (AiApiConfig) -> Unit,
    onTest: suspend (AiApiConfig) -> AiConnectionTestResult,
    onClear: () -> Unit,
    credentialPersistenceAvailable: Boolean = true
) {
    val s = LocalShioriStrings.current.lyricServices
    var editing by remember { mutableStateOf(false) }
    FlamingoGroupedCard {
        SettingsSwitchRow(s.automatic, settings.aiAutoTranslateEnabled, onEnable)
        FlamingoDivider()
        SettingsSelectRow(s.target, AiTargetLanguage.entries.map { it to it.promptName },
            settings.aiTargetLanguage, onTarget)
    }
    SettingsSectionFooter(s.notice)
    SettingsGroupSpacer()
    FlamingoGroupedCard {
        SettingsNavigationRow(s.provider, desc = settings.aiModel) { editing = true }
        FlamingoDivider()
        SettingsNavigationRow(s.clearTranslation, desc = "${s.cached} · $count",
            enabled = count > 0, onClick = onClear)
    }
    if (editing) {
        ProviderDialog(
            settings = settings,
            credentialPersistenceAvailable = credentialPersistenceAvailable,
            onTest = onTest,
            onDismiss = { editing = false }
        ) {
            onSave(it)
            editing = false
        }
    }
}

@Composable
private fun ProviderDialog(
    settings: AppSettings,
    credentialPersistenceAvailable: Boolean,
    onTest: suspend (AiApiConfig) -> AiConnectionTestResult,
    onDismiss: () -> Unit,
    onSave: (AiApiConfig) -> Unit
) {
    val strings = LocalShioriStrings.current
    val s = strings.lyricServices
    val defaults = remember { AppSettings() }
    var url by remember { mutableStateOf(settings.aiApiBaseUrl) }
    var key by remember { mutableStateOf(settings.aiApiKey) }
    var model by remember { mutableStateOf(settings.aiModel) }
    fun config() = AiApiConfig(url.trim().ifEmpty { defaults.aiApiBaseUrl }, key.trim(),
        model.trim().ifEmpty { defaults.aiModel })

    // A different endpoint or credential invalidates both the request and its suggestions.
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(emptyList<String>()) }
    fun invalidate() {
        job?.cancel()
        job = null
        status = ""
        models = emptyList()
    }
    ConfigDialog(s.provider, onDismiss, { onSave(config()) }) {
        ServiceField(s.baseUrl, url, KeyboardType.Uri) { invalidate(); url = it }
        ServiceField(s.apiKey, key, KeyboardType.Password) { invalidate(); key = it }
        if (!credentialPersistenceAvailable) {
            Text(
                text = s.sessionOnlyNotice,
                fontSize = 12.5.sp,
                color = FlamingoTheme.colors.textSecondary
            )
        }
        ServiceField(s.model, model, KeyboardType.Text) { model = it }
        SettingsNavigationRow(
            title = if (job != null) strings.actionCancel else s.test,
            accentTitle = true,
            trailing = if (job == null) null else ({
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            })
        ) {
            if (job != null) {
                invalidate()
                status = s.cancelled
            } else {
                val request = config()
                invalidate()
                job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    val start = TimeSource.Monotonic.markNow()
                    val result = onTest(request)
                    val elapsed = start.elapsedNow().inWholeMilliseconds
                    val message = when (result) {
                        is AiConnectionTestResult.Success -> {
                            models = result.sampleModels
                            s.connected.replace("{count}", result.modelCount.toString())
                        }
                        is AiConnectionTestResult.Failure -> formatAiError(s, result)
                    }
                    status = "$message · $elapsed ms"
                    job = null
                }
                job?.start()
            }
        }
        if (status.isNotEmpty()) Text(status, color = FlamingoTheme.colors.textSecondary)
        models.forEach { id ->
            SettingsNavigationRow(id, selected = id == model) { model = id }
        }
    }
}

@Composable
private fun ConfigDialog(
    title: String,
    dismiss: () -> Unit,
    confirm: () -> Unit,
    fields: @Composable ColumnScope.() -> Unit
) {
    val s = LocalShioriStrings.current
    val colors = FlamingoTheme.colors
    val shortcutController = LocalWorkspaceShortcutController.current
    RegisterWorkspaceModal()
    AlertDialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(dismissOnBackPress = !shortcutController.isImeComposing),
        containerColor = colors.cardBackground,
        title = { Text(title, color = colors.onBackground) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = fields)
        },
        confirmButton = { TextButton(onClick = confirm) { Text(s.actionConfirm, color = colors.primary) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(s.actionCancel, color = colors.textSecondary) } }
    )
}

@Composable
private fun ServiceField(label: String, value: String, type: KeyboardType, onChange: (String) -> Unit) {
    val colors = FlamingoTheme.colors
    val s = LocalShioriStrings.current.lyricServices
    val secret = type == KeyboardType.Password
    var visible by remember { mutableStateOf(false) }
    val (textFieldValue, onTextFieldValueChange) = rememberSyncedTextFieldState(value, onChange)
    OutlinedTextField(
        value = textFieldValue, onValueChange = onTextFieldValueChange, singleLine = true,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (!secret) null else ({
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) ShioriIcons.VisibilityOff else ShioriIcons.Visibility,
                    if (visible) s.hide else s.show, tint = colors.textSecondary)
            }
        }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.primary, unfocusedBorderColor = colors.divider,
            focusedTextColor = colors.onBackground, unfocusedTextColor = colors.onBackground,
            focusedLabelColor = colors.primary, unfocusedLabelColor = colors.textSecondary,
            cursorColor = colors.primary
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .workspaceTextInputFocus(composing = textFieldValue.composition != null)
    )
}

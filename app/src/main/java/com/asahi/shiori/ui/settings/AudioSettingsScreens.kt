package com.asahi.shiori.ui.settings

import android.media.MediaCodecList
import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.CodecMode
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.components.FlamingoValueSlider
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ExoPlayerSettingsScreen(
    onBack: (() -> Unit)? = null,
    onOpenMediaCodec: () -> Unit,
    onOpenFfmpegCodec: () -> Unit,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_audio_exoplayer),
        subTitle = stringResource(id = R.string.settings_audio_exoplayer_sub),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        SettingsSectionHeader(stringResource(id = R.string.settings_audio_exoplayer_behaviors))
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_audio_exoplayer_behaviors_audio_attributes),
                checked = settings.audioAttributesEnabled,
                onCheckedChange = viewModel::setAudioAttributesEnabled
            )
        }
        SettingsSectionFooter(stringResource(id = R.string.settings_audio_exoplayer_behaviors_audio_attributes_desc))

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_audio_exoplayer_decode))
        FlamingoGroupedCard {
            SettingsSelectRow(
                title = stringResource(id = R.string.settings_audio_exoplayer_decode_codec),
                options = listOf(
                    CodecMode.AUTO to stringResource(id = R.string.codec_auto),
                    CodecMode.FFMPEG to stringResource(id = R.string.codec_ffmpeg),
                    CodecMode.SYSTEM to stringResource(id = R.string.codec_system)
                ),
                selected = settings.codecMode,
                onSelect = viewModel::setCodecMode
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_audio_exoplayer_support_mediacodec),
                onClick = onOpenMediaCodec
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_audio_exoplayer_support_ffmpeg),
                onClick = onOpenFfmpegCodec
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_audio_exoplayer_decode_hardware_audio_track_playback_params),
                checked = settings.hardwareAudioTrackPlaybackParams,
                onCheckedChange = viewModel::setHardwareAudioTrackPlaybackParams
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_audio_exoplayer_decode_audio_float_output),
                checked = settings.audioFloatOutput,
                onCheckedChange = viewModel::setAudioFloatOutput
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                FlamingoDivider()
                SettingsSwitchRow(
                    title = stringResource(id = R.string.settings_audio_usb_bit_perfect),
                    checked = settings.usbBitPerfectEnabled,
                    onCheckedChange = viewModel::setUsbBitPerfectEnabled
                )
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            SettingsSectionFooter(stringResource(id = R.string.settings_audio_usb_bit_perfect_desc))
        }
        SettingsGroupSpacer(24.dp)
    }
}

@Composable
fun MediaCodecListScreen(onBack: () -> Unit) {
    val codecInfos by produceState<List<Pair<String, String>>?>(initialValue = null) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
                    .filter { !it.isEncoder }
                    .map { it.supportedTypes.joinToString(", ") to it.name }
            }.getOrDefault(emptyList())
        }
    }

    FlamingoListScreen(
        title = stringResource(id = R.string.settings_audio_exoplayer_support_mediacodec),
        backgroundColor = FlamingoTheme.colors.groupedBackground,
        onBack = onBack
    ) {
        val list = codecInfos
        if (list == null) {
            item(key = "codecs_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = FlamingoTheme.colors.primary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        } else {
            item(key = "codecs_card") {
                FlamingoGroupedCard {
                    list.forEachIndexed { index, (types, name) ->
                        SettingsInfoRow(
                            title = types,
                            desc = name
                        )
                        if (index < list.lastIndex) FlamingoDivider(startIndent = 18.dp)
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun FfmpegCodecListScreen(onBack: () -> Unit) {
    val available = remember { runCatching { FfmpegLibrary.isAvailable() }.getOrDefault(false) }
    val version = remember { runCatching { FfmpegLibrary.getVersion() ?: "Unknown" }.getOrDefault("Unavailable") }
    val entries = remember {
        val candidates = listOf(
            "FLAC" to MimeTypes.AUDIO_FLAC,
            "ALAC" to MimeTypes.AUDIO_ALAC,
            "AAC" to MimeTypes.AUDIO_AAC,
            "MP3" to MimeTypes.AUDIO_MPEG,
            "Opus" to MimeTypes.AUDIO_OPUS,
            "Vorbis" to MimeTypes.AUDIO_VORBIS,
            "AC-3" to MimeTypes.AUDIO_AC3,
            "E-AC-3" to MimeTypes.AUDIO_E_AC3,
            "TrueHD" to MimeTypes.AUDIO_TRUEHD,
            "DTS" to MimeTypes.AUDIO_DTS,
            "DTS-HD" to MimeTypes.AUDIO_DTS_HD,
            "AMR-NB" to MimeTypes.AUDIO_AMR_NB,
            "AMR-WB" to MimeTypes.AUDIO_AMR_WB,
            "MLAW" to MimeTypes.AUDIO_MLAW,
            "ALAW" to MimeTypes.AUDIO_ALAW
        )
        candidates.map { (label, mime) ->
            Triple(label, mime, runCatching { FfmpegLibrary.supportsFormat(mime) }.getOrDefault(false))
        }
    }

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_audio_exoplayer_support_ffmpeg),
        subTitle = if (available) "FFmpeg $version" else stringResource(id = R.string.settings_audio_exoplayer_ffmpeg_unavailable),
        onBack = onBack
    ) {
        FlamingoGroupedCard {
            entries.forEachIndexed { index, (label, mime, supported) ->
                SettingsInfoRow(
                    title = "$label ($mime)",
                    desc = stringResource(
                        id = if (supported) {
                            R.string.settings_audio_exoplayer_ffmpeg_supported
                        } else {
                            R.string.settings_audio_exoplayer_ffmpeg_unsupported
                        }
                    )
                )
                if (index < entries.lastIndex) FlamingoDivider()
            }
        }
        SettingsGroupSpacer(24.dp)
    }
}

@Composable
fun CrossfadeSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_audio_crossfade),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_audio_crossfade_enable),
                checked = settings.crossfadeEnabled,
                onCheckedChange = viewModel::setCrossfadeEnabled
            )
            FlamingoDivider()
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_audio_crossfade_duration),
                valueText = stringResource(id = R.string.settings_audio_crossfade_seconds, settings.crossfadeDurationSec),
                value = settings.crossfadeDurationSec.toFloat(),
                valueRange = 1f..12f,
                enabled = settings.crossfadeEnabled,
                onValueChange = { viewModel.setCrossfadeDurationSec(it.roundToInt().coerceIn(1, 12)) }
            )
        }
        SettingsSectionFooter(stringResource(id = R.string.settings_audio_crossfade_enable_desc))
        SettingsGroupSpacer(24.dp)
    }
}

@Composable
fun ReplayGainSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()
    val enabled = settings.replayGainMode != ReplayGainMode.OFF

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_audio_replay_gain),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSelectRow(
                title = stringResource(id = R.string.settings_audio_replay_gain_mode),
                options = listOf(
                    ReplayGainMode.OFF to stringResource(id = R.string.replay_gain_mode_off),
                    ReplayGainMode.TRACK to stringResource(id = R.string.replay_gain_mode_track),
                    ReplayGainMode.ALBUM to stringResource(id = R.string.replay_gain_mode_album),
                    ReplayGainMode.AUTO to stringResource(id = R.string.replay_gain_mode_auto)
                ),
                selected = settings.replayGainMode,
                onSelect = viewModel::setReplayGainMode
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_audio_replay_gain_prevent_clipping),
                checked = settings.replayGainPreventClipping,
                enabled = enabled,
                onCheckedChange = viewModel::setReplayGainPreventClipping
            )
        }

        SettingsGroupSpacer()
        FlamingoGroupedCard {
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_audio_replay_gain_preamp),
                valueText = formatSignedDb(settings.replayGainPreampDb),
                value = settings.replayGainPreampDb,
                valueRange = -6f..6f,
                enabled = enabled,
                onValueChange = { viewModel.setReplayGainPreampDb((it * 2f).roundToInt() / 2f) }
            )
            FlamingoDivider()
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_audio_replay_gain_fallback),
                valueText = formatSignedDb(settings.replayGainFallbackGainDb),
                value = settings.replayGainFallbackGainDb,
                valueRange = -6f..6f,
                enabled = enabled,
                onValueChange = { viewModel.setReplayGainFallbackGainDb((it * 2f).roundToInt() / 2f) }
            )
        }
        SettingsSectionFooter(stringResource(id = R.string.settings_audio_replay_gain_desc))
        SettingsGroupSpacer(24.dp)
    }
}

private fun formatSignedDb(db: Float): String {
    val snapped = (db * 2f).roundToInt() / 2f
    val sign = if (snapped > 0f) "+" else ""
    return String.format(Locale.US, "%s%.1f dB", sign, snapped)
}

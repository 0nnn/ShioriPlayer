package com.asahi.shiori.desktop.audio

import java.io.File
import java.util.ArrayDeque
import java.util.Locale
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine

/**
 * Active desktop decoding backend for the current stream.
 */
enum class DesktopDecoderBackend {
    FFMPEG,
    JAVA_SOUND
}

/**
 * Effective bypass status of desktop vocal attenuation for the active stream.
 */
enum class VocalBypassReason {
    NONE,
    FEATURE_DISABLED,
    INACTIVE,
    SOURCE_CHANNEL_UNKNOWN,
    NON_STEREO_SOURCE,
    NON_STEREO_OUTPUT
}

/**
 * Channel metadata observed for the selected source audio stream and the decoded PCM output stream.
 */
data class ActiveStreamChannelInfo(
    val sourceChannels: Int?,
    val outputChannels: Int,
    val sampleRateHz: Int,
    val decoderBackend: DesktopDecoderBackend,
    val selectedStreamId: String? = null
) {
    val vocalProcessingAllowed: Boolean
        get() = sourceChannels == 2 && outputChannels == 2
}

internal interface DesktopPcmSink : AutoCloseable {
    fun start()
    fun write(buffer: ByteArray, offset: Int, length: Int): Int
    fun stop()
    fun drain()
    fun flush()
    override fun close()
    val isOpen: Boolean
        get() = true
}

internal fun interface DesktopPcmSinkFactory {
    fun open(format: AudioFormat): DesktopPcmSink?
}

/**
 * Extended desktop sink provider capable of opening a [DesktopPcmSink] targeting a specific
 * [ResolvedDesktopOutput] (or `null` for system default).
 */
internal interface DesktopAudioSinkProvider : DesktopPcmSinkFactory {
    fun open(format: AudioFormat, targetOutput: ResolvedDesktopOutput?): DesktopPcmSink?

    val supportsDirectOutputSelection: Boolean
        get() = true

    override fun open(format: AudioFormat): DesktopPcmSink? = open(format, targetOutput = null)
}

internal data class OpenedDesktopPcmSink(
    val sink: DesktopPcmSink,
    val format: AudioFormat
)

internal class DesktopOutputFailureException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

internal object JavaSoundPcmSinkFactory : DesktopAudioSinkProvider {
    override fun open(format: AudioFormat, targetOutput: ResolvedDesktopOutput?): DesktopPcmSink? {
        val line = runCatching {
            if (targetOutput == null) {
                AudioSystem.getSourceDataLine(format).apply {
                    open(format, 8192)
                }
            } else {
                val mixerInfo = targetOutput.descriptor.mixerInfo ?: return null
                val mixer = AudioSystem.getMixer(mixerInfo)
                val lineInfo = DataLine.Info(SourceDataLine::class.java, format)
                if (!mixer.isLineSupported(lineInfo)) return null
                val sourceLine = mixer.getLine(lineInfo) as? SourceDataLine ?: return null
                sourceLine.open(format, 8192)
                sourceLine
            }
        }.getOrNull() ?: return null
        return SourceDataLinePcmSink(line)
    }

    private class SourceDataLinePcmSink(
        private val line: SourceDataLine
    ) : DesktopPcmSink {
        override val isOpen: Boolean
            get() = line.isOpen

        override fun start() {
            line.start()
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int): Int =
            line.write(buffer, offset, length)

        override fun stop() {
            line.stop()
        }

        override fun drain() {
            line.drain()
        }

        override fun flush() {
            line.flush()
        }

        override fun close() {
            line.close()
        }
    }
}

internal data class FfmpegSourceProbeResult(
    val selectedStreamId: String?,
    val sourceChannels: Int?,
    val headerComplete: Boolean
)

/**
 * Builds the FFmpeg decode command targeting the first audio stream (`0:a:0`) with
 * `-v info -hide_banner -nostats` so `Input #0` and `Stream mapping:` expose the original
 * source channel layout before PCM output starts.
 */
internal fun buildFfmpegDecodeCommand(
    executable: String,
    file: File,
    startMs: Long,
    outputChannels: Int,
    sampleRate: Int
): List<String> = ArrayList<String>().apply {
    add(executable)
    add("-nostdin")
    add("-hide_banner")
    add("-nostats")
    add("-v")
    add("info")
    if (startMs > 0L) {
        add("-ss")
        add(String.format(Locale.US, "%.3f", startMs / 1000.0))
    }
    add("-i")
    add(file.absolutePath)
    add("-map")
    add("0:a:0")
    add("-vn")
    add("-sn")
    add("-dn")
    add("-f")
    add("s16le")
    add("-ac")
    add(outputChannels.toString())
    add("-ar")
    add(sampleRate.toString())
    add("pipe:1")
}

/**
 * Stateful line-by-line parser for FFmpeg `stderr` (`-v info -hide_banner -nostats`).
 *
 * Guarantees:
 * - Only inspects audio stream declarations inside `Input #0` and ignores `Output #0` lines
 *   so `-ac 2` output stereo formatting never masks mono/surround source channels.
 * - Matches `Stream mapping:` (`Stream #0:X -> #0:0`) to resolve the exact selected audio stream.
 * - Fails safe to `sourceChannels = null` (unknown -> vocal attenuation bypassed) whenever stream
 *   selection is ambiguous or the channel layout cannot be parsed unambiguously.
 * - Retains only bounded stderr tails for concise error diagnostics without unbounded memory use.
 */
internal class FfmpegStderrChannelParser {
    private enum class Section {
        BEFORE_INPUT,
        IN_INPUT_0,
        IN_OTHER_INPUT,
        IN_STREAM_MAPPING,
        IN_OUTPUT
    }

    private var section: Section = Section.BEFORE_INPUT
    private val inputAudioChannels = LinkedHashMap<String, Int?>()
    private var selectedInputStreamId: String? = null
    private var headerComplete: Boolean = false

    private val recentNonBlankLines = ArrayDeque<String>(MAX_RECENT_LINES)
    private val errorHintLines = ArrayDeque<String>(MAX_ERROR_LINES)

    /**
     * Feeds one stderr line and returns `true` on the transition that marks the header complete
     * (when `Output #0` starts).
     */
    fun onLine(rawLine: String): Boolean {
        val line = rawLine.trimEnd('\r')
        val trimmed = line.trim()
        if (trimmed.isNotEmpty()) {
            appendBounded(recentNonBlankLines, trimmed, MAX_RECENT_LINES)
        }

        if (INPUT_0_HEADER_REGEX.containsMatchIn(line)) {
            section = Section.IN_INPUT_0
            return false
        }
        if (OTHER_INPUT_HEADER_REGEX.containsMatchIn(line)) {
            section = Section.IN_OTHER_INPUT
            return false
        }
        if (trimmed.startsWith("Stream mapping:")) {
            section = Section.IN_STREAM_MAPPING
            return false
        }
        if (OUTPUT_HEADER_REGEX.containsMatchIn(line)) {
            section = Section.IN_OUTPUT
            if (!headerComplete) {
                headerComplete = true
                return true
            }
            return false
        }

        when (section) {
            Section.IN_INPUT_0 -> {
                AUDIO_STREAM_REGEX.find(line)?.let { match ->
                    val streamId = match.groupValues[1]
                    val descriptor = match.groupValues[2]
                    val parsedChannels = extractChannelCountFromAudioDescriptor(descriptor)
                    inputAudioChannels[streamId] = parsedChannels
                }
            }

            Section.IN_STREAM_MAPPING -> {
                if (selectedInputStreamId == null) {
                    STREAM_MAPPING_REGEX.find(line)?.let { match ->
                        selectedInputStreamId = match.groupValues[1]
                    }
                }
            }

            Section.BEFORE_INPUT,
            Section.IN_OTHER_INPUT,
            Section.IN_OUTPUT -> Unit
        }

        if (trimmed.isNotEmpty() && isLikelyErrorLine(trimmed, section)) {
            appendBounded(errorHintLines, trimmed, MAX_ERROR_LINES)
        }
        return false
    }

    fun snapshot(): FfmpegSourceProbeResult {
        val mappedStreamId = selectedInputStreamId
        if (mappedStreamId != null) {
            return FfmpegSourceProbeResult(
                selectedStreamId = mappedStreamId,
                sourceChannels = inputAudioChannels[mappedStreamId],
                headerComplete = headerComplete
            )
        }
        if (inputAudioChannels.size == 1) {
            val sole = inputAudioChannels.entries.first()
            return FfmpegSourceProbeResult(
                selectedStreamId = sole.key,
                sourceChannels = sole.value,
                headerComplete = headerComplete
            )
        }
        return FfmpegSourceProbeResult(
            selectedStreamId = null,
            sourceChannels = null,
            headerComplete = headerComplete
        )
    }

    fun formatErrorSummary(exitCode: Int): String {
        val chosen = when {
            errorHintLines.isNotEmpty() -> errorHintLines.toList().takeLast(3)
            recentNonBlankLines.isNotEmpty() -> recentNonBlankLines.toList().takeLast(3)
            else -> emptyList()
        }
        val text = chosen.joinToString("\n").trim()
        return text.ifBlank { "FFmpeg exited with status $exitCode" }
    }

    private fun isLikelyErrorLine(trimmed: String, currentSection: Section): Boolean {
        val lower = trimmed.lowercase(Locale.ROOT)
        if (currentSection == Section.IN_OUTPUT &&
            !trimmed.startsWith("Metadata:") &&
            !trimmed.startsWith("Stream #") &&
            !trimmed.startsWith("encoder") &&
            !trimmed.startsWith("Press [q]")
        ) {
            return true
        }
        return ERROR_KEYWORDS.any { lower.contains(it) }
    }

    private fun appendBounded(deque: ArrayDeque<String>, value: String, limit: Int) {
        if (deque.size >= limit) {
            deque.removeFirst()
        }
        deque.addLast(value.take(MAX_LINE_CHARS))
    }

    companion object {
        private const val MAX_RECENT_LINES = 32
        private const val MAX_ERROR_LINES = 8
        private const val MAX_LINE_CHARS = 512

        private val INPUT_0_HEADER_REGEX = Regex("""^Input #0(?:,|\s)""")
        private val OTHER_INPUT_HEADER_REGEX = Regex("""^Input #[1-9]\d*(?:,|\s)""")
        private val OUTPUT_HEADER_REGEX = Regex("""^Output #\d+(?:,|\s)""")
        private val AUDIO_STREAM_REGEX =
            Regex("""^\s*Stream #(\d+:\d+)(?:\[[^\]]*]|\([^)]*\))*:\s*Audio:\s*(.+)$""")
        private val STREAM_MAPPING_REGEX =
            Regex("""^\s*Stream #(\d+:\d+)\b.*->\s*#0:0\b""")
        private val HZ_AND_LAYOUT_REGEX = Regex(""",\s*\d+\s*Hz\s*,\s*([^,]+)""")
        private val NUMERIC_CHANNELS_REGEX = Regex("""^(\d+)\s+channels?(?:\b|\s|\()""")
        private val TRAILING_DISPOSITION_REGEX =
            Regex("""\s*\((?:default|forced|dub|original|comment|lyrics|karaoke|hearing impaired|visual impaired)\)\s*$""")

        private val ERROR_KEYWORDS = listOf(
            "error",
            "invalid",
            "no such file",
            "permission denied",
            "matches no streams",
            "does not contain any stream",
            "could not",
            "cannot",
            "failed",
            "unsupported",
            "unknown decoder",
            "conversion failed"
        )

        private val NAMED_LAYOUT_CHANNELS = mapOf(
            "mono" to 1,
            "stereo" to 2,
            "downmix" to 2,
            "2.1" to 3,
            "3.0" to 3,
            "4.0" to 4,
            "quad" to 4,
            "3.1" to 4,
            "2.2" to 4,
            "5.0" to 5,
            "4.1" to 5,
            "5.1" to 6,
            "6.0" to 6,
            "hexagonal" to 6,
            "6.1" to 7,
            "7.0" to 7,
            "7.1" to 8,
            "octagonal" to 8,
            "cube" to 8,
            "hexadecagonal" to 16
        )

        private val FFMPEG_CHANNEL_TOKENS = setOf(
            "fl", "fr", "fc", "lfe", "bl", "br", "flc", "frc", "bc",
            "sl", "sr", "tc", "tfl", "tfc", "tfr", "tbl", "tbc", "tbr",
            "dl", "dr", "wl", "wr", "sdl", "sdr", "lfe2",
            "tsl", "tsr", "bfl", "bfc", "bfr"
        )

        internal fun extractChannelCountFromAudioDescriptor(descriptor: String): Int? {
            val layoutField = HZ_AND_LAYOUT_REGEX.find(descriptor)?.groupValues?.get(1) ?: return null
            return parseChannelCount(layoutField)
        }

        internal fun parseChannelCount(rawLayout: String): Int? {
            val normalized = rawLayout
                .trim()
                .lowercase(Locale.ROOT)
                .replace(TRAILING_DISPOSITION_REGEX, "")
                .trim()
            if (normalized.isEmpty()) return null

            NUMERIC_CHANNELS_REGEX.find(normalized)?.let { match ->
                return match.groupValues[1].toIntOrNull()?.takeIf { it > 0 }
            }

            NAMED_LAYOUT_CHANNELS[normalized]?.let { return it }

            val baseLayout = normalized.substringBefore('(').trim()
            NAMED_LAYOUT_CHANNELS[baseLayout]?.let { return it }

            if ('+' in normalized) {
                val tokens = normalized.split('+').map { it.trim() }.filter { it.isNotEmpty() }
                if (tokens.isNotEmpty() && tokens.all { it in FFMPEG_CHANNEL_TOKENS }) {
                    return tokens.size
                }
            }
            return null
        }
    }
}

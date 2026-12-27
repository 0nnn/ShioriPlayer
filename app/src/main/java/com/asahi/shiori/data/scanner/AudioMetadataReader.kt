package com.asahi.shiori.data.scanner

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.domain.model.TrackTagDetails
import com.kyant.taglib.AudioPropertiesReadStyle
import com.kyant.taglib.TagLib
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads embedded audio tags, lyrics, sidecar files, audio stream quality, and embedded cover art.
 *
 * Key improvements over the legacy `AudioMetadataUtils`:
 * - Opens `TagLib.getMetadata()` at most ONCE per track when reading both ruby & standard lyrics.
 * - Checks `file.exists()` before sidecar reads (zero FileNotFoundException stack traces).
 * - Handles UTF-8 BOM, UTF-16 BOM, strict UTF-8, GBK, and Shift-JIS fallback decoding.
 * - Fixes MediaExtractor bps->kbps unit conversion and `NO_VALUE` handling.
 * - Uses SHA-256 of `uri|dateModifiedSec` for embedded cover cache files (collision-free & auto-invalidated).
 */
@Singleton
class AudioMetadataReader @Inject constructor() {

    private data class EmbeddedLyricPair(
        val rubyLyrics: String?,
        val standardLyrics: String?
    )

    fun loadLyrics(
        context: Context,
        track: Track,
        embeddedFirst: Boolean,
        preferRuby: Boolean
    ): String {
        val filePath = track.contentPath ?: track.uri.path
        val basePath = filePath?.takeIf { it.isNotBlank() }?.substringBeforeLast('.')

        // Lazily read TagLib metadata at most ONCE
        var loadedTagPair: EmbeddedLyricPair? = null
        fun readEmbeddedOnce(): EmbeddedLyricPair {
            loadedTagPair?.let { return it }
            val result = loadEmbeddedLyricPair(context, track.uri, filePath)
            loadedTagPair = result
            return result
        }

        fun trySidecar(extensions: List<String>): String? {
            if (basePath == null) return null
            for (ext in extensions) {
                val content = readTextFileIfExists(basePath + ext)
                if (!content.isNullOrBlank()) return content
            }
            return null
        }

        val rubySidecarExts = listOf(".ruby.lrc", ".furi.lrc", ".ttml")
        val stdSidecarExts = listOf(".lrc", ".ttml")

        if (embeddedFirst) {
            if (preferRuby) {
                readEmbeddedOnce().rubyLyrics?.takeIf { it.isNotBlank() }?.let { return it }
                trySidecar(rubySidecarExts)?.let { return it }
            }
            readEmbeddedOnce().standardLyrics?.takeIf { it.isNotBlank() }?.let { return it }
            trySidecar(stdSidecarExts)?.let { return it }
        } else {
            if (preferRuby) {
                trySidecar(rubySidecarExts)?.let { return it }
                readEmbeddedOnce().rubyLyrics?.takeIf { it.isNotBlank() }?.let { return it }
            }
            trySidecar(stdSidecarExts)?.let { return it }
            readEmbeddedOnce().standardLyrics?.takeIf { it.isNotBlank() }?.let { return it }
        }

        return ""
    }

    fun readAudioQuality(
        context: Context,
        track: Track,
        exoSampleRateHz: Int,
        exoBitrateBps: Int
    ): AudioQuality {
        var sampleRateHz = if (exoSampleRateHz > 0) exoSampleRateHz else 0
        var bitrateKbps = if (exoBitrateBps > 0) exoBitrateBps / 1000 else 0
        val filePath = track.contentPath ?: track.uri.path

        if (sampleRateHz == 0 || bitrateKbps == 0) {
            val pfd = openReadOnlyDescriptor(context, track.uri, filePath)
            if (pfd != null) {
                runCatching {
                    pfd.use { fd ->
                        val props = TagLib.getAudioProperties(
                            fd.dup().detachFd(),
                            AudioPropertiesReadStyle.Fast
                        )
                        if (bitrateKbps == 0 && props != null && props.bitrate > 0) {
                            bitrateKbps = props.bitrate
                        }
                        if (sampleRateHz == 0 && props != null && props.sampleRate > 0) {
                            sampleRateHz = props.sampleRate
                        }
                    }
                }
            }
        }

        if (sampleRateHz == 0 || bitrateKbps == 0) {
            val extractor = MediaExtractor()
            try {
                if (!filePath.isNullOrBlank() && File(filePath).exists()) {
                    extractor.setDataSource(filePath)
                } else {
                    extractor.setDataSource(context, track.uri, null)
                }
                if (extractor.trackCount > 0) {
                    val format = extractor.getTrackFormat(0)
                    if (bitrateKbps == 0 && format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        val bps = format.getInteger(MediaFormat.KEY_BIT_RATE)
                        if (bps > 0) bitrateKbps = bps / 1000
                    }
                    if (sampleRateHz == 0 && format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        val hz = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (hz > 0) sampleRateHz = hz
                    }
                }
            } catch (_: Exception) {
                // Ignore unsupported containers
            } finally {
                extractor.release()
            }
        }

        val mime = track.mimeType.orEmpty()
        val isDolby = mime.contains("eac3", ignoreCase = true) ||
            mime.contains("ac3", ignoreCase = true) ||
            mime.contains("ac4", ignoreCase = true) ||
            mime.contains("dolby", ignoreCase = true)

        return AudioQuality(
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            isDolby = isDolby,
            mimeType = track.mimeType
        )
    }

    fun readTrackTagDetails(context: Context, track: Track): TrackTagDetails? {
        val filePath = track.contentPath ?: track.uri.path
        val pfd = openReadOnlyDescriptor(context, track.uri, filePath) ?: return null
        return runCatching {
            pfd.use { fd ->
                val metadata = TagLib.getMetadata(fd.dup().detachFd(), readPictures = false)
                val props = TagLib.getAudioProperties(fd.dup().detachFd(), AudioPropertiesReadStyle.Fast)
                val map = metadata?.propertyMap ?: emptyMap()

                val rawYear = firstTagValue(map, YEAR_TAG_KEYS)
                val cleanYear = rawYear?.let { raw ->
                    ISO_DATE_REGEX.find(raw)?.value ?: raw
                } ?: track.year?.takeIf { it > 0 }?.toString()

                TrackTagDetails(
                    title = firstTagValue(map, TITLE_KEYS),
                    artist = firstTagValue(map, ARTIST_KEYS),
                    album = firstTagValue(map, ALBUM_KEYS),
                    year = cleanYear,
                    genre = firstTagValue(map, GENRE_KEYS),
                    bitrateKbps = props?.bitrate?.takeIf { it > 0 },
                    sampleRateHz = props?.sampleRate?.takeIf { it > 0 }
                )
            }
        }.getOrNull()
    }

    data class ReplayGainInfo(
        val trackGainDb: Float? = null,
        val trackPeak: Float? = null,
        val albumGainDb: Float? = null,
        val albumPeak: Float? = null
    )

    data class ScanTagResult(
        val replayGain: ReplayGainInfo = ReplayGainInfo(),
        val embeddedCoverUri: Uri? = null
    )

    fun readScanMetadata(
        context: Context,
        track: Track,
        extractCover: Boolean
    ): ScanTagResult {
        val cacheDir = if (extractCover) File(context.cacheDir, EMBEDDED_COVER_DIR).apply { mkdirs() } else null
        val outFile = cacheDir?.let {
            val keyHash = sha256Hex("${track.uri}|${track.dateModifiedSec}").take(32)
            File(it, "$keyHash.img")
        }
        val cachedCoverUri = outFile?.takeIf { it.exists() && it.length() > 0L }?.let(Uri::fromFile)
        val needPictureRead = extractCover && cachedCoverUri == null

        val filePath = track.contentPath ?: track.uri.path
        val pfd = openReadOnlyDescriptor(context, track.uri, filePath)
            ?: return ScanTagResult(embeddedCoverUri = cachedCoverUri)

        return runCatching {
            pfd.use { fd ->
                val metadata = TagLib.getMetadata(fd.dup().detachFd(), readPictures = needPictureRead)
                val replayGain = metadata?.propertyMap
                    ?.let(::parseReplayGainFromPropertyMap)
                    ?: ReplayGainInfo()

                val coverUri = cachedCoverUri ?: if (needPictureRead && outFile != null) {
                    val pic = metadata?.pictures?.firstOrNull { it.data.isNotEmpty() }
                    if (pic != null) {
                        outFile.writeBytes(pic.data)
                        Uri.fromFile(outFile)
                    } else {
                        null
                    }
                } else {
                    null
                }
                ScanTagResult(replayGain = replayGain, embeddedCoverUri = coverUri)
            }
        }.getOrElse { ScanTagResult(embeddedCoverUri = cachedCoverUri) }
    }

    fun extractEmbeddedCoverToCache(context: Context, track: Track): Uri? {
        val cacheDir = File(context.cacheDir, EMBEDDED_COVER_DIR).apply { mkdirs() }
        val keyHash = sha256Hex("${track.uri}|${track.dateModifiedSec}").take(32)
        val outFile = File(cacheDir, "$keyHash.img")
        if (outFile.exists() && outFile.length() > 0L) {
            return Uri.fromFile(outFile)
        }
        val filePath = track.contentPath ?: track.uri.path
        val pfd = openReadOnlyDescriptor(context, track.uri, filePath) ?: return null
        return runCatching {
            pfd.use { fd ->
                val pictures = TagLib.getPictures(fd.dup().detachFd())
                val firstPic = pictures.firstOrNull { it.data.isNotEmpty() } ?: return@use null
                outFile.writeBytes(firstPic.data)
                Uri.fromFile(outFile)
            }
        }.getOrNull()
    }

    private fun loadEmbeddedLyricPair(
        context: Context,
        uri: Uri,
        filePath: String?
    ): EmbeddedLyricPair {
        val pfd = openReadOnlyDescriptor(context, uri, filePath) ?: return EmbeddedLyricPair(null, null)
        return runCatching {
            pfd.use { fd ->
                val metadata = TagLib.getMetadata(fd.dup().detachFd(), readPictures = false)
                    ?: return@use EmbeddedLyricPair(null, null)
                val map = metadata.propertyMap
                EmbeddedLyricPair(
                    rubyLyrics = extractLyricsFromPropertyMap(map, onlyRubyKeys = true),
                    standardLyrics = extractLyricsFromPropertyMap(map, onlyRubyKeys = false)
                )
            }
        }.getOrElse { EmbeddedLyricPair(null, null) }
    }

    private fun openReadOnlyDescriptor(
        context: Context,
        uri: Uri?,
        filePath: String?
    ): ParcelFileDescriptor? {
        if (!filePath.isNullOrBlank()) {
            runCatching {
                val file = File(filePath)
                if (file.exists() && file.canRead()) {
                    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                }
            }
        }
        if (uri != null) {
            runCatching {
                return context.contentResolver.openFileDescriptor(uri, "r")
            }
        }
        return null
    }

    private fun readTextFileIfExists(path: String): String? {
        val file = File(path)
        if (!file.exists() || !file.isFile || !file.canRead()) return null
        return runCatching {
            decodeTextBytes(file.readBytes())
        }.getOrNull()
    }

    companion object {
        private const val EMBEDDED_COVER_DIR = "embedded_covers"
        private val ISO_DATE_REGEX = Regex("\\d{4}(-\\d{2}(-\\d{2})?)?")

        private val RUBY_LYRIC_KEYS = listOf(
            "LYRICS_RUBY",
            "RUBY_LYRICS",
            "FURIGANA_LYRICS",
            "LYRICS_FURIGANA"
        )

        private val STANDARD_LYRIC_KEYS = listOf(
            "LYRICS",
            "SYNCEDLYRICS",
            "UNSYNCEDLYRICS",
            "UNSYNCED LYRICS",
            "LYRIC",
            "USLT",
            "SYLT",
            "©LYR",
            "WM/LYRICS"
        )

        private val YEAR_TAG_KEYS = listOf(
            "DATE", "YEAR", "ORIGINALDATE", "RELEASEDATE", "RECORDINGDATE", "TDRC", "TYER", "©DAY"
        )
        private val TITLE_KEYS = listOf("TITLE", "TIT2", "©NAM")
        private val ARTIST_KEYS = listOf("ARTIST", "TPE1", "©ART")
        private val ALBUM_KEYS = listOf("ALBUM", "TALB", "©ALB")
        private val GENRE_KEYS = listOf("GENRE", "TCON", "©GEN")

        private val RG_TRACK_GAIN_KEYS = listOf(
            "REPLAYGAIN_TRACK_GAIN", "TXXX:REPLAYGAIN_TRACK_GAIN", "----:COM.APPLE.ITUNES:REPLAYGAIN_TRACK_GAIN"
        )
        private val RG_TRACK_PEAK_KEYS = listOf(
            "REPLAYGAIN_TRACK_PEAK", "TXXX:REPLAYGAIN_TRACK_PEAK", "----:COM.APPLE.ITUNES:REPLAYGAIN_TRACK_PEAK"
        )
        private val RG_ALBUM_GAIN_KEYS = listOf(
            "REPLAYGAIN_ALBUM_GAIN", "TXXX:REPLAYGAIN_ALBUM_GAIN", "----:COM.APPLE.ITUNES:REPLAYGAIN_ALBUM_GAIN"
        )
        private val RG_ALBUM_PEAK_KEYS = listOf(
            "REPLAYGAIN_ALBUM_PEAK", "TXXX:REPLAYGAIN_ALBUM_PEAK", "----:COM.APPLE.ITUNES:REPLAYGAIN_ALBUM_PEAK"
        )
        private val R128_TRACK_GAIN_KEYS = listOf("R128_TRACK_GAIN")
        private val R128_ALBUM_GAIN_KEYS = listOf("R128_ALBUM_GAIN")
        private val GAIN_NUMBER_REGEX = Regex("[+-]?\\d+(?:\\.\\d+)?")

        internal fun parseReplayGainFromPropertyMap(
            propertyMap: Map<String, Array<String>>
        ): ReplayGainInfo {
            if (propertyMap.isEmpty()) return ReplayGainInfo()

            val trackGain = firstTagValue(propertyMap, RG_TRACK_GAIN_KEYS)?.let(::parseGainDb)
                ?: firstTagValue(propertyMap, R128_TRACK_GAIN_KEYS)?.let(::parseR128GainDb)
            val trackPeak = firstTagValue(propertyMap, RG_TRACK_PEAK_KEYS)?.let(::parsePeak)
            val albumGain = firstTagValue(propertyMap, RG_ALBUM_GAIN_KEYS)?.let(::parseGainDb)
                ?: firstTagValue(propertyMap, R128_ALBUM_GAIN_KEYS)?.let(::parseR128GainDb)
            val albumPeak = firstTagValue(propertyMap, RG_ALBUM_PEAK_KEYS)?.let(::parsePeak)

            return ReplayGainInfo(
                trackGainDb = trackGain,
                trackPeak = trackPeak,
                albumGainDb = albumGain,
                albumPeak = albumPeak
            )
        }

        internal fun parseGainDb(raw: String): Float? {
            val match = GAIN_NUMBER_REGEX.find(raw.replace(',', '.'))?.value ?: return null
            val value = match.toFloatOrNull() ?: return null
            return value.takeIf { it.isFinite() && it in -30f..30f }
        }

        internal fun parseR128GainDb(raw: String): Float? {
            // Opus R128 tags store Q7.8 fixed-point dB relative to -23 LUFS; shift +5 dB to ReplayGain -18 LUFS reference
            val q78 = raw.trim().toIntOrNull() ?: return null
            val db = (q78 / 256f) + 5.0f
            return db.takeIf { it.isFinite() && it in -30f..30f }
        }

        internal fun parsePeak(raw: String): Float? {
            val value = raw.trim().replace(',', '.').toFloatOrNull() ?: return null
            return value.takeIf { it.isFinite() && it > 0f && it <= 10f }
        }

        internal fun isRubyKey(key: String?): Boolean {
            if (key.isNullOrBlank()) return false
            return RUBY_LYRIC_KEYS.any { key.equals(it, ignoreCase = true) } ||
                (key.contains("LYRIC", ignoreCase = true) &&
                    (key.contains("RUBY", ignoreCase = true) || key.contains("FURIGANA", ignoreCase = true)))
        }

        internal fun extractLyricsFromPropertyMap(
            propertyMap: Map<String, Array<String>>,
            onlyRubyKeys: Boolean = false
        ): String? {
            if (propertyMap.isEmpty()) return null

            for (rubyKey in RUBY_LYRIC_KEYS) {
                val matched = propertyMap.entries.firstOrNull { (k, _) -> k.equals(rubyKey, ignoreCase = true) }
                val joined = matched?.value?.filter { it.isNotBlank() }?.joinToString("\n")
                if (!joined.isNullOrBlank()) return joined
            }
            val rubyFuzzy = propertyMap.entries.firstOrNull { (k, _) -> isRubyKey(k) }
                ?.value?.filter { it.isNotBlank() }?.joinToString("\n")
            if (!rubyFuzzy.isNullOrBlank()) return rubyFuzzy
            if (onlyRubyKeys) return null

            for (key in STANDARD_LYRIC_KEYS) {
                val matched = propertyMap.entries.firstOrNull { (k, _) -> k.equals(key, ignoreCase = true) }
                val joined = matched?.value?.filter { it.isNotBlank() }?.joinToString("\n")
                if (!joined.isNullOrBlank()) return joined
            }

            return propertyMap.entries.firstOrNull { (k, _) -> k.contains("LYRIC", ignoreCase = true) }
                ?.value?.filter { it.isNotBlank() }?.joinToString("\n")?.takeIf { it.isNotBlank() }
        }

        private fun firstTagValue(propertyMap: Map<String, Array<String>>, keys: List<String>): String? {
            for (key in keys) {
                val match = propertyMap.entries.firstOrNull { (k, _) -> k.equals(key, ignoreCase = true) }
                val value = match?.value?.firstOrNull { it.isNotBlank() }?.trim()
                if (!value.isNullOrBlank()) return value
            }
            return null
        }

        internal fun decodeTextBytes(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            // Check BOM markers
            if (bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte()
            ) {
                return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            }
            if (bytes.size >= 2) {
                if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                    return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                }
                if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                    return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                }
            }
            // Try strict UTF-8 first
            try {
                val decoder = Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                return decoder.decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: Exception) {
                // Fall back to common CJK encodings
            }
            for (charsetName in listOf("GBK", "Shift_JIS")) {
                try {
                    val cs = Charset.forName(charsetName)
                    val decoder = cs.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                    return decoder.decode(ByteBuffer.wrap(bytes)).toString()
                } catch (_: Exception) {
                    // Try next
                }
            }
            return String(bytes, Charsets.UTF_8)
        }

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val hex = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xFF
                hex.append(HEX_CHARS[v ushr 4])
                hex.append(HEX_CHARS[v and 0x0F])
            }
            return hex.toString()
        }

        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}

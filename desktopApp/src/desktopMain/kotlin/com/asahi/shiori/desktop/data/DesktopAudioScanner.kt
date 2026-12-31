package com.asahi.shiori.desktop.data

import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.DisplayDefaults
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.TrackArtists
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.parser.LyricParser
import com.asahi.shiori.lyrics.parser.RedundantRubyCleaner
import kotlinx.serialization.Serializable
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.logging.Level
import java.util.logging.Logger
import javax.sound.sampled.AudioSystem

@Serializable
data class ScannedDesktopTrack(
    val track: MediaTrack,
    val quality: AudioQuality
)

/**
 * Pure JVM local folder scanner, metadata/ReplayGain extractor, cover-art cache writer,
 * and embedded/sidecar lyric resolver for Windows and Linux (amd64 / arm64).
 */
class DesktopAudioScanner(
    private val coverCacheDir: File = DesktopAppPaths.coverCacheDir
) {
    private val ffmpegPath: String? by lazy { DesktopAudioEngine.resolveFfmpegExecutable() }

    init {
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
    }

    fun scanFolders(
        roots: List<String>,
        excludeUnderOneMinute: Boolean = false,
        readEmbeddedCover: Boolean = true
    ): List<ScannedDesktopTrack> {
        val seenPaths = HashSet<String>()
        val results = ArrayList<ScannedDesktopTrack>()

        for (rootPath in roots) {
            val root = File(rootPath)
            if (!root.exists() || !root.isDirectory) continue
            root.walkTopDown()
                .onEnter { dir -> !dir.name.startsWith(".") }
                .filter { file ->
                    file.isFile &&
                        !file.name.startsWith(".") &&
                        file.extension.lowercase() in SUPPORTED_EXTENSIONS
                }
                .forEach { file ->
                    val canonical = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
                    if (seenPaths.add(canonical)) {
                        val scanned = readTrack(file, readEmbeddedCover)
                        if (scanned != null && (!excludeUnderOneMinute || scanned.track.durationMs >= 60_000L || scanned.track.durationMs == 0L)) {
                            results.add(scanned)
                        }
                    }
                }
        }
        return results
    }

    fun readTrack(file: File, readEmbeddedCover: Boolean = true): ScannedDesktopTrack? {
        if (!file.exists() || !file.isFile) return null
        val ext = file.extension.lowercase()
        val mime = mimeForExtension(ext)
        val folderFile = file.parentFile
        val folderPath = folderFile?.absolutePath.orEmpty()
        val folderName = folderFile?.name.orEmpty()
        val lastModifiedSec = file.lastModified() / 1000L

        var title = file.nameWithoutExtension.ifBlank { DisplayDefaults.UNKNOWN_TITLE }
        var artist = DisplayDefaults.UNKNOWN_ARTIST
        var album = folderName.ifBlank { DisplayDefaults.UNKNOWN_ALBUM }
        var albumArtist: String? = null
        var trackNumber: Int? = null
        var discNumber: Int? = null
        var genre: String? = null
        var year: Int? = null
        var composer: String? = null
        var durationMs = 0L
        var bitrateKbps = 0
        var sampleRateHz = 0
        var artworkUri: String? = if (readEmbeddedCover) findCachedArtwork(file) else null
        var rgTrackGain: Float? = null
        var rgTrackPeak: Float? = null
        var rgAlbumGain: Float? = null
        var rgAlbumPeak: Float? = null
        var taggerSucceeded = false

        runCatching {
            val audioFile = AudioFileIO.read(file)
            taggerSucceeded = true
            val header = audioFile.audioHeader
            if (header != null) {
                durationMs = (header.preciseTrackLength * 1000.0).toLong().coerceAtLeast(0L)
                if (durationMs == 0L && header.trackLength > 0) {
                    durationMs = header.trackLength * 1000L
                }
                bitrateKbps = header.bitRateAsNumber.toInt().coerceAtLeast(0)
                sampleRateHz = header.sampleRateAsNumber.coerceAtLeast(0)
            }
            val tag = audioFile.tag
            if (tag != null) {
                tag.firstNonBlank(FieldKey.TITLE)?.let { title = it }
                tag.firstNonBlank(FieldKey.ARTIST)?.let { artist = it }
                tag.firstNonBlank(FieldKey.ALBUM)?.let { album = it }
                albumArtist = tag.firstNonBlank(FieldKey.ALBUM_ARTIST)
                trackNumber = tag.firstNonBlank(FieldKey.TRACK)?.substringBefore('/')?.trim()?.toIntOrNull()
                discNumber = tag.firstNonBlank(FieldKey.DISC_NO)?.substringBefore('/')?.trim()?.toIntOrNull()
                genre = tag.firstNonBlank(FieldKey.GENRE)
                year = tag.firstNonBlank(FieldKey.YEAR)?.take(4)?.toIntOrNull()
                composer = tag.firstNonBlank(FieldKey.COMPOSER)

                rgTrackGain = parseReplayGainDb(tag.firstRaw("REPLAYGAIN_TRACK_GAIN"))
                rgTrackPeak = tag.firstRaw("REPLAYGAIN_TRACK_PEAK")?.toFloatOrNull()
                rgAlbumGain = parseReplayGainDb(tag.firstRaw("REPLAYGAIN_ALBUM_GAIN"))
                rgAlbumPeak = tag.firstRaw("REPLAYGAIN_ALBUM_PEAK")?.toFloatOrNull()

                if (readEmbeddedCover && artworkUri == null) {
                    val embeddedBytes = runCatching {
                        tag.artworkList
                            ?.firstOrNull { art -> art?.binaryData?.isNotEmpty() == true }
                            ?.binaryData
                            ?: tag.firstArtwork?.binaryData
                    }.getOrNull()
                    if (embeddedBytes != null && embeddedBytes.isNotEmpty()) {
                        artworkUri = cacheArtwork(file, embeddedBytes)
                    }
                }
            }
        }

        // Fallback duration & sample rate for standard PCM WAV/AIFF if jaudiotagger couldn't parse header
        if (durationMs == 0L && (ext == "wav" || ext == "aiff" || ext == "aif")) {
            runCatching {
                AudioSystem.getAudioFileFormat(file).let { fmt ->
                    val frameRate = fmt.format.frameRate
                    val frameLen = fmt.frameLength
                    if (frameRate > 0f && frameLen > 0) {
                        durationMs = ((frameLen / frameRate) * 1000f).toLong()
                        if (sampleRateHz == 0) sampleRateHz = fmt.format.sampleRate.toInt()
                    }
                }
            }
        }

        // Fallback embedded artwork extraction via ffmpeg for formats jaudiotagger misses (Opus/MKA/WV/APE/DSF/etc.)
        if (readEmbeddedCover && artworkUri == null && (!taggerSucceeded || ext in FFMPEG_ARTWORK_FALLBACK_EXTENSIONS)) {
            val extracted = extractArtworkViaFfmpeg(file)
            if (extracted != null && extracted.isNotEmpty()) {
                artworkUri = cacheArtwork(file, extracted)
            }
        }

        if (artworkUri == null && folderFile != null) {
            artworkUri = findFolderCover(folderFile)?.toURI()?.toString()
        }

        val uri = file.toURI().toString()
        val id = sha256Short(file.absolutePath)
        val artists = TrackArtists.splitArtists(artist)
        val track = MediaTrack(
            id = id,
            uri = uri,
            contentPath = file.absolutePath,
            mimeType = mime,
            title = title,
            artist = TrackArtists.formatArtists(artists),
            artistList = artists,
            album = album,
            albumArtist = albumArtist,
            artworkUri = artworkUri,
            trackNumber = trackNumber,
            discNumber = discNumber,
            genre = genre,
            year = year,
            durationMs = durationMs,
            dateAddedSec = lastModifiedSec,
            dateModifiedSec = lastModifiedSec,
            folderPath = folderPath,
            folderName = folderName,
            composer = composer,
            replayGainTrackGainDb = rgTrackGain,
            replayGainTrackPeak = rgTrackPeak,
            replayGainAlbumGainDb = rgAlbumGain,
            replayGainAlbumPeak = rgAlbumPeak
        )
        val quality = AudioQuality(
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            mimeType = mime
        )
        return ScannedDesktopTrack(track = track, quality = quality)
    }

    fun loadLyrics(track: MediaTrack, settings: AppSettings): ParsedLyrics {
        val path = track.contentPath ?: return ParsedLyrics.EMPTY
        val audioFile = File(path)
        if (!audioFile.exists()) return ParsedLyrics.EMPTY

        val sidecarRaw = readSidecarLyrics(audioFile)
        val embeddedRaw = readEmbeddedLyrics(audioFile)
        val candidates = if (settings.embeddedLyricsFirst) {
            listOfNotNull(embeddedRaw, sidecarRaw)
        } else {
            listOfNotNull(sidecarRaw, embeddedRaw)
        }

        for (raw in candidates) {
            val parsed = LyricParser.parse(raw, filterCredits = settings.lyricFilterCredits)
            if (!parsed.isEmpty) {
                return if (settings.lyricCleanRedundantRuby) {
                    RedundantRubyCleaner.clean(parsed)
                } else {
                    parsed
                }
            }
        }
        return ParsedLyrics.EMPTY
    }

    private fun readSidecarLyrics(audioFile: File): String? {
        val dir = audioFile.parentFile ?: return null
        val base = audioFile.nameWithoutExtension
        val candidates = listOf(
            File(dir, "$base.ttml"),
            File(dir, "$base.lrc"),
            File(dir, "$base.LRC"),
            File(dir, "$base.TTML")
        )
        for (candidate in candidates) {
            if (candidate.exists() && candidate.isFile && candidate.length() <= 4 * 1024 * 1024) {
                val text = runCatching { candidate.readText(Charsets.UTF_8) }.getOrNull()
                if (!text.isNullOrBlank()) return text
            }
        }
        return null
    }

    private fun readEmbeddedLyrics(audioFile: File): String? {
        return runCatching {
            val tag = AudioFileIO.read(audioFile).tag ?: return@runCatching null
            tag.firstNonBlank(FieldKey.LYRICS)
                ?: tag.firstRaw("LYRICS")
                ?: tag.firstRaw("UNSYNCEDLYRICS")
        }.getOrNull()
    }

    private fun artworkCacheKey(audioFile: File): String =
        sha256Short("${audioFile.absolutePath}|${audioFile.lastModified()}")

    private fun findCachedArtwork(audioFile: File): String? {
        val key = artworkCacheKey(audioFile)
        for (ext in CACHED_ARTWORK_EXTS) {
            val file = File(coverCacheDir, "$key.$ext")
            if (file.exists() && file.isFile && file.length() > 0L) {
                return file.toURI().toString()
            }
        }
        return null
    }

    private fun cacheArtwork(audioFile: File, bytes: ByteArray): String? {
        return runCatching {
            coverCacheDir.mkdirs()
            val key = artworkCacheKey(audioFile)
            val ext = detectImageExtension(bytes)
            val target = File(coverCacheDir, "$key.$ext")
            if (!target.exists() || target.length() <= 0L) {
                target.writeBytes(bytes)
            }
            target.toURI().toString()
        }.getOrNull()
    }

    private fun extractArtworkViaFfmpeg(audioFile: File): ByteArray? {
        val exe = ffmpegPath ?: return null
        return runCatching {
            val proc = ProcessBuilder(
                exe,
                "-v", "error",
                "-i", audioFile.absolutePath,
                "-an",
                "-map", "0:v:0",
                "-c:v", "copy",
                "-frames:v", "1",
                "-f", "image2pipe",
                "-"
            ).start()
            val bytes = proc.inputStream.use { it.readBytes() }
            val finished = proc.waitFor(2, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return@runCatching null
            }
            if (proc.exitValue() == 0 && bytes.size >= 32) bytes else null
        }.getOrNull()
    }

    internal fun findFolderCover(dir: File): File? {
        val files = dir.listFiles() ?: return null
        val imageFiles = files.filter { file ->
            file.isFile && file.extension.lowercase() in FOLDER_COVER_EXTENSIONS
        }
        if (imageFiles.isEmpty()) return null
        val preferred = imageFiles.firstOrNull { file ->
            file.nameWithoutExtension.lowercase() in FOLDER_COVER_BASENAMES
        }
        return preferred ?: imageFiles.singleOrNull()
    }

    private fun detectImageExtension(bytes: ByteArray): String = when {
        bytes.size >= 4 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() -> "png"

        bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte() -> "webp"

        else -> "jpg"
    }

    private fun Tag.firstNonBlank(key: FieldKey): String? =
        runCatching { getFirst(key)?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()

    private fun Tag.firstRaw(id: String): String? =
        runCatching { getFirst(id)?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()

    private fun parseReplayGainDb(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        return raw.replace("dB", "", ignoreCase = true).trim().toFloatOrNull()
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val CACHED_ARTWORK_EXTS = listOf("jpg", "png", "webp")
        private val FOLDER_COVER_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp")
        private val FOLDER_COVER_BASENAMES = setOf("cover", "folder", "front", "album", "artwork", "albumart")
        private val FFMPEG_ARTWORK_FALLBACK_EXTENSIONS = setOf("opus", "mka", "wv", "ape", "dsf", "m4a", "alac", "aac", "ogg")

        val SUPPORTED_EXTENSIONS: Set<String> = setOf(
            "flac", "mp3", "m4a", "aac", "alac", "ogg", "opus",
            "wav", "aiff", "aif", "wma", "wv", "ape", "dsf", "mka"
        )

        fun mimeForExtension(ext: String): String = when (ext.lowercase()) {
            "flac" -> "audio/flac"
            "mp3" -> "audio/mpeg"
            "m4a", "aac", "alac" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wav" -> "audio/wav"
            "aiff", "aif" -> "audio/aiff"
            "wma" -> "audio/x-ms-wma"
            "wv" -> "audio/x-wavpack"
            "ape" -> "audio/x-ape"
            "dsf" -> "audio/dsf"
            else -> "audio/*"
        }
    }
}

package com.asahi.shiori.data.scanner

import android.content.Context
import android.net.Uri
import com.asahi.shiori.data.local.entity.TrackEntity
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.domain.model.DisplayDefaults
import com.asahi.shiori.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import uk.akane.libphonograph.constructor.ItemConstructor
import uk.akane.libphonograph.reader.Reader
import uk.akane.libphonograph.reader.ReaderConfiguration
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaStoreScanner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val metadataReader: AudioMetadataReader,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun scanTracks(
        excludeUnderOneMinute: Boolean,
        readEmbeddedCover: Boolean,
        existingById: Map<String, TrackEntity> = emptyMap()
    ): List<TrackEntity> = withContext(ioDispatcher) {
        val rawTracks = ArrayList<Track>()
        val config = ReaderConfiguration(
            ItemConstructor { uri, mediaId, mimeType, title, writer, compilation,
                              composer, artist, albumTitle, albumArtist, artworkUri,
                              cdTrackNumber, trackNumber, discNumber, genre,
                              _, _, recordingYear, releaseYear,
                              artistId, albumId, _, author, addDate,
                              duration, modifiedDate ->
                val path = uri.path.orEmpty()
                val folderPath = path.substringBeforeLast('/', missingDelimiterValue = "")
                val folderName = folderPath.substringAfterLast('/', missingDelimiterValue = folderPath)
                val artistList = Track.splitArtists(artist)
                val resolvedYear = (releaseYear ?: recordingYear)?.takeIf { it > 0 }
                val track = Track(
                    id = mediaId.toString(),
                    uri = uri,
                    contentPath = path.takeIf { it.isNotBlank() },
                    mimeType = mimeType,
                    title = title.takeIf { it.isNotBlank() } ?: DisplayDefaults.UNKNOWN_TITLE,
                    artist = Track.formatArtists(artistList),
                    artistList = artistList,
                    album = albumTitle?.takeIf { it.isNotBlank() } ?: DisplayDefaults.UNKNOWN_ALBUM,
                    albumArtist = albumArtist,
                    artworkUri = artworkUri,
                    trackNumber = trackNumber,
                    discNumber = discNumber,
                    cdTrackNumber = cdTrackNumber?.toIntOrNull(),
                    genre = genre,
                    year = resolvedYear,
                    durationMs = duration ?: 0L,
                    dateAddedSec = addDate ?: 0L,
                    dateModifiedSec = modifiedDate ?: 0L,
                    folderPath = folderPath,
                    folderName = folderName,
                    artistId = artistId,
                    albumId = albumId,
                    composer = composer,
                    writer = writer,
                    author = author,
                    compilation = compilation
                )
                rawTracks.add(track)
                track
            },
            shouldFetchPlaylist = false,
            shouldIncludeExtraFormat = true
        )

        Reader.readFromMediaStore(context, config)

        val filtered = if (excludeUnderOneMinute) {
            rawTracks.filter { it.durationMs >= MIN_DURATION_MS }
        } else {
            rawTracks
        }
        if (filtered.isEmpty()) return@withContext emptyList()

        val semaphore = Semaphore(TAG_SCAN_CONCURRENCY)
        coroutineScope {
            filtered.map { track ->
                val existing = existingById[track.id]
                val metadataFresh = existing != null &&
                    existing.dateModifiedSec == track.dateModifiedSec &&
                    existing.tagMetadataScanned

                if (metadataFresh) {
                    val existingCoverUri = if (readEmbeddedCover) {
                        resolveValidCachedCoverUri(existing.artworkUri)
                    } else {
                        null
                    }
                    val needCoverOnly = readEmbeddedCover && existingCoverUri == null
                    if (!needCoverOnly) {
                        val reused = track.copy(
                            artworkUri = existingCoverUri ?: track.artworkUri,
                            replayGainTrackGainDb = existing.replayGainTrackGainDb,
                            replayGainTrackPeak = existing.replayGainTrackPeak,
                            replayGainAlbumGainDb = existing.replayGainAlbumGainDb,
                            replayGainAlbumPeak = existing.replayGainAlbumPeak
                        )
                        return@map async { TrackEntity.fromDomain(reused, tagMetadataScanned = true) }
                    }
                    async {
                        semaphore.withPermit {
                            val embedded = metadataReader.extractEmbeddedCoverToCache(context, track)
                            val enriched = track.copy(
                                artworkUri = embedded ?: track.artworkUri,
                                replayGainTrackGainDb = existing.replayGainTrackGainDb,
                                replayGainTrackPeak = existing.replayGainTrackPeak,
                                replayGainAlbumGainDb = existing.replayGainAlbumGainDb,
                                replayGainAlbumPeak = existing.replayGainAlbumPeak
                            )
                            TrackEntity.fromDomain(enriched, tagMetadataScanned = true)
                        }
                    }
                } else {
                    async {
                        semaphore.withPermit {
                            val scanResult = metadataReader.readScanMetadata(
                                context = context,
                                track = track,
                                extractCover = readEmbeddedCover
                            )
                            val enriched = track.copy(
                                artworkUri = scanResult.embeddedCoverUri ?: track.artworkUri,
                                replayGainTrackGainDb = scanResult.replayGain.trackGainDb,
                                replayGainTrackPeak = scanResult.replayGain.trackPeak,
                                replayGainAlbumGainDb = scanResult.replayGain.albumGainDb,
                                replayGainAlbumPeak = scanResult.replayGain.albumPeak
                            )
                            TrackEntity.fromDomain(enriched, tagMetadataScanned = true)
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun resolveValidCachedCoverUri(uriString: String?): Uri? {
        if (uriString.isNullOrBlank() || !uriString.startsWith("file://")) return null
        val parsed = Uri.parse(uriString)
        val path = parsed.path ?: return null
        val file = File(path)
        return if (file.exists() && file.length() > 0L) parsed else null
    }

    companion object {
        private const val MIN_DURATION_MS = 60_000L
        private const val TAG_SCAN_CONCURRENCY = 4
    }
}

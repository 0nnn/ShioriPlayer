package com.asahi.shiori.data

import android.net.TestUri
import android.net.Uri
import com.asahi.shiori.data.repository.MusicRepository
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.CodecMode
import com.asahi.shiori.domain.model.FluidQuality
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicSortingAndDomainTest {

    private fun fakeTrack(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        durationMs: Long = 100_000L,
        modifiedSec: Long = 10L,
        folderPath: String = "/music/a",
        folderName: String = "a"
    ): Track {
        val artistList = Track.splitArtists(artist)
        val uri: Uri = TestUri("content://media/external/audio/media/$id")
        return Track(
            id = id,
            uri = uri,
            title = title,
            artist = Track.formatArtists(artistList),
            artistList = artistList,
            album = album,
            durationMs = durationMs,
            dateModifiedSec = modifiedSec,
            folderPath = folderPath,
            folderName = folderName
        )
    }

    @Test
    fun sortTracks_usesNumericDurationAndModifiedDate() {
        val list = listOf(
            fakeTrack("1", "Long", durationMs = 100_000L, modifiedSec = 100L),
            fakeTrack("2", "Short", durationMs = 20_000L, modifiedSec = 20L),
            fakeTrack("3", "Mid", durationMs = 5_000L, modifiedSec = 5L)
        )

        val byDurAsc = MusicRepository.sortTracks(list, SongSortOrder.DURATION, descending = false)
        assertEquals(listOf("3", "2", "1"), byDurAsc.map { it.id })

        val byDurDesc = MusicRepository.sortTracks(list, SongSortOrder.DURATION, descending = true)
        assertEquals(listOf("1", "2", "3"), byDurDesc.map { it.id })

        val byModAsc = MusicRepository.sortTracks(list, SongSortOrder.MODIFIED_DATE, descending = false)
        assertEquals(listOf("3", "2", "1"), byModAsc.map { it.id })
    }

    @Test
    fun sortTracks_handlesEmptyTitleAndArtistSafely() {
        val list = listOf(
            fakeTrack("1", "", artist = ""),
            fakeTrack("2", "Beta", artist = "Zeta"),
            fakeTrack("3", "Alpha", artist = "A")
        )
        val sorted = MusicRepository.sortTracks(list, SongSortOrder.TITLE, descending = false)
        assertEquals(listOf("1", "3", "2"), sorted.map { it.id })
    }

    @Test
    fun splitArtists_picksMostFrequentDelimiter() {
        assertEquals(listOf("A", "B", "C"), Track.splitArtists("A、B、C"))
        assertEquals(listOf("A", "B", "C"), Track.splitArtists("A / B / C"))
        assertEquals(listOf("Unknown Artist"), Track.splitArtists("   "))
    }

    @Test
    fun aggregateAlbumsArtistsAndFolders() {
        val tracks = listOf(
            fakeTrack("1", "T1", artist = "Alice、Bob", album = "X", durationMs = 1000, folderPath = "/m/pop", folderName = "pop"),
            fakeTrack("2", "T2", artist = "Alice", album = "X", durationMs = 2000, folderPath = "/m/pop", folderName = "pop"),
            fakeTrack("3", "T3", artist = "Charlie", album = "Y", durationMs = 3000, folderPath = "/m/rock", folderName = "rock")
        )
        val albums = MusicRepository.aggregateAlbums(tracks)
        assertEquals(2, albums.size)
        val albumX = albums.first { it.name == "X" }
        assertEquals(2, albumX.trackCount)
        assertEquals(3000L, albumX.totalDurationMs)

        val artists = MusicRepository.aggregateArtists(tracks)
        assertEquals(3, artists.size)
        assertEquals(2, artists.first { it.name == "Alice" }.trackCount)

        val folders = MusicRepository.aggregateFolders(tracks, setOf("/m/rock"))
        assertEquals(2, folders.size)
        assertFalse(folders.first { it.name == "pop" }.isHidden)
        assertTrue(folders.first { it.name == "rock" }.isHidden)
    }

    @Test
    fun appSettings_defaultsAndEnumParsing() {
        val d = AppSettings()
        assertEquals(ThemeMode.AUTO, d.themeMode)
        assertEquals(CodecMode.AUTO, d.codecMode)
        assertEquals(LyricWeight.EXTRA_BOLD, d.lyricWeight)
        assertTrue(d.lyricFuriganaEnabled)
        assertTrue(d.excludeUnderOneMinute)
        assertEquals(ThemeMode.DARK, ThemeMode.fromStored("dark"))
        assertEquals(CodecMode.FFMPEG, CodecMode.fromStored("ffmpeg"))
        assertEquals(CodecMode.SYSTEM, CodecMode.fromStored("system"))
        assertEquals(FluidQuality.LOW, FluidQuality.fromStored("low"))
        assertEquals(FluidQuality.LOW, FluidQuality.fromStored("PERFORMANCE"))
        assertEquals(FluidQuality.BALANCED, FluidQuality.fromStored("balanced"))
        assertEquals(FluidQuality.HIGH, FluidQuality.fromStored("high"))
        assertEquals(FluidQuality.NATIVE, FluidQuality.fromStored("native"))
        assertEquals(9, LyricWeight.entries.size)
        assertEquals(LyricWeight.SEMI_BOLD, LyricWeight.fromStored("SemiBold"))
        assertEquals(LyricWeight.EXTRA_LIGHT, LyricWeight.fromStored("extra_light"))
        assertEquals(LyricWeight.THIN, LyricWeight.fromStored("thin"))
        assertEquals(LyricWeight.EXTRA_BOLD, LyricWeight.fromStored("invalid"))
        assertEquals(SongSortOrder.TITLE, SongSortOrder.fromStored("invalid"))
    }
}

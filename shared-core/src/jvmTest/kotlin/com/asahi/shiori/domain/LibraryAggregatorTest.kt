package com.asahi.shiori.domain

import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.domain.model.TrackArtists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryAggregatorTest {

    private val sampleTracks = listOf(
        MediaTrack(
            id = "1",
            uri = "file:///music/kon/dont_say_lazy.flac",
            title = "Don't say \"lazy\"",
            artist = "桜高軽音部",
            album = "K-ON! Music History's Box",
            trackNumber = 2,
            durationMs = 264_000L,
            folderPath = "/music/kon",
            folderName = "kon",
            dateModifiedSec = 200L
        ),
        MediaTrack(
            id = "2",
            uri = "file:///music/kon/cagayake_girls.flac",
            title = "Cagayake! GIRLS",
            artist = "桜高軽音部",
            album = "K-ON! Music History's Box",
            trackNumber = 1,
            durationMs = 250_000L,
            folderPath = "/music/kon",
            folderName = "kon",
            dateModifiedSec = 100L
        ),
        MediaTrack(
            id = "3",
            uri = "file:///music/yoasobi/yoru.flac",
            title = "夜に駆ける",
            artist = "YOASOBI / Ayase",
            album = "THE BOOK",
            trackNumber = 1,
            durationMs = 261_000L,
            folderPath = "/music/yoasobi",
            folderName = "yoasobi",
            dateModifiedSec = 300L
        )
    )

    @Test
    fun aggregateAlbumsAndArtistsGroupsCleanly() {
        val albums = LibraryAggregator.aggregateAlbums(sampleTracks)
        assertEquals(2, albums.size)
        val kon = albums.first { it.name == "K-ON! Music History's Box" }
        assertEquals(2, kon.trackCount)
        assertEquals(514_000L, kon.totalDurationMs)

        val artists = LibraryAggregator.aggregateArtists(sampleTracks)
        assertEquals(setOf("桜高軽音部", "YOASOBI", "Ayase"), artists.map { it.name }.toSet())
    }

    @Test
    fun sortAndSearchMatchExpectedOrder() {
        val byDurationDesc = LibraryAggregator.sortTracks(sampleTracks, SongSortOrder.DURATION, descending = true)
        assertEquals("1", byDurationDesc.first().id)

        val byAlbumTracks = LibraryAggregator.tracksForAlbum(sampleTracks, "K-ON! Music History's Box")
        assertEquals(listOf("2", "1"), byAlbumTracks.map { it.id })

        val hits = LibraryAggregator.searchTracks(sampleTracks, "yoasobi 駆ける")
        assertEquals(1, hits.size)
        assertEquals("3", hits.first().id)
    }

    @Test
    fun aggregateFoldersRespectsHiddenSetAndArtistSplitting() {
        val folders = LibraryAggregator.aggregateFolders(sampleTracks, hiddenPaths = setOf("/music/kon"))
        assertEquals(2, folders.size)
        assertTrue(folders.first { it.path == "/music/kon" }.isHidden)
        assertEquals(listOf("A", "B"), TrackArtists.splitArtists("A / B"))
    }
}

package com.asahi.shiori.ui.components

import androidx.compose.ui.unit.dp
import com.asahi.shiori.ui.home.HomeRecommendations
import com.asahi.shiori.ui.theme.ShioriMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShioriMotionAndScrubberTest {

    @Test
    fun scrubberMathClampsFractionsAndPositions() {
        assertEquals(0f, ScrubberMath.fractionForOffset(-50f, 200f), 0.0001f)
        assertEquals(0.5f, ScrubberMath.fractionForOffset(100f, 200f), 0.0001f)
        assertEquals(1f, ScrubberMath.fractionForOffset(250f, 200f), 0.0001f)
        assertEquals(0f, ScrubberMath.fractionForOffset(10f, 0f), 0.0001f)

        assertEquals(0L, ScrubberMath.positionMsForFraction(-0.2f, 180_000L))
        assertEquals(90_000L, ScrubberMath.positionMsForFraction(0.5f, 180_000L))
        assertEquals(180_000L, ScrubberMath.positionMsForFraction(1.4f, 180_000L))
        assertEquals(0L, ScrubberMath.positionMsForFraction(0.5f, 0L))
    }

    @Test
    fun shioriMotionLayer1ScaleAndCornerInterpolateSmoothly() {
        assertEquals(1f, ShioriMotion.layer1ScaleFor(0f), 0.0001f)
        assertEquals(ShioriMotion.LAYER1_MIN_SCALE, ShioriMotion.layer1ScaleFor(1f), 0.0001f)
        assertTrue(ShioriMotion.layer1ScaleFor(0.5f) in ShioriMotion.LAYER1_MIN_SCALE..1f)

        assertEquals(0.dp, ShioriMotion.layer1CornerFor(0f))
        assertEquals(ShioriMotion.LAYER1_EXPANDED_CORNER_DP, ShioriMotion.layer1CornerFor(1f))
    }

    @Test
    fun homeRecommendationsPrefersAlbumDiversityAndRefreshVariety() {
        val tracks = (1..12).map { idx ->
            com.asahi.shiori.domain.model.MediaTrack(
                id = "t$idx",
                uri = "file:///t$idx.flac",
                title = "Track $idx",
                artist = "Artist ${(idx - 1) / 3}",
                album = "Album ${(idx - 1) / 2}"
            )
        }
        val firstPick = HomeRecommendations.pick(tracks, seed = 0, limit = 6)
        assertEquals(6, firstPick.size)
        assertEquals(6, firstPick.map { it.album }.toSet().size)

        val secondPick = HomeRecommendations.pick(tracks, seed = 1, limit = 6)
        assertEquals(6, secondPick.size)
        assertTrue(firstPick.map { it.uri } != secondPick.map { it.uri })
    }
}

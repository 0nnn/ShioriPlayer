package com.asahi.shiori.ui.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun calculateAdaptiveImageLayout_preservesMinSizeAndFillsAvailableWidth() {
        val phoneLayout = calculateAdaptiveImageLayout(
            containerWidth = 390.dp,
            startPadding = 18.dp,
            endPadding = 18.dp,
            minImageSize = 148.dp,
            spacing = 14.dp
        )
        assertEquals(2, phoneLayout.itemCount)
        assertTrue(phoneLayout.itemSize >= 148.dp)
        // 2 * itemSize + spacing == 354dp
        assertEquals(354f, phoneLayout.itemSize.value * 2 + 14f, 0.05f)

        val tabletLayout = calculateAdaptiveImageLayout(
            containerWidth = 900.dp,
            startPadding = 20.dp,
            endPadding = 20.dp,
            minImageSize = 148.dp,
            spacing = 16.dp
        )
        assertEquals(5, tabletLayout.itemCount)
        assertTrue(tabletLayout.itemSize >= 148.dp)
        assertEquals(860f, tabletLayout.itemSize.value * 5 + 16f * 4, 0.05f)
    }

    @Test
    fun windowMetrics_distinguishesPhoneLandscapeAndTabletModes() {
        val phonePortrait = ShioriWindowMetrics(widthDp = 412.dp, heightDp = 915.dp)
        assertFalse(phonePortrait.useNavigationRail)
        assertFalse(phonePortrait.useTabletSidebar)
        assertFalse(phonePortrait.useTwoPaneSettings)

        val phoneLandscape = ShioriWindowMetrics(widthDp = 860.dp, heightDp = 390.dp)
        assertTrue(phoneLandscape.useCompactRail)
        assertFalse(phoneLandscape.useTabletSidebar)
        assertTrue(phoneLandscape.useTwoPaneNowPlaying)

        val tabletLandscape = ShioriWindowMetrics(widthDp = 1180.dp, heightDp = 760.dp)
        assertTrue(tabletLandscape.isTablet)
        assertTrue(tabletLandscape.useTabletSidebar)
        assertFalse(tabletLandscape.useCompactRail)
        assertTrue(tabletLandscape.useTwoPaneSettings)
    }

    @Test
    fun computeAdaptiveSidebarWidth_clampsGracefullyInPortraitAndLandscape() {
        val portrait = computeAdaptiveSidebarWidth(widthDp = 768.dp, heightDp = 1024.dp)
        val landscape = computeAdaptiveSidebarWidth(widthDp = 1280.dp, heightDp = 800.dp)
        assertTrue(portrait in 212.dp..244.dp)
        assertTrue(landscape in 212.dp..264.dp)
    }
}

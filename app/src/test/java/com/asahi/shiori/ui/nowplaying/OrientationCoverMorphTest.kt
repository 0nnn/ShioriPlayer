package com.asahi.shiori.ui.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrientationCoverMorphTest {

    @Test
    fun portraitToLandscapeCcw90_mapsTopCenterCoverToLeftCenterAndMinus90Deg() {
        val portraitCover = CoverBoundsPx(left = 90f, top = 260f, right = 990f, bottom = 1160f)
        val mapped = mapCoverRectAcrossRotation(
            sourceRect = portraitCover,
            sourceViewportWidth = 1080f,
            sourceViewportHeight = 2400f,
            targetViewportWidth = 2400f,
            targetViewportHeight = 1080f,
            oldRotation = 0,
            newRotation = 1
        )
        assertEquals(710f, mapped.centerX, 0.01f)
        assertEquals(540f, mapped.centerY, 0.01f)
        assertEquals(900f, mapped.width, 0.01f)
        assertEquals(900f, mapped.height, 0.01f)
        assertEquals(-90f, mapped.rotationZ, 0.01f)
    }

    @Test
    fun portraitToLandscapeCw270_mapsTopCenterCoverToRightCenterAndPlus90Deg() {
        val portraitCover = CoverBoundsPx(left = 90f, top = 260f, right = 990f, bottom = 1160f)
        val mapped = mapCoverRectAcrossRotation(
            sourceRect = portraitCover,
            sourceViewportWidth = 1080f,
            sourceViewportHeight = 2400f,
            targetViewportWidth = 2400f,
            targetViewportHeight = 1080f,
            oldRotation = 0,
            newRotation = 3
        )
        assertEquals(1690f, mapped.centerX, 0.01f)
        assertEquals(540f, mapped.centerY, 0.01f)
        assertEquals(90f, mapped.rotationZ, 0.01f)
    }

    @Test
    fun roundTrip90And270_restoresOriginalPhysicalCenter() {
        val original = CoverBoundsPx(left = 120f, top = 300f, right = 720f, bottom = 900f)

        val to90 = mapCoverRectAcrossRotation(original, 1080f, 2400f, 2400f, 1080f, 0, 1)
        val rect90 = CoverBoundsPx(
            to90.centerX - to90.width / 2f,
            to90.centerY - to90.height / 2f,
            to90.centerX + to90.width / 2f,
            to90.centerY + to90.height / 2f
        )
        val back0From90 = mapCoverRectAcrossRotation(rect90, 2400f, 1080f, 1080f, 2400f, 1, 0)
        assertEquals(original.centerX, back0From90.centerX, 0.01f)
        assertEquals(original.centerY, back0From90.centerY, 0.01f)
        assertEquals(90f, back0From90.rotationZ, 0.01f)

        val to270 = mapCoverRectAcrossRotation(original, 1080f, 2400f, 2400f, 1080f, 0, 3)
        val rect270 = CoverBoundsPx(
            to270.centerX - to270.width / 2f,
            to270.centerY - to270.height / 2f,
            to270.centerX + to270.width / 2f,
            to270.centerY + to270.height / 2f
        )
        val back0From270 = mapCoverRectAcrossRotation(rect270, 2400f, 1080f, 1080f, 2400f, 3, 0)
        assertEquals(original.centerX, back0From270.centerX, 0.01f)
        assertEquals(original.centerY, back0From270.centerY, 0.01f)
        assertEquals(-90f, back0From270.rotationZ, 0.01f)
    }

    @Test
    fun midFlightReversal_combinesRemainingRotationOffsetSmoothly() {
        val midAir = CoverBoundsPx(left = 200f, top = 200f, right = 800f, bottom = 800f)
        val reversed = mapCoverRectAcrossRotation(
            sourceRect = midAir,
            sourceViewportWidth = 2400f,
            sourceViewportHeight = 1080f,
            targetViewportWidth = 1080f,
            targetViewportHeight = 2400f,
            oldRotation = 1,
            newRotation = 0,
            initialRotationOffset = -45f
        )
        assertEquals(45f, reversed.rotationZ, 0.01f)
    }

    @Test
    fun zeroDeltaResize_preservesNormalizedPositionAndZeroRotation() {
        val rect = CoverBoundsPx(left = 100f, top = 200f, right = 500f, bottom = 600f)
        val mapped = mapCoverRectAcrossRotation(rect, 1000f, 2000f, 2000f, 1000f, 0, 0)
        assertEquals(600f, mapped.centerX, 0.01f)
        assertEquals(200f, mapped.centerY, 0.01f)
        assertEquals(0f, mapped.rotationZ, 0.01f)
    }

    @Test
    fun progressBar_portraitBottomToLandscapeRightCcw90_staysVerticalWithout180Flip() {
        val portraitBar = CoverBoundsPx(left = 90f, top = 1900f, right = 990f, bottom = 1920f)
        val mapped = mapProgressBarAcrossRotation(
            sourceRect = portraitBar,
            sourceDirDeg = 0f,
            sourceViewportWidth = 1080f,
            sourceViewportHeight = 2400f,
            targetViewportWidth = 2400f,
            targetViewportHeight = 1080f,
            oldRotation = 0,
            newRotation = 1
        )
        assertEquals(1910f, mapped.centerX, 0.01f)
        assertEquals(540f, mapped.centerY, 0.01f)
        assertEquals(900f, mapped.length, 0.01f)
        assertEquals(20f, mapped.thickness, 0.01f)
        val (axisDelta, reversed) = resolveCapsuleAxisTransition(mapped.startDirDeg, targetDirDeg = 90f)
        assertEquals(0f, axisDelta, 0.01f)
        assertTrue(reversed)
    }

    @Test
    fun progressBar_portraitBottomToLandscapeCw270_keepsSameFillDirectionWithoutSpin() {
        val portraitBar = CoverBoundsPx(left = 90f, top = 1900f, right = 990f, bottom = 1920f)
        val mapped = mapProgressBarAcrossRotation(
            sourceRect = portraitBar,
            sourceDirDeg = 0f,
            sourceViewportWidth = 1080f,
            sourceViewportHeight = 2400f,
            targetViewportWidth = 2400f,
            targetViewportHeight = 1080f,
            oldRotation = 0,
            newRotation = 3
        )
        assertEquals(490f, mapped.centerX, 0.01f)
        val (axisDelta, reversed) = resolveCapsuleAxisTransition(mapped.startDirDeg, targetDirDeg = 90f)
        assertEquals(0f, axisDelta, 0.01f)
        assertFalse(reversed)
    }

    @Test
    fun progressBar_portraitToClassicLandscapeHorizontal_rotates90InSyncWithCover() {
        val portraitBar = CoverBoundsPx(left = 90f, top = 1900f, right = 990f, bottom = 1920f)
        val mapped = mapProgressBarAcrossRotation(
            sourceRect = portraitBar,
            sourceDirDeg = 0f,
            sourceViewportWidth = 1080f,
            sourceViewportHeight = 2400f,
            targetViewportWidth = 2400f,
            targetViewportHeight = 1080f,
            oldRotation = 0,
            newRotation = 1
        )
        val (axisDelta, reversed) = resolveCapsuleAxisTransition(mapped.startDirDeg, targetDirDeg = 0f)
        assertEquals(-90f, axisDelta, 0.01f)
        assertFalse(reversed)
    }
}

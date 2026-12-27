package com.asahi.shiori.ui.components

import org.junit.Assert.assertTrue
import org.junit.Test

class ShioriIconsTest {

    @Test
    fun allInlinedIconsParseWithoutError() {
        val allIcons = listOf(
            ShioriIcons.LibraryMusic,
            ShioriIcons.PlaylistPlay,
            ShioriIcons.ViewSidebar,
            ShioriIcons.Album,
            ShioriIcons.ExpandMore,
            ShioriIcons.History,
            ShioriIcons.MusicNote,
            ShioriIcons.DeleteOutline,
            ShioriIcons.MoreHoriz,
            ShioriIcons.AutoAwesome,
            ShioriIcons.Mic,
            ShioriIcons.Translate,
            ShioriIcons.PlaylistAdd,
            ShioriIcons.Image,
            ShioriIcons.Timer,
            ShioriIcons.ContentCopy,
            ShioriIcons.Visibility,
            ShioriIcons.VisibilityOff
        )
        for (icon in allIcons) {
            assertTrue("${icon.name} should contain vector nodes", icon.root.size > 0)
        }
    }
}

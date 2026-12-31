package com.asahi.shiori.ui.shell

import androidx.compose.ui.unit.dp
import com.asahi.shiori.ui.theme.ShioriWindowMetrics
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkspaceNavigationTest {
    @Test
    fun minimumWindowKeepsNavigationAcrossScaleReset() {
        val scaled = ShioriWindowMetrics(672.dp / 1.25f, 504.dp / 1.25f)
        assertEquals(WorkspaceNavigation.MENU, scaled.workspaceNavigation())
        assertEquals(WorkspaceNavigation.SHORT_RAIL, ShioriWindowMetrics(672.dp, 504.dp).workspaceNavigation())
    }

    @Test
    fun navigationFitsAvailableWidthAndPlayerClearance() {
        fun check(width: Int, height: Int, expected: WorkspaceNavigation) {
            assertEquals("${width}x$height", expected, ShioriWindowMetrics(width.dp, height.dp).workspaceNavigation())
        }

        for (width in listOf(420, 559, 560, 561, 599)) check(width, 504, WorkspaceNavigation.MENU)
        for (width in listOf(600, 601, 840)) {
            check(width, 383, WorkspaceNavigation.MENU)
            check(width, 384, WorkspaceNavigation.SHORT_RAIL)
            check(width, 569, WorkspaceNavigation.SHORT_RAIL)
            check(width, 570, WorkspaceNavigation.RAIL)
        }
        check(699, 600, WorkspaceNavigation.RAIL)
        check(700, 599, WorkspaceNavigation.RAIL)
        check(700, 600, WorkspaceNavigation.SIDEBAR)
    }
}

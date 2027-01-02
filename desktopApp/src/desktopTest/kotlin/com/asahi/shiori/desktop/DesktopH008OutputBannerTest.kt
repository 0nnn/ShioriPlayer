package com.asahi.shiori.desktop

import com.asahi.shiori.desktop.audio.DesktopOutputNotice
import com.asahi.shiori.desktop.audio.DesktopOutputNoticeKind
import com.asahi.shiori.ui.strings.ShioriLanguage
import com.asahi.shiori.ui.strings.resolveShioriStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * H008 desktop assembly tests verifying 4-locale banner formatting for output disconnect/failure
 * notices (shown even when the output picker popover is closed) and fallback to generic lastError.
 */
class DesktopH008OutputBannerTest {

    @Test
    fun formatsDisconnectGoneAndSwitchFailureNoticesAcrossAllFourLocales() {
        for (lang in listOf(ShioriLanguage.ZH_CN, ShioriLanguage.ZH_TW, ShioriLanguage.JA, ShioriLanguage.EN)) {
            val s = resolveShioriStrings(lang)

            val namedDisconnect = formatDesktopOutputBanner(
                notice = DesktopOutputNotice(
                    kind = DesktopOutputNoticeKind.DEVICE_DISCONNECTED,
                    deviceId = "desktop-out-1",
                    deviceName = "USB Audio DAC"
                ),
                lastError = "raw fallback",
                strings = s
            )
            assertEquals(s.outputDisconnectedNamedFormat("USB Audio DAC"), namedDisconnect)
            assertTrue(namedDisconnect!!.contains("USB Audio DAC"))

            val unnamedDisconnect = formatDesktopOutputBanner(
                notice = DesktopOutputNotice(
                    kind = DesktopOutputNoticeKind.DEVICE_DISCONNECTED,
                    deviceId = "desktop-out-1",
                    deviceName = null
                ),
                lastError = "raw fallback",
                strings = s
            )
            assertEquals(s.outputDisconnectedUnknown, unnamedDisconnect)

            val gone = formatDesktopOutputBanner(
                notice = DesktopOutputNotice(kind = DesktopOutputNoticeKind.DEVICE_GONE, deviceId = "missing"),
                lastError = "raw fallback",
                strings = s
            )
            assertEquals(s.outputDeviceGone, gone)

            val switchFailNamed = formatDesktopOutputBanner(
                notice = DesktopOutputNotice(
                    kind = DesktopOutputNoticeKind.SWITCH_FAILED,
                    deviceId = "desktop-out-2",
                    deviceName = "Studio Monitor"
                ),
                lastError = "raw fallback",
                strings = s
            )
            assertEquals(s.outputSwitchFailedNamedFormat("Studio Monitor"), switchFailNamed)

            val outputFailDetail = formatDesktopOutputBanner(
                notice = DesktopOutputNotice(
                    kind = DesktopOutputNoticeKind.OUTPUT_FAILED,
                    detail = "Line unavailable"
                ),
                lastError = "raw fallback",
                strings = s
            )
            assertEquals("Line unavailable", outputFailDetail)

            // Fallback to generic lastError when no structured outputNotice is present
            assertEquals("Decode failed", formatDesktopOutputBanner(null, "Decode failed", s))
            assertNull(formatDesktopOutputBanner(null, null, s))
        }
    }
}

package com.asahi.shiori.ui.nowplaying

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class ImmersiveStatusOverlayTest {

    @Test
    fun formatAmbientClock_formats24HourAnd12Hour() {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(2026, Calendar.DECEMBER, 21, 14, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }
        assertEquals("14:05", formatAmbientClock(cal.timeInMillis, is24Hour = true, locale = Locale.US))
        assertEquals("2:05", formatAmbientClock(cal.timeInMillis, is24Hour = false, locale = Locale.US))
    }

    @Test
    fun parseBatteryStatus_handlesNormalChargingFullAndInvalid() {
        val (normalPct, normalCharging) = parseBatteryStatus(
            level = 73,
            scale = 100,
            status = BatteryManager.BATTERY_STATUS_DISCHARGING,
            plugged = 0
        )
        assertEquals(73, normalPct)
        assertFalse(normalCharging)

        val (chgPct, chg) = parseBatteryStatus(
            level = 42,
            scale = 100,
            status = BatteryManager.BATTERY_STATUS_CHARGING,
            plugged = BatteryManager.BATTERY_PLUGGED_USB
        )
        assertEquals(42, chgPct)
        assertTrue(chg)

        val (fullPlugPct, fullPlug) = parseBatteryStatus(
            level = 100,
            scale = 100,
            status = BatteryManager.BATTERY_STATUS_FULL,
            plugged = BatteryManager.BATTERY_PLUGGED_AC
        )
        assertEquals(100, fullPlugPct)
        assertTrue(fullPlug)

        val (fullUnplugPct, fullUnplug) = parseBatteryStatus(
            level = 100,
            scale = 100,
            status = BatteryManager.BATTERY_STATUS_FULL,
            plugged = 0
        )
        assertEquals(100, fullUnplugPct)
        assertFalse(fullUnplug)

        val (invalidPct, invalidChg) = parseBatteryStatus(
            level = -1,
            scale = 0,
            status = BatteryManager.BATTERY_STATUS_UNKNOWN,
            plugged = 0
        )
        assertEquals(-1, invalidPct)
        assertFalse(invalidChg)
    }
}

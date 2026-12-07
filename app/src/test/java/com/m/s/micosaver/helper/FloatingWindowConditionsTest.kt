package com.m.s.micosaver.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingWindowConditionsTest {
    @Test
    fun closePercentageUsesAllOneHundredOutcomes() {
        assertEquals(100, (0..99).count { shouldCloseFloatingWindow(100, it) })
        assertEquals(50, (0..99).count { shouldCloseFloatingWindow(50, it) })
        assertEquals(0, (0..99).count { shouldCloseFloatingWindow(0, it) })
    }

    @Test
    fun defaultHomeWaitsFiveMinutesAndUnlockHasNoCooldown() {
        val home = NoticeIntervalConfig(defaultIntervalSeconds = 300)
        val unlock = NoticeIntervalConfig(defaultIntervalSeconds = 0)
        assertFalse(isFloatingWindowIntervalAllowed(home, 1000, 1_000, 300_999))
        assertTrue(isFloatingWindowIntervalAllowed(home, 1000, 1_000, 301_000))
        assertTrue(isFloatingWindowIntervalAllowed(unlock, 1000, 1_000, 1_001))
    }

    @Test
    fun installationWindowAndIntervalRangeIncludeTheirEndPoints() {
        val config = NoticeIntervalConfig(
            installTimeSeconds = 10,
            installEndTimeSeconds = 30,
            defaultIntervalSeconds = 300,
            installRange = NoticeInstallRange(15, 20, 5),
        )
        assertFalse(isFloatingWindowIntervalAllowed(config, 9, 0, 10_000))
        assertTrue(isFloatingWindowIntervalAllowed(config, 30, 0, 10_000))
        assertFalse(isFloatingWindowIntervalAllowed(config, 31, 0, 10_000))
        assertTrue(isFloatingWindowIntervalAllowed(config, 20, 1_000, 6_000))
        assertFalse(isFloatingWindowIntervalAllowed(config, 21, 1_000, 6_000))
    }
}

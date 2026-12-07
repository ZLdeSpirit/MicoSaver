package com.m.s.micosaver.helper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashAdNotificationGateTest {
    @Test
    fun disabledIntervalAllowsEvenWhenAnAdIsNewerThanTheTrigger() {
        assertTrue(isSplashAdIntervalAllowed(triggeredAt = 10_000L, lastAdEventAt = 11_000L, intervalMinutes = 0L))
    }

    @Test
    fun noSuccessfulSplashAdAllowsNotification() {
        assertTrue(isSplashAdIntervalAllowed(triggeredAt = 10_000L, lastAdEventAt = 0L, intervalMinutes = 1L))
    }

    @Test
    fun oneMinuteMustBeStrictlyExceeded() {
        val shownAt = 100_000L
        assertFalse(isSplashAdIntervalAllowed(159_999L, shownAt, 1L))
        assertFalse(isSplashAdIntervalAllowed(160_000L, shownAt, 1L))
        assertTrue(isSplashAdIntervalAllowed(160_001L, shownAt, 1L))
    }

    @Test
    fun clickOrCloseAfterInitialCheckReevaluatesTheOriginalTrigger() {
        val triggeredAt = 165_000L
        assertTrue(isSplashAdIntervalAllowed(triggeredAt, lastAdEventAt = 100_000L, intervalMinutes = 1L))
        assertFalse(isSplashAdIntervalAllowed(triggeredAt, lastAdEventAt = 120_000L, intervalMinutes = 1L))
        assertFalse(isSplashAdIntervalAllowed(triggeredAt, lastAdEventAt = 170_000L, intervalMinutes = 1L))
        assertTrue(isSplashAdIntervalAllowed(triggeredAt = 230_001L, lastAdEventAt = 170_000L, intervalMinutes = 1L))
    }

    @Test
    fun largeRemoteValueCannotOverflowAndAllowNotification() {
        assertFalse(isSplashAdIntervalAllowed(triggeredAt = 180_000L, lastAdEventAt = 100_000L, intervalMinutes = Long.MAX_VALUE))
    }
}

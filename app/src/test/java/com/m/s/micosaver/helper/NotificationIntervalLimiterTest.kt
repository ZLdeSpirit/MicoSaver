package com.m.s.micosaver.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationIntervalLimiterTest {
    @Test
    fun missingSceneUsesDefaultInterval() {
        assertEquals(
            300L,
            resolveNoticeIntervalConfig(
                mapOf(NotificationIntervalLimiter.FCM_PUSH to NoticeIntervalConfig(defaultIntervalSeconds = 10L)),
                SceneNotificationManager.Scene.FCM_PERMANENT.logName,
            ).defaultIntervalSeconds,
        )
    }

    @Test
    fun eachSceneUsesItsOwnInterval() {
        val permanentScene = SceneNotificationManager.Scene.FCM_PERMANENT.logName
        val pushScene = NotificationIntervalLimiter.FCM_PUSH
        val config = mapOf(
            pushScene to NoticeIntervalConfig(defaultIntervalSeconds = 10L),
            "fcm_permanent" to NoticeIntervalConfig(defaultIntervalSeconds = 20L),
        )

        assertEquals(10L, resolveNoticeIntervalConfig(config, pushScene).defaultIntervalSeconds)
        assertEquals(20L, resolveNoticeIntervalConfig(config, permanentScene).defaultIntervalSeconds)
    }

    @Test
    fun installTimeMustBeStrictlyExceeded() {
        val config = NoticeIntervalConfig(installTimeSeconds = 120L)

        assertFalse(isNoticeInstallTimeAllowed(config, 120L))
        assertTrue(isNoticeInstallTimeAllowed(config, 121L))
        assertTrue(isNoticeInstallTimeAllowed(NoticeIntervalConfig(), 0L))
    }

    @Test
    fun installEndTimeIsInclusiveAndBlocksOnRecheckAfterExpiry() {
        val config = NoticeIntervalConfig(installEndTimeSeconds = 86_400L)

        assertTrue(isNoticeInstallEndTimeAllowed(config, 86_399L))
        assertTrue(isNoticeInstallEndTimeAllowed(config, 86_400L))
        assertFalse(isNoticeInstallEndTimeAllowed(config, 86_401L))
    }

    @Test
    fun missingOrZeroInstallEndTimeDoesNotLimitTheScene() {
        val configured = mapOf(
            "home" to NoticeIntervalConfig(installEndTimeSeconds = 86_400L),
            "fcm_push" to NoticeIntervalConfig(installEndTimeSeconds = 0L),
        )

        assertFalse(isNoticeInstallEndTimeAllowed(resolveNoticeIntervalConfig(configured, "home"), 86_401L))
        assertTrue(isNoticeInstallEndTimeAllowed(resolveNoticeIntervalConfig(configured, "fcm_push"), 86_401L))
        assertTrue(isNoticeInstallEndTimeAllowed(resolveNoticeIntervalConfig(configured, "unlock"), 86_401L))
    }

    @Test
    fun rangeIncludesStartExcludesEndAndTakesPriority() {
        val config = NoticeIntervalConfig(
            defaultIntervalSeconds = 300L,
            installRange = NoticeInstallRange(240L, 480L, 600L),
            installOther = NoticeInstallOther(300L, 400L),
        )

        assertEquals(300L, resolveNoticeIntervalSeconds(config, 239L))
        assertEquals(600L, resolveNoticeIntervalSeconds(config, 240L))
        assertEquals(600L, resolveNoticeIntervalSeconds(config, 400L))
        assertEquals(400L, resolveNoticeIntervalSeconds(config, 480L))
    }

    @Test
    fun installOtherRequiresTimeToBeStrictlyExceeded() {
        val config = NoticeIntervalConfig(
            defaultIntervalSeconds = 300L,
            installOther = NoticeInstallOther(800L, 400L),
        )

        assertEquals(300L, resolveNoticeIntervalSeconds(config, 800L))
        assertEquals(400L, resolveNoticeIntervalSeconds(config, 801L))
    }

    @Test
    fun nonPositiveIntervalIsUnlimited() {
        assertTrue(isNoticeIntervalAllowed(1_000L, 1_001L, 0L))
        assertTrue(isNoticeIntervalAllowed(1_000L, 1_001L, -1L))
    }

    @Test
    fun intervalAllowsAtBoundary() {
        assertFalse(isNoticeIntervalAllowed(1_000L, 300_999L, 300L))
        assertTrue(isNoticeIntervalAllowed(1_000L, 301_000L, 300L))
    }
}

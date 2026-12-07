package com.m.s.micosaver.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FcmNotificationConditionsTest {
    @Test
    fun permanentRecommendationRequiresPurchaseBackgroundAndInterval() {
        assertTrue(shouldSendPermanentRecommendation(true, false, true))
        assertFalse(shouldSendPermanentRecommendation(false, false, true))
        assertFalse(shouldSendPermanentRecommendation(true, true, true))
        assertFalse(shouldSendPermanentRecommendation(true, false, false))
    }

    @Test
    fun directFcmGateWaitsForAllConcurrentMessages() {
        val gate = DirectFcmGate()

        assertFalse(gate.isActive)
        assertTrue(gate.begin() == 1)
        assertTrue(gate.begin() == 2)
        assertTrue(gate.isActive)
        assertEquals(1 to null, gate.finish("fcm_video_complete"))
        assertTrue(gate.isActive)
        assertEquals(0 to "fcm_video_complete", gate.finish(null))
        assertFalse(gate.isActive)
    }

    @Test
    fun standaloneRecommendationDoesNotEnqueuePolling() {
        val gate = DirectFcmGate()

        gate.begin()
        assertEquals(0 to null, gate.finish(null))
        assertFalse(gate.isActive)
    }

    @Test
    fun minuteTickGateRunsOnlyOncePerMinute() {
        val gate = MinuteTickGate()

        assertTrue(gate.shouldRun(60_000L))
        assertFalse(gate.shouldRun(61_000L))
        assertFalse(gate.shouldRun(119_999L))
        assertTrue(gate.shouldRun(120_000L))
    }
}

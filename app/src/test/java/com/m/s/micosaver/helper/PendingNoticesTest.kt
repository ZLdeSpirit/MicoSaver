package com.m.s.micosaver.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingNoticesTest {
    @Test
    fun distinctScenesKeepArrivalOrder() {
        val queue = PendingNotices<String>()
        assertFalse(queue.offer("home", "A"))
        assertFalse(queue.offer("unlock", "B"))
        assertFalse(queue.offer("fcm_push", "C"))

        assertEquals("home" to "A", queue.poll())
        assertEquals("unlock" to "B", queue.poll())
        assertEquals("fcm_push" to "C", queue.poll())
        assertNull(queue.poll())
    }

    @Test
    fun replacingWaitingSceneMovesLatestEntryToTail() {
        val queue = PendingNotices<String>()
        queue.offer("fcm_push", "FCM video")
        queue.offer("unlock", "C")
        assertTrue(queue.offer("fcm_push", "latest local poll"))

        assertEquals("unlock" to "C", queue.poll())
        assertEquals("fcm_push" to "latest local poll", queue.poll())
        assertNull(queue.poll())
    }

    @Test
    fun poppedSceneCanBeQueuedAgain() {
        val queue = PendingNotices<String>()
        queue.offer("home", "A")
        queue.offer("unlock", "B")
        assertEquals("home" to "A", queue.poll())
        assertFalse(queue.offer("home", "new A"))

        assertEquals("unlock" to "B", queue.poll())
        assertEquals("home" to "new A", queue.poll())
    }
}

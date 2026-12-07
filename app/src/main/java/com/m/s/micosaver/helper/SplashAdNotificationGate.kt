package com.m.s.micosaver.helper

import android.text.format.DateUtils
import android.util.Log
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.ms

internal object SplashAdNotificationGate {
    private const val TAG = "SplashAdNoticeGate"

    fun record(event: String, occurredAt: Long) {
        ms.data.lastSplashAdEventTime = occurredAt
        Log.i(TAG, "event=$event recordedAt=$occurredAt")
    }

    fun canSend(source: String, triggeredAt: Long): Boolean {
        val intervalMinutes = FirebaseHelper.remoteConfig.getNotificationSplashAdIntervalMinutes()
        if (intervalMinutes <= 0L) return true
        val lastAdEventAt = ms.data.lastSplashAdEventTime
        val allowed = isSplashAdIntervalAllowed(triggeredAt, lastAdEventAt, intervalMinutes)
        if (!allowed) {
            Log.i(TAG, "source=$source sent=false reason=splash_ad_interval " +
                "triggeredAt=$triggeredAt adEventAt=$lastAdEventAt intervalMinutes=$intervalMinutes")
        }
        return allowed
    }
}

internal fun isSplashAdIntervalAllowed(triggeredAt: Long, lastAdEventAt: Long, intervalMinutes: Long): Boolean {
    if (intervalMinutes <= 0L || lastAdEventAt <= 0L) return true
    if (triggeredAt <= lastAdEventAt) return false
    val intervalMillis = intervalMinutes.coerceAtMost(Long.MAX_VALUE / DateUtils.MINUTE_IN_MILLIS) *
        DateUtils.MINUTE_IN_MILLIS
    return triggeredAt - lastAdEventAt > intervalMillis
}

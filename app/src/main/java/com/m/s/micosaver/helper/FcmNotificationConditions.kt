package com.m.s.micosaver.helper

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.m.s.micosaver.ad.AdFrequencyLimiter
import com.m.s.micosaver.channel.AppChannelHelper
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.ms

object FcmNotificationConditions {
    const val TAG = "FcmCondition"

    fun blockedReason(
        trackFcmAnalytics: Boolean = false,
    ): String? {
        if (AdFrequencyLimiter.isLimited()) return blocked("ad_frequency_limited")
        if (!hasValidatedNetwork()) return blocked("network_unavailable")
        if (trackFcmAnalytics && ms.isOpenMsg) FirebaseHelper.logEvent("ms_receive_open")
        if (!AppChannelHelper.isPro) return blocked("non_purchase_user")
        if (trackFcmAnalytics) FirebaseHelper.logEvent("ms_receive_pro")
        if (LifecycleHelper.isForeground) return blocked("app_foreground")
        if (trackFcmAnalytics) FirebaseHelper.logEvent("ms_receive_background")
        if (!NotificationIntervalLimiter.canSend(NotificationIntervalLimiter.FCM_PUSH)) {
            return blocked("notice_interval")
        }
        return null
    }

    private fun blocked(reason: String): String {
        Log.i(TAG, "allowed=false reason=$reason")
        return reason
    }

    private fun hasValidatedNetwork(): Boolean {
        val manager = ms.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = manager.activeNetwork?.let(manager::getNetworkCapabilities)
        return capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

internal fun shouldSendPermanentRecommendation(
    isPurchaseUser: Boolean,
    isForeground: Boolean,
    intervalAllowed: Boolean,
): Boolean = isPurchaseUser && !isForeground && intervalAllowed

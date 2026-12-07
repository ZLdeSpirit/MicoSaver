package com.m.s.micosaver.services

import android.os.Bundle
import android.text.format.DateUtils
import android.util.Base64
import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.m.s.micosaver.channel.AppChannelHelper
import com.m.s.micosaver.ex.scope
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.helper.ConditionalPollingManager
import com.m.s.micosaver.helper.FcmNotificationConditions
import com.m.s.micosaver.helper.LifecycleHelper
import com.m.s.micosaver.helper.NotificationIntervalLimiter
import com.m.s.micosaver.helper.RecommendationNotificationSender
import com.m.s.micosaver.helper.SceneNotificationManager
import com.m.s.micosaver.helper.SplashAdNotificationGate
import com.m.s.micosaver.helper.shouldSendFcmPushRecommendation
import com.m.s.micosaver.ms
import com.m.s.micosaver.utils.Tools
import kotlinx.coroutines.launch
import org.json.JSONArray

class FcmService : FirebaseMessagingService() {
    private val TAG = "FcmService"

    override fun onMessageReceived(message: RemoteMessage) {
        val triggeredAt = System.currentTimeMillis()
        super.onMessageReceived(message)
        val data = message.data
        FirebaseHelper.logEvent("ms_receive_msg")
        ConditionalPollingManager.beginDirectFcmHandling()
        ConditionalPollingManager.start("fcm_message", enqueueImmediate = false)
        FcmMsgHelper.setAppChannel(data)

        val fcmType = data["msg_type"]?.toIntOrNull()
        Log.d(TAG, "onMessageReceived: type=$fcmType")
        when(fcmType){
            0 ->{//视频
                Log.i(TAG, "receive video message")
                FcmMsgHelper.sendMsg(data, triggeredAt) { queued ->
                    ConditionalPollingManager.finishDirectFcmHandling(if (queued) null else "fcm_video_complete")
                }
            }
            1 ->{
                Log.i(TAG, "receive permanent message")
                FirebaseHelper.logEvent("fcm_message_send_permanent_notice")
                Tools.startForegroundService()
                SceneNotificationManager.schedule(SceneNotificationManager.Scene.FCM_PERMANENT, triggeredAt = triggeredAt)
                ConditionalPollingManager.finishDirectFcmHandling(null)
            }
            else -> sendRecommendation(triggeredAt)
        }

    }

    private fun sendRecommendation(triggeredAt: Long) {
        val canSend = shouldSendFcmPushRecommendation(
            isPurchaseUser = AppChannelHelper.isPro,
            isForeground = LifecycleHelper.isForeground,
            intervalAllowed = NotificationIntervalLimiter.canSend(
                NotificationIntervalLimiter.FCM_PUSH,
            ),
        )
        if (!canSend) {
            Log.i(TAG, "recommendation sent=false reason=condition")
            ConditionalPollingManager.finishDirectFcmHandling(null)
            return
        }
        scope.launch {
            try {
                RecommendationNotificationSender.enqueueRecommendation(
                    logType = NotificationIntervalLimiter.FCM_PUSH,
                    intervalScene = NotificationIntervalLimiter.FCM_PUSH,
                    triggeredAt = triggeredAt,
                    finalCheck = {
                        shouldSendFcmPushRecommendation(
                            isPurchaseUser = AppChannelHelper.isPro,
                            isForeground = LifecycleHelper.isForeground,
                            intervalAllowed = NotificationIntervalLimiter.canSend(
                                NotificationIntervalLimiter.FCM_PUSH,
                            ),
                        )
                    },
                )
            } finally {
                ConditionalPollingManager.finishDirectFcmHandling(null)
            }
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "onNewToken: $token")
//        if (token != ms.data.fcmToken) {
//            SendMsgHelper.fcmToken.upload(1)
//        }
    }

    object FcmMsgHelper {
        private const val TAG = "FcmMsgHelper"
        private const val SPLASH_INTERVAL_SOURCE = "fcm_video"

        fun sendMsg(msg: Map<String, String>, triggeredAt: Long, onComplete: (queued: Boolean) -> Unit) {
            val blockedReason = FcmNotificationConditions.blockedReason(
                trackFcmAnalytics = true,
            )
            if (blockedReason != null) {
                Log.i(TAG, "drop video notification: $blockedReason")
                onComplete(false)
                return
            }
            if (!SplashAdNotificationGate.canSend(SPLASH_INTERVAL_SOURCE, triggeredAt)) {
                onComplete(false)
                return
            }

            FirebaseHelper.logEvent("ms_receive_send")
            startSend(msg, triggeredAt, onComplete)
        }

        private fun startSend(msg: Map<String, String>, triggeredAt: Long, onComplete: (Boolean) -> Unit) {
            val videoInfo = msg["video_info"]
            if (videoInfo.isNullOrEmpty()) {
                logEventFail("video_empty")
                onComplete(false)
                return
            }
            scope.launch {
                var queued = false
                try {
                    val array = JSONArray(String(Base64.decode(videoInfo, Base64.NO_WRAP)))
                    if (array.length() <= 0) {
                        logEventFail("video_empty")
                    } else {
                        for (index in 0 until array.length()) {
                            val json = array.getJSONObject(index)
                            val accepted = enqueueVideo(
                                json.getString("or_url"), json.getString("cover"),
                                triggeredAt,
                            )
                            queued = queued || accepted
                        }
                    }
                } catch (e: Exception) {
                    Log.i(TAG, "parse video message failed", e)
                    logEventFail(e.message)
                } finally {
                    onComplete(queued)
                }
            }
        }

        private suspend fun enqueueVideo(
            parseUrl: String,
            coverUrl: String,
            triggeredAt: Long,
        ): Boolean = RecommendationNotificationSender.enqueueVideo(
            parseUrl = parseUrl,
            coverUrl = coverUrl,
            triggeredAt = triggeredAt,
            finalCheck = { FcmNotificationConditions.blockedReason() == null },
            onPostFailed = { logEventFail("notify_failed") },
        )

        private fun logEventFail(msg: String?) {
            FirebaseHelper.logEvent("ms_send_fail", Bundle().apply {
                putString("msg", msg)
            })
        }

        fun setAppChannel(msg: Map<String, String>) {
            val time = msg["ts"]
            if (time.isNullOrEmpty()) return
            try {
                val timeLong = time.toLong() * DateUtils.SECOND_IN_MILLIS
                if (timeLong <= 0) return
                if (ms.data.firstReceiveMsgTime <= 0) {
                    ms.data.firstReceiveMsgTime = timeLong
                } else {
                    checkAppChannelTime(timeLong)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        private fun checkAppChannelTime(time: Long) {
            if (AppChannelHelper.isPro) return
            val maxTime = FirebaseHelper.remoteConfig.channelMaxTime
            if (maxTime <= 0) return
            if (time - ms.data.firstReceiveMsgTime >= maxTime) {
                ms.data.currentProKey = "ms_key_pp"
                FirebaseHelper.setEventPro()
                FirebaseHelper.logEvent("ms_pp_time")
            }
        }
    }
}

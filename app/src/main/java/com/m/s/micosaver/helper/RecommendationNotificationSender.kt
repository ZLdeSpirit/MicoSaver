package com.m.s.micosaver.helper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.util.Log
import androidx.core.graphics.createBitmap
import com.bumptech.glide.Glide
import com.m.s.micosaver.R
import com.m.s.micosaver.db.info.RecommendBean
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.ms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

object RecommendationNotificationSender {
    const val TAG = "RecommendNotice"

    suspend fun enqueueRecommendation(
        logType: String,
        intervalScene: String,
        triggeredAt: Long,
        splashIntervalSource: String = logType,
        finalCheck: () -> Boolean,
    ): Boolean = enqueue(logType, intervalScene, triggeredAt, splashIntervalSource, finalCheck) {
        getRecommendations().randomOrNull()?.let { recommend ->
            NoticeContent(
                recommend.url, recommend.cover,
                recommend.desc.ifBlank { recommend.authorName.ifBlank { ms.getString(R.string.ms_app_name) } },
                ms.getString(R.string.ms_view),
            )
        }
    }

    suspend fun enqueueVideo(
        parseUrl: String,
        coverUrl: String,
        title: String,
        action: String,
        triggeredAt: Long,
        finalCheck: () -> Boolean,
        onPostFailed: () -> Unit,
    ): Boolean = enqueue(
        logType = NotificationIntervalLimiter.FCM_PUSH,
        intervalScene = NotificationIntervalLimiter.FCM_PUSH,
        triggeredAt = triggeredAt,
        splashIntervalSource = "fcm_video",
        finalCheck = finalCheck,
        analyticsType = ParamsHelper.EnterType.PARSE.type,
        onPostFailed = onPostFailed,
    ) {
        NoticeContent(parseUrl, coverUrl, title, action)
    }

    private suspend fun enqueue(
        logType: String,
        intervalScene: String,
        triggeredAt: Long,
        splashIntervalSource: String,
        finalCheck: () -> Boolean,
        analyticsType: String = logType,
        onPostFailed: () -> Unit = {},
        prepare: suspend () -> NoticeContent?,
    ): Boolean {
        val canSend = {
            finalCheck() &&
                (ms.isOpenMsg || MediaNoticeManager.canSendMediaNotice()) &&
                SplashAdNotificationGate.canSend(splashIntervalSource, triggeredAt)
        }
        return RecommendationDeliveryQueue.enqueue(intervalScene, canSend) deliver@{
            val content = prepare()
            if (content == null) {
                Log.i(TAG, "type=$logType sent=false reason=no_recommendation")
                return@deliver
            }
            val image = withContext(Dispatchers.IO) { createCoverBitmap(content.coverUrl) }
            if (!canSend()) {
                Log.i(TAG, "type=$logType sent=false reason=final_condition")
                return@deliver
            }
            val msgId = SendMsgHelper.getMsgId()
            val intent = SendMsgHelper.createMsgIntent(msgId).apply {
                putExtra(ParamsHelper.KEY_ENTER_TYPE, ParamsHelper.EnterType.PARSE.type)
                putExtra(ParamsHelper.KEY_PARSE_URL, content.parseUrl)
            }
            val post = SendMsgHelper.sendRecommendMsg(
                msgId, image, content.title, content.action, intent, logType, triggeredAt, splashIntervalSource,
            )
            Log.i(TAG, "type=$logType sent=${post != null}")
            if (post == null) {
                onPostFailed()
                return@deliver
            }
            try {
                NotificationIntervalLimiter.recordSent(intervalScene)
                FirebaseHelper.logEvent("ms_send_msg_suc", Bundle().apply {
                    putString("type", analyticsType)
                })
            } finally {
                post.cycle?.join()
            }
        }
    }

    private suspend fun getRecommendations(): List<RecommendBean> =
        suspendCancellableCoroutine { continuation ->
            RecommendManager.getPurchaseUserFunList { list ->
                if (continuation.isActive) continuation.resume(list)
            }
        }

    private data class NoticeContent(
        val parseUrl: String,
        val coverUrl: String,
        val title: String,
        val action: String,
    )

    private fun createCoverBitmap(coverUrl: String): Bitmap? {
        if (coverUrl.isBlank()) return null
        return try {
            val drawable = Glide.with(ms).asDrawable().load(coverUrl).submit().get() ?: return null
            if (drawable is BitmapDrawable) {
                drawable.bitmap
            } else {
                createBitmap(
                    drawable.intrinsicWidth.coerceAtLeast(1),
                    drawable.intrinsicHeight.coerceAtLeast(1),
                ).also { bitmap ->
                    val canvas = Canvas(bitmap)
                    drawable.setBounds(0, 0, canvas.width, canvas.height)
                    drawable.draw(canvas)
                }
            }
        } catch (e: Exception) {
            Log.i(TAG, "load recommendation cover failed", e)
            null
        }
    }
}

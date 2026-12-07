package com.m.s.micosaver.helper

import android.util.Log
import com.m.s.micosaver.ex.scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object RecommendationDeliveryQueue {
    private const val TAG = "RecommendNoticeQueue"
    private val pending = PendingNotices<Request>()
    private var drainJob: Job? = null
    private var waitingForBackgroundAfterClick = false

    suspend fun enqueue(scene: String, canSend: () -> Boolean, deliver: suspend () -> Unit): Boolean =
        withContext(Dispatchers.Main) {
            if (!canSend()) return@withContext false
            val replaced = pending.offer(scene, Request(canSend, deliver))
            Log.i(TAG, "scene=$scene queued=true replaced=$replaced")
            drain()
            true
        }

    fun onActiveNoticeClicked() {
        waitingForBackgroundAfterClick = true
    }

    fun onAppBackgrounded() {
        waitingForBackgroundAfterClick = false
        drain()
    }

    private fun drain() {
        if (drainJob?.isActive == true || waitingForBackgroundAfterClick || LifecycleHelper.isForeground) return
        drainJob = scope.launch(Dispatchers.Main, start = CoroutineStart.UNDISPATCHED) {
            while (!waitingForBackgroundAfterClick && !LifecycleHelper.isForeground) {
                val (scene, request) = pending.poll() ?: break
                try {
                    if (request.canSend()) {
                        request.deliver()
                    } else {
                        Log.i(TAG, "scene=$scene dropped=true reason=condition_changed")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "scene=$scene delivery failed", e)
                }
            }
        }
    }

    private data class Request(val canSend: () -> Boolean, val deliver: suspend () -> Unit)
}

internal class PendingNotices<T : Any> {
    private val entries = LinkedHashMap<String, T>()

    fun offer(scene: String, notice: T): Boolean {
        val replaced = entries.remove(scene) != null
        entries[scene] = notice
        return replaced
    }

    fun poll(): Pair<String, T>? {
        val first = entries.entries.firstOrNull() ?: return null
        val item = first.key to first.value
        entries.remove(item.first)
        return item
    }
}

package com.m.s.micosaver.helper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.m.s.micosaver.ad.AdFrequencyLimiter
import com.m.s.micosaver.channel.AppChannelHelper
import com.m.s.micosaver.ex.scope
import com.m.s.micosaver.ms
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object SceneNotificationManager {
    const val TAG = "SceneNotification"

    private const val HOME_DELAY = 3_000L
    private const val BACKGROUND_DELAY = 10_000L
    private const val RECENT_APPS_DELAY = 5_000L
    private const val BACKGROUND_CLASSIFY_DELAY = 1_000L
    private const val SYSTEM_DIALOG_WINDOW = 2_000L

    enum class Scene(val logName: String) {
        HOME("home"),
        BACKGROUND("background"),
        UNLOCK("unlock"),
        USB_CONNECTED("usb_connected"),
        AD_CLICK("ad_click"),
        RECENT_APPS("recent_apps"),
        WIFI_CHANGED("wifi_changed"),
        APP_INSTALLED("app_installed"),
        BOOT("boot"),
        FILE_CHANGED("file_changed"),
        SCREENSHOT("screenshot"),
        POWER_CONNECTED("power_connected"),
        FCM_PERMANENT("fcm_permanent"),
    }

    private val backgroundClassifier = BackgroundSceneClassifier(SYSTEM_DIALOG_WINDOW)
    private val wifiNetworks = mutableSetOf<Network>()
    private var usbConnected: Boolean? = null

    fun init() {
        registerSystemReceiver()
        registerWifiCallback()
        FileChangeMonitor.start()
    }

    fun onAppBackgrounded() {
        val backgroundTime = SystemClock.elapsedRealtime()
        val backgroundTriggeredAt = System.currentTimeMillis()
        scope.launch {
            delay(BACKGROUND_CLASSIFY_DELAY)
            val now = SystemClock.elapsedRealtime()
            val (scene, markedAt) = backgroundClassifier.consume(now)
            val totalDelay = when (scene) {
                Scene.HOME -> HOME_DELAY
                Scene.RECENT_APPS -> RECENT_APPS_DELAY
                else -> BACKGROUND_DELAY
            }
            val startTime = markedAt ?: backgroundTime
            val remainingDelay = (totalDelay - (now - startTime)).coerceAtLeast(0L)
            if (scene == Scene.HOME) FloatingWindowManager.onSceneTriggered(scene, remainingDelay)
            schedule(scene, remainingDelay, backgroundTriggeredAt + (startTime - backgroundTime))
        }
    }

    fun schedule(scene: Scene, delayMillis: Long = 0L, triggeredAt: Long = System.currentTimeMillis()) {
        Log.i(TAG, "scene=${scene.logName} scheduled delayMs=$delayMillis")
        scope.launch {
            if (delayMillis > 0L) delay(delayMillis)
            send(scene, triggeredAt)
        }
    }

    private fun registerSystemReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction("android.hardware.usb.action.USB_STATE")
        }
        ContextCompat.registerReceiver(
            ms,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    when (intent?.action) {
                        Intent.ACTION_CLOSE_SYSTEM_DIALOGS -> {
                            when (intent.getStringExtra("reason")) {
                                "homekey" -> backgroundClassifier.mark(
                                    Scene.HOME,
                                    SystemClock.elapsedRealtime(),
                                )
                                "recentapps" -> backgroundClassifier.mark(
                                    Scene.RECENT_APPS,
                                    SystemClock.elapsedRealtime(),
                                )
                            }
                        }
                        Intent.ACTION_USER_PRESENT -> {
                            FloatingWindowManager.onSceneTriggered(Scene.UNLOCK)
                            schedule(Scene.UNLOCK)
                        }
                        Intent.ACTION_POWER_CONNECTED -> schedule(Scene.POWER_CONNECTED)
                        "android.hardware.usb.action.USB_STATE" -> {
                            val connected = intent.getBooleanExtra("connected", false)
                            if (usbConnected == false && connected) schedule(Scene.USB_CONNECTED)
                            usbConnected = connected
                        }
                    }
                }
            },
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    private fun registerWifiCallback() {
        val manager = ms.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        manager.allNetworks.filterTo(wifiNetworks) { network ->
            manager.getNetworkCapabilities(network)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        manager.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val shouldNotify = synchronized(wifiNetworks) {
                    val wasEmpty = wifiNetworks.isEmpty()
                    val added = wifiNetworks.add(network)
                    wasEmpty && added
                }
                if (shouldNotify) schedule(Scene.WIFI_CHANGED)
            }

            override fun onLost(network: Network) {
                val shouldNotify = synchronized(wifiNetworks) {
                    wifiNetworks.remove(network) && wifiNetworks.isEmpty()
                }
                if (shouldNotify) schedule(Scene.WIFI_CHANGED)
            }
        })
    }

    private fun send(scene: Scene, triggeredAt: Long) {
        val blockedReason = blockedReason(scene)
        if (blockedReason != null) {
            Log.i(TAG, "scene=${scene.logName} sent=false reason=$blockedReason")
            return
        }
        scope.launch {
            val queued = RecommendationNotificationSender.enqueueRecommendation(
                logType = scene.logName,
                intervalScene = scene.logName,
                triggeredAt = triggeredAt,
                finalCheck = { blockedReason(scene) == null },
            )
            Log.i(TAG, "scene=${scene.logName} queued=$queued")
        }
    }

    private fun blockedReason(scene: Scene): String? {
        if (LifecycleHelper.isForeground) return "app_foreground"
        if (!AppChannelHelper.isPro) return "non_purchase_user"
        if (AdFrequencyLimiter.isLimited()) return "ad_frequency_limited"
        val manager = ms.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = manager.activeNetwork?.let(manager::getNetworkCapabilities)
        val connected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        if (!connected) return "network_unavailable"
        return if (NotificationIntervalLimiter.canSend(scene.logName)) {
            null
        } else {
            "notice_interval"
        }
    }

}

internal class BackgroundSceneClassifier(private val windowMillis: Long) {
    private var homeAt = 0L
    private var recentAppsAt = 0L

    @Synchronized
    fun mark(scene: SceneNotificationManager.Scene, time: Long) {
        when (scene) {
            SceneNotificationManager.Scene.HOME -> homeAt = time
            SceneNotificationManager.Scene.RECENT_APPS -> recentAppsAt = time
            else -> Unit
        }
    }

    @Synchronized
    fun consume(now: Long): Pair<SceneNotificationManager.Scene, Long?> {
        val homeTime = homeAt.takeIf { now - it in 0..windowMillis }
        val recentTime = recentAppsAt.takeIf { now - it in 0..windowMillis }
        homeAt = 0L
        recentAppsAt = 0L
        return when {
            homeTime != null && (recentTime == null || homeTime >= recentTime) ->
                SceneNotificationManager.Scene.HOME to homeTime
            recentTime != null -> SceneNotificationManager.Scene.RECENT_APPS to recentTime
            else -> SceneNotificationManager.Scene.BACKGROUND to null
        }
    }
}

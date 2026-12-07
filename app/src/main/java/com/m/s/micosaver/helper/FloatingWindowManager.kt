package com.m.s.micosaver.helper

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import androidx.core.os.bundleOf
import com.bumptech.glide.Glide
import com.m.s.micosaver.ad.AdFrequencyLimiter
import com.m.s.micosaver.channel.AppChannelHelper
import com.m.s.micosaver.databinding.MsFloatingWindowBinding
import com.m.s.micosaver.db.info.RecommendBean
import com.m.s.micosaver.ex.scope
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.ms
import com.m.s.micosaver.ui.activity.MsSplashActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random

object FloatingWindowManager {
    private const val TAG = "FloatingWindow"
    private val loadingScenes = mutableSetOf<SceneNotificationManager.Scene>()
    private var foregroundGeneration = 0L
    private var binding: MsFloatingWindowBinding? = null
    private var windowManager: WindowManager? = null

    fun hasPermission(): Boolean = Settings.canDrawOverlays(ms)

    fun onSceneTriggered(scene: SceneNotificationManager.Scene, delayMillis: Long = 0L) {
        if (scene != SceneNotificationManager.Scene.HOME && scene != SceneNotificationManager.Scene.UNLOCK) return
        scope.launch(Dispatchers.Main) {
            if (!canShow(scene) || !loadingScenes.add(scene)) return@launch
            val generation = foregroundGeneration
            delay(delayMillis)
            if (generation != foregroundGeneration) return@launch
            if (!canShow(scene)) {
                loadingScenes.remove(scene)
                return@launch
            }
            RecommendManager.getPurchaseUserFunList { recommendations ->
                if (generation != foregroundGeneration) return@getPurchaseUserFunList
                try {
                    if (canShow(scene)) recommendations.randomOrNull()?.let { show(it, scene) }
                } finally {
                    loadingScenes.remove(scene)
                }
            }
        }
    }

    private fun canShow(scene: SceneNotificationManager.Scene): Boolean {
        if (!hasPermission() || !AppChannelHelper.isPro || LifecycleHelper.isForeground || AdFrequencyLimiter.isLimited()) {
            return false
        }
        val connectivity = ms.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities)
        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true ||
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        ) return false

        val config = FirebaseHelper.remoteConfig.getFloatingWindowConfig()?.get(scene.logName)
            ?: NoticeIntervalConfig(defaultIntervalSeconds = 600L)
        val now = System.currentTimeMillis()
        val installedSeconds = (now - ms.appInstallTime).coerceAtLeast(0L) / 1_000L
        return isFloatingWindowIntervalAllowed(
            config, installedSeconds, ms.data.getNoticeLastSentTime("float_window_${scene.logName}"), now,
        )
    }

    @Suppress("DEPRECATION")
    private fun show(recommendation: RecommendBean, scene: SceneNotificationManager.Scene) {
        try {
            hide()
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val context: Context = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val display = ms.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return
                ms.createDisplayContext(display).createWindowContext(type, null)
            } else {
                ms
            }
            val window = context.getSystemService(WindowManager::class.java) ?: return
            val content = MsFloatingWindowBinding.inflate(LayoutInflater.from(context))
            val description = sequenceOf(recommendation.desc, recommendation.authorName)
                .map(String::trim)
                .firstOrNull { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            content.description.text = description
            content.description.visibility = if (description == null) View.GONE else View.VISIBLE
            val onPlay = {
                if (binding === content && content.root.isAttachedToWindow) {
                    FirebaseHelper.logEvent("float_window_click", bundleOf("scene" to scene.logName))
                    open(recommendation.url, scene)
                }
            }
            content.coverAction.setOnClickListener { onPlay() }
            content.playButton.setOnClickListener { onPlay() }
            content.closeButton.setOnClickListener {
                if (binding !== content || !content.root.isAttachedToWindow) return@setOnClickListener
                val close = shouldCloseFloatingWindow(
                    FirebaseHelper.remoteConfig.getFloatingWindowClosePercent(), Random.nextInt(100),
                )
                FirebaseHelper.logEvent("float_window_close_click", bundleOf(
                    "scene" to scene.logName, "action" to if (close) "close" else "open",
                ))
                if (close) hide() else open(recommendation.url, scene)
            }
            val metrics = context.resources.displayMetrics
            val width = minOf((320 * metrics.density).roundToInt(), metrics.widthPixels - (16 * metrics.density).roundToInt())
            val heightLimit = metrics.heightPixels - (48 * metrics.density).roundToInt()
            content.root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightLimit, View.MeasureSpec.AT_MOST),
            )
            val params = WindowManager.LayoutParams(
                width, content.root.measuredHeight, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_DIM_BEHIND,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.CENTER
                dimAmount = 0.8f
            }
            window.addView(content.root, params)
            binding = content
            windowManager = window
            content.root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) = Unit

                override fun onViewDetachedFromWindow(view: View) {
                    view.removeOnAttachStateChangeListener(this)
                    if (binding !== content) return
                    binding = null
                    windowManager = null
                    Glide.with(ms).clear(content.cover)
                }
            })
            ms.data.setNoticeLastSentTime("float_window_${scene.logName}", System.currentTimeMillis())
            Glide.with(ms).load(recommendation.cover).into(content.cover)
            FirebaseHelper.logEvent("float_window_show", bundleOf("scene" to scene.logName))
            Log.i(TAG, "scene=${scene.logName} shown=true")
        } catch (e: Exception) {
            hide()
            val reason = when (e) {
                is SecurityException -> "permission_denied"
                is WindowManager.BadTokenException -> "bad_window_token"
                is WindowManager.InvalidDisplayException -> "invalid_display"
                else -> "window_error"
            }
            FirebaseHelper.logEvent("float_window_show_fail", bundleOf("scene" to scene.logName, "reason" to reason))
            Log.w(TAG, "scene=${scene.logName} shown=false", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun open(url: String, scene: SceneNotificationManager.Scene) {
        if (LifecycleHelper.isForeground || !hasPermission()) {
            hide()
            return
        }
        val intent = Intent(ms, MsSplashActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(ParamsHelper.KEY_ENTER_TYPE, ParamsHelper.EnterType.FLOATING.type)
            putExtra(ParamsHelper.KEY_PARSE_URL, url)
            putExtra(ParamsHelper.KEY_FLOATING_SCENE, scene.logName)
        }
        try {
            val launch = PendingIntent.getActivity(ms, 600, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = ActivityOptions.makeBasic().apply {
                    pendingIntentBackgroundActivityStartMode = if (Build.VERSION.SDK_INT >= 36) {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                    } else {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    }
                }
                launch.send(ms, 0, null, null, null, null, options.toBundle())
            } else {
                launch.send()
            }
            hide()
        } catch (e: Exception) {
            FirebaseHelper.logEvent("float_window_open_fail", bundleOf(
                "scene" to scene.logName,
                "reason" to if (e is PendingIntent.CanceledException) "pending_intent_canceled" else "open_exception",
            ))
            Log.w(TAG, "open failed", e)
        }
    }

    fun onAppForegrounded() {
        foregroundGeneration++
        loadingScenes.clear()
        hide()
    }

    private fun hide() {
        val content = binding ?: return
        val window = windowManager
        binding = null
        windowManager = null
        try {
            window?.removeView(content.root)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "remove failed", e)
        }
        Glide.with(ms).clear(content.cover)
    }
}

internal fun shouldCloseFloatingWindow(percent: Int, roll: Int): Boolean = roll < percent.coerceIn(0, 100)

internal fun isFloatingWindowIntervalAllowed(
    config: NoticeIntervalConfig, installedSeconds: Long, lastSent: Long, now: Long,
): Boolean {
    if (config.installTimeSeconds > 0 && installedSeconds < config.installTimeSeconds) return false
    if (config.installEndTimeSeconds > 0 && installedSeconds > config.installEndTimeSeconds) return false
    val interval = config.installRange?.takeIf { installedSeconds in it.startTimeSeconds..it.endTimeSeconds }?.intervalSeconds
        ?: config.installOther?.takeIf { installedSeconds >= it.timeSeconds }?.intervalSeconds
        ?: config.defaultIntervalSeconds
    return isNoticeIntervalAllowed(lastSent, now, interval)
}

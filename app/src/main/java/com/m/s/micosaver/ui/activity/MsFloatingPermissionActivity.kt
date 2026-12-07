package com.m.s.micosaver.ui.activity

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CountDownTimer
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.m.s.micosaver.R
import com.m.s.micosaver.ad.AdHelper
import com.m.s.micosaver.channel.AppChannelHelper
import com.m.s.micosaver.databinding.MsActivityFloatingPermissionBinding
import com.m.s.micosaver.databinding.MsActivityFloatingSettingsGuideBinding
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.helper.FloatingWindowManager
import com.m.s.micosaver.ms
import com.m.s.micosaver.ui.base.BaseActivity
import kotlinx.coroutines.launch

internal const val SKIP_HOME_FLOATING_PERMISSION = "skip_home_floating_permission"
private const val FLOATING_PERMISSION_FROM_HOME = "floating_permission_from_home"

internal fun ComponentActivity.canShowFloatingPermissionUi(): Boolean =
    !isFinishing && !isDestroyed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

internal fun ComponentActivity.openFloatingSettings(
    launcher: ActivityResultLauncher<Intent>,
    fromHome: Boolean = false,
): Boolean {
    if (!canShowFloatingPermissionUi()) return false
    val appUri = Uri.fromParts("package", packageName, null)
    try {
        try {
            launcher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, appUri))
        } catch (e: ActivityNotFoundException) {
            launcher.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
        }
    } catch (e: RuntimeException) {
        Log.w("FloatingPermission", "settings unavailable", e)
        return false
    }
    try {
        startActivity(Intent(this, MsFloatingSettingsGuideActivity::class.java).apply {
            if (!fromHome) intent.extras?.let { putExtras(it) }
            putExtra(FLOATING_PERMISSION_FROM_HOME, fromHome)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        })
    } catch (e: RuntimeException) {
        Log.w("FloatingPermission", "settings guide unavailable", e)
    }
    return true
}

class MsFloatingPermissionActivity : BaseActivity() {
    companion object {
        fun shouldShow(): Boolean = AppChannelHelper.isPro &&
            !ms.data.floatingPermissionPromptCompleted && !FloatingWindowManager.hasPermission()
    }

    private val binding by lazy { MsActivityFloatingPermissionBinding.inflate(layoutInflater) }
    private var requesting = false
    private var continuing = false
    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (FloatingWindowManager.hasPermission()) {
            lifecycleScope.launch {
                lifecycle.withResumed { continueAfterGrant() }
            }
        } else if (requesting) {
            requesting = false
            FirebaseHelper.logEvent("float_permission_denied", bundleOf("source" to "page"))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        requesting = savedInstanceState?.getBoolean("requesting") == true
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && shouldShow()) {
            FirebaseHelper.logEvent("float_permission_page_show", bundleOf("source" to "page"))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("requesting", requesting)
        super.onSaveInstanceState(outState)
    }

    override fun onRootView(): View = binding.root

    override fun onInitView() {
        WindowCompat.getInsetsController(window, binding.root).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        @Suppress("DEPRECATION")
        window.navigationBarColor = getColor(R.color.ms_page_color)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        binding.enableNow.setOnClickListener { requestPermission() }
        binding.later.setOnClickListener { handleLater() }
    }

    override fun onResume() {
        super.onResume()
        when {
            FloatingWindowManager.hasPermission() -> continueAfterGrant()
            (!AppChannelHelper.isPro || ms.data.floatingPermissionPromptCompleted) && !continuing -> goNext()
        }
    }

    override fun onShowCloseAd(): Boolean = false

    override fun onClose() = Unit

    private fun requestPermission() {
        if (continuing || requesting || !canShowFloatingPermissionUi()) return
        if (FloatingWindowManager.hasPermission()) {
            continueAfterGrant()
            return
        }
        requesting = true
        FirebaseHelper.logEvent("float_permission_allow_click", bundleOf("source" to "page"))
        requesting = openFloatingSettings(settingsLauncher)
    }

    private fun continueAfterGrant() {
        if (continuing || isFinishing || isDestroyed) return
        if (requesting) FirebaseHelper.logEvent("float_permission_granted", bundleOf("source" to "page"))
        completePrompt()
    }

    private fun handleLater() {
        if (continuing || !canShowFloatingPermissionUi()) return
        continuing = true
        binding.enableNow.isEnabled = false
        binding.later.isEnabled = false
        FirebaseHelper.logEvent("float_permission_later_click", bundleOf("source" to "page"))
        showWithPosition(AdHelper.Position.FLOATING_INTERS) {
            lifecycleScope.launch {
                lifecycle.withResumed {
                    if (canShowFloatingPermissionUi()) {
                        intent.putExtra(SKIP_HOME_FLOATING_PERMISSION, true)
                        completePrompt()
                    }
                }
            }
        }
    }

    private fun completePrompt() {
        ms.data.floatingPermissionPromptCompleted = true
        goNext()
    }

    private fun goNext() {
        if (isFinishing || isDestroyed) return
        continuing = true
        val next = if (ms.data.isFirstOpen) MsLanguageActivity::class.java else MainActivity::class.java
        startActivity(Intent(this, next).apply {
            intent.extras?.let { putExtras(it) }
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        })
        finish()
    }
}

class MsFloatingSettingsGuideActivity : ComponentActivity() {
    private var timer: CountDownTimer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ms.setProLanguage(this)
        super.onCreate(savedInstanceState)
        val binding = MsActivityFloatingSettingsGuideBinding.inflate(layoutInflater)
        setContentView(binding.root)
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        window.setGravity(Gravity.BOTTOM)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.55f)
        binding.closeButton.setOnClickListener {
            FirebaseHelper.logEvent("float_permission_close_click", bundleOf("source" to "guide"))
            finish()
        }
        val returnActivity = if (intent.getBooleanExtra(FLOATING_PERMISSION_FROM_HOME, false)) {
            MainActivity::class.java
        } else {
            MsFloatingPermissionActivity::class.java
        }
        timer = object : CountDownTimer(60_000L, 500L) {
            override fun onTick(remaining: Long) {
                if (!canShowFloatingPermissionUi() || !FloatingWindowManager.hasPermission()) return
                try {
                    startActivity(Intent(this@MsFloatingSettingsGuideActivity, returnActivity).apply {
                        intent.extras?.let { putExtras(it) }
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    })
                } catch (e: RuntimeException) {
                    Log.w("FloatingPermission", "could not return from settings guide", e)
                }
                finish()
            }

            override fun onFinish() = finish()
        }.start()
    }

    override fun onDestroy() {
        timer?.cancel()
        timer = null
        super.onDestroy()
    }
}

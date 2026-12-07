package com.m.s.micosaver.ui.activity

import android.Manifest
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateUtils
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.core.view.isGone
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.m.s.micosaver.R
import com.m.s.micosaver.ad.AdHelper
import com.m.s.micosaver.broadcast.BroadcastHelper
import com.m.s.micosaver.channel.AppChannelHelper
import com.m.s.micosaver.databinding.MsActivityMainBinding
import com.m.s.micosaver.databinding.MsDialogHomeFloatingPermissionBinding
import com.m.s.micosaver.db.MsDataBase
import com.m.s.micosaver.ex.scope
import com.m.s.micosaver.ex.toastCustom
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.helper.FloatingWindowManager
import com.m.s.micosaver.helper.ParamsHelper
import com.m.s.micosaver.helper.VideoHelper
import com.m.s.micosaver.ms
import com.m.s.micosaver.ui.base.BaseActivity
import com.m.s.micosaver.ui.dialog.AnalysisDialog
import com.m.s.micosaver.ui.dialog.DownloadFinishDialog
import com.m.s.micosaver.ui.dialog.PermissionDialog
import com.m.s.micosaver.ui.dialog.SettingsDialog
import com.m.s.micosaver.utils.Tools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.Random
import kotlin.math.abs

class MainActivity : BaseActivity() {
    private companion object {
        const val WAITING_FOR_FLOATING_SETTINGS = "waiting_for_floating_settings"
    }

    private val mBinding by lazy { MsActivityMainBinding.inflate(layoutInflater) }
    private val showSaved by lazy { ShowSaved() }
    private var floatingPermissionDialog: Dialog? = null
    private var floatingPermissionCheckPending = false
    private var waitingForFloatingSettings = false
    private val floatingSettingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (waitingForFloatingSettings) {
            waitingForFloatingSettings = false
            val event = if (FloatingWindowManager.hasPermission()) "float_permission_granted" else "float_permission_denied"
            FirebaseHelper.logEvent(event, bundleOf("source" to "dialog"))
            lifecycleScope.launch {
                lifecycle.withResumed { if (canShowFloatingPermissionUi()) checkEnterType() }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        waitingForFloatingSettings = savedInstanceState?.getBoolean(WAITING_FOR_FLOATING_SETTINGS) == true
        super.onCreate(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(WAITING_FOR_FLOATING_SETTINGS, waitingForFloatingSettings)
        super.onSaveInstanceState(outState)
    }

    override fun onStop() {
        if (floatingPermissionDialog != null) {
            floatingPermissionCheckPending = !isFinishing
            dismissFloatingPermissionDialog()
        }
        super.onStop()
    }

    override fun onDestroy() {
        dismissFloatingPermissionDialog()
        super.onDestroy()
    }

    override fun onBroadcastActionList(): List<String> {
        return listOf(
            BroadcastHelper.ACTION_PLAY_VIDEO_CHANGE, BroadcastHelper.ACTION_SAVING_VIDEO_CHANGE
        )
    }

    override fun onBroadcastActionReceived(intent: Intent?) {
        super.onBroadcastActionReceived(intent)
        when (intent?.action) {
            BroadcastHelper.ACTION_PLAY_VIDEO_CHANGE -> {
                playVideoChange()
            }

            BroadcastHelper.ACTION_SAVING_VIDEO_CHANGE -> {
                savingVideoChange()
            }
        }
    }

    override fun onRootView(): View {
        return mBinding.root
    }

    override fun onSetPageEdge(): Boolean {
        return true
    }

    override fun onInitView() {
        listener()
    }

    private fun listener() {
        mBinding.apply {
            settingsLl.setOnClickListener {
                showFullScreen(true){
                    SettingsDialog(this@MainActivity).show()
                }
            }

            downloadLl.setOnClickListener {
                showFullScreen(true){
                    startActivity(Intent(this@MainActivity, MsDownloadingActivity::class.java))
                }
            }

            localVideosLl.setOnClickListener {
                showFullScreen(true){
                    startActivity(Intent(this@MainActivity, MsLocalVideosActivity::class.java))
                }
            }

            favoriteLl.setOnClickListener {
                showFullScreen(true){
                    startActivity(Intent(this@MainActivity, MsFavoriteActivity::class.java))
                }
            }

            startCl.setOnClickListener {
                var parseUrl = pasteContent()
                var isValidUrl = VideoHelper.isValidVideoUrl(parseUrl)
                if (isValidUrl || AppChannelHelper.isPro) {
                    if (!isValidUrl && AppChannelHelper.isPro){
                        val config = FirebaseHelper.remoteConfig.defaultGuidePostsConfig
                        val array = JSONArray(String(Base64.decode(config, Base64.NO_WRAP)))
                        parseUrl = if (array.length() <= 0){
                            ""
                        }else {
                            array.getString(Random().nextInt(array.length()))
                        }
                        isValidUrl = VideoHelper.isValidVideoUrl(parseUrl)
                    }

                    showFullScreen(true) {
                        val firstCopyLinkType = if (ms.data.isFirstCopyLinkOpen){
                            1
                        }else{
                            -1
                        }
                        openParse(parseUrl, isValidUrl, ParamsHelper.FromParse.PASTE, firstCopyLinkType)
                    }
                } else {
                    toastCustom(getString(R.string.ms_parse_error_desc1))
                }
            }
        }

        playVideoChange()
        savingVideoChange()
        openMsg {
            if (ms.isOpenMsg){
                mBinding.root.postDelayed({
                    Tools.startForegroundService()
                },500)
            }
            if (waitingForFloatingSettings) return@openMsg
            floatingPermissionCheckPending = true
            resumeFloatingPermissionCheck()
        }
    }

    private fun resumeFloatingPermissionCheck() {
        if (!floatingPermissionCheckPending) return
        lifecycleScope.launch {
            lifecycle.withResumed { checkFloatingPermission() }
        }
    }

    private fun checkFloatingPermission() {
        if (!floatingPermissionCheckPending || !canShowFloatingPermissionUi()) return
        floatingPermissionCheckPending = false
        if (!AppChannelHelper.isPro || FloatingWindowManager.hasPermission() ||
            intent.getBooleanExtra(SKIP_HOME_FLOATING_PERMISSION, false) ||
            intent.getStringExtra(ParamsHelper.KEY_ENTER_TYPE) == ParamsHelper.EnterType.FLOATING.type
        ) {
            checkEnterType()
            return
        }

        val source = bundleOf("source" to "dialog")
        val sheet = MsDialogHomeFloatingPermissionBinding.inflate(layoutInflater)
        val dialog = Dialog(this, R.style.MS_DialogTheme2)
        dialog.setContentView(sheet.root)
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
        sheet.closeButton.setOnClickListener {
            onFloatingPermissionAction(dialog, "float_permission_close_click") { checkEnterType() }
        }
        sheet.later.setOnClickListener {
            onFloatingPermissionAction(dialog, "float_permission_later_click") { checkEnterType() }
        }
        sheet.enableNow.setOnClickListener {
            onFloatingPermissionAction(dialog, "float_permission_allow_click") {
                waitingForFloatingSettings = openFloatingSettings(floatingSettingsLauncher, fromHome = true)
                if (!waitingForFloatingSettings) checkEnterType()
            }
        }
        floatingPermissionDialog = dialog
        dialog.window?.apply {
            setGravity(Gravity.BOTTOM)
            setDimAmount(0.8f)
        }
        try {
            dialog.show()
            dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        } catch (e: WindowManager.BadTokenException) {
            deferFloatingPermissionDialog(e)
            return
        } catch (e: WindowManager.InvalidDisplayException) {
            deferFloatingPermissionDialog(e)
            return
        }
        FirebaseHelper.logEvent("float_permission_dialog_show", source)
    }

    private fun onFloatingPermissionAction(dialog: Dialog, event: String, action: () -> Unit) {
        if (floatingPermissionDialog !== dialog || !canShowFloatingPermissionUi()) return
        dismissFloatingPermissionDialog()
        FirebaseHelper.logEvent(event, bundleOf("source" to "dialog"))
        action()
    }

    private fun deferFloatingPermissionDialog(cause: RuntimeException) {
        Log.w("FloatingPermission", "Home window unavailable", cause)
        dismissFloatingPermissionDialog()
        floatingPermissionCheckPending = !isFinishing && !isDestroyed
    }

    private fun dismissFloatingPermissionDialog() {
        val dialog = floatingPermissionDialog ?: return
        floatingPermissionDialog = null
        try {
            dialog.dismiss()
        } catch (e: IllegalArgumentException) {
            Log.w("FloatingPermission", "Home window already removed", e)
        }
    }

    private fun openParse(
        parseUrl: String?,
        isValidUrl: Boolean,
        fromParse: ParamsHelper.FromParse,
        firstDownloadType: Int = -1
    ) {
        AnalysisDialog(this, isValidUrl, fromParse, parseUrl, firstDownloadType).show()
    }

    private fun pasteContent(): String? {
        try {
            val manager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            if (manager.hasPrimaryClip() && manager.primaryClipDescription?.hasMimeType("text/plain") == true) {
                return manager.primaryClip?.getItemAt(0)?.text?.toString()?.replace("\n", "")
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    @SuppressLint("InlinedApi")
    private fun openMsg(complete: () -> Unit) {
        if (ms.isOpenMsg || abs(System.currentTimeMillis() - ms.data.showOpenMsgTime) < DateUtils.DAY_IN_MILLIS) {
            complete()
            return
        }
        var startTime = -1L
        val launcher = registerLauncher(complete) { isGranted, settingsLauncher ->
            if (isGranted || !openSetting(settingsLauncher, startTime)) {
                complete()
            }
        }
        PermissionDialog(this, {
            startTime = SystemClock.elapsedRealtime()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }) {
            complete()
        }.show()
    }

    private fun openSetting(launcher: ActivityResultLauncher<Intent>, startTime: Long): Boolean {
        if (SystemClock.elapsedRealtime() - startTime > 510) return false
        try {
            launcher.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = "package:$packageName".toUri()
            })
            return true
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    private fun registerLauncher(
        settings: () -> Unit,
        permission: (Boolean, ActivityResultLauncher<Intent>) -> Unit
    ): ActivityResultLauncher<String> {
        val settingsLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                settings()
            }
        val permissionLauncher =
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {
                permission(it, settingsLauncher)
            }
        return permissionLauncher
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startSkipPage(intent)
    }

    private fun checkEnterType() {
        if (startSkipPage(intent)) {
            showSaved.allowStart()
            return
        }
        if (showDefaultGuide()) {
            showSaved.allowStart()
            return
        }
        showSaved.allowStart()
        showSaved.start()
    }

    private fun showDefaultGuide(): Boolean {
        if (!AppChannelHelper.isPro || ms.data.isShowedDefaultGuide) return false
        val config = FirebaseHelper.remoteConfig.defaultGuidePostsConfig
        if (config.isEmpty()) return false
        try {
            val array = JSONArray(String(Base64.decode(config, Base64.NO_WRAP)))
            if (array.length() <= 0) return false
            val parseUrl = array.getString(Random().nextInt(array.length()))
            openParse(
                parseUrl,
                VideoHelper.isValidVideoUrl(parseUrl),
                ParamsHelper.FromParse.DEFAULT, 0
            )
            ms.data.isShowedDefaultGuide = true
            return true
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    private fun startSkipPage(intent: Intent?): Boolean {
        if (intent == null) return false
        val enterType = intent.getStringExtra(ParamsHelper.KEY_ENTER_TYPE)
        intent.removeExtra(ParamsHelper.KEY_ENTER_TYPE)
        when (enterType) {
            ParamsHelper.EnterType.SAVED.type -> {
                val videoPath = intent.getStringExtra(ParamsHelper.KEY_VIDEO_PATH)
                if (videoPath.isNullOrEmpty()) return false
                VideoHelper.playVideo(this, videoPath)
            }

            ParamsHelper.EnterType.SAVING.type -> {
                startActivity(Intent(this, MsDownloadingActivity::class.java))
            }

            ParamsHelper.EnterType.PARSE.type -> {
                val parseUrl = intent.getStringExtra(ParamsHelper.KEY_PARSE_URL)
                val isValidUrl = VideoHelper.isValidVideoUrl(parseUrl)
                openParse(
                    parseUrl, isValidUrl, ParamsHelper.FromParse.MSG
                )
            }

            ParamsHelper.EnterType.FLOATING.type -> {
                val parseUrl = intent.getStringExtra(ParamsHelper.KEY_PARSE_URL)
                if (parseUrl.isNullOrBlank()) return false
                FirebaseHelper.logEvent("float_window_parse_dispatch", androidx.core.os.bundleOf(
                    "scene" to intent.getStringExtra(ParamsHelper.KEY_FLOATING_SCENE),
                ))
                openParse(parseUrl, VideoHelper.isValidVideoUrl(parseUrl), ParamsHelper.FromParse.FLOATING)
            }

            ParamsHelper.EnterType.SHARE.type -> {
                val parseUrl = intent.getStringExtra(ParamsHelper.KEY_PARSE_URL)
                val isValidUrl = VideoHelper.isValidVideoUrl(parseUrl)
                if (!isValidUrl && !AppChannelHelper.isPro) {
                    toastCustom(getString(R.string.ms_parse_error_desc1))
                    return false
                }
                openParse(parseUrl, isValidUrl, ParamsHelper.FromParse.SHARE)
            }

            else -> {
                return false
            }
        }
        return true
    }

    override fun onDarkNav(): Boolean {
        return false
    }

    override fun onResume() {
        super.onResume()
        resumeFloatingPermissionCheck()
        showSaved.start()
    }

    private fun playVideoChange() {
        scope.launch {
            val count = MsDataBase.database.savedVideoDao().noPlayCount()
            withContext(Dispatchers.Main) {
                val isHide = count <= 0
                mBinding.videosNumTv.isGone = isHide

                if (!isHide) {
                    mBinding.videosNumTv.text = "$count"
                }
            }
        }
    }

    private fun savingVideoChange() {
        val size = VideoHelper.savingVideoInfoList.size
        val isHide = size <= 0
        mBinding.downloadNumTv.isGone = isHide
        if (!isHide) {
            mBinding.downloadNumTv.text = "$size"
        }
    }

    override fun onResumePreloadList(): List<String> {
        return listOf(onShowFullScreenPosition(), AdHelper.Position.ELSE_NATIVE)
    }

    override fun onShowFullScreenPosition(): String {
        return AdHelper.Position.MAIN_INTERS
    }

    override fun onShowNativeInfo(): Pair<String, FrameLayout> {
        return AdHelper.Position.MAIN_NATIVE to mBinding.nativeContainer
    }

    override fun onShowCloseAd(): Boolean {
        return false
    }

    inner class ShowSaved {
        private var isCanStart = false
        private var mDialog: DownloadFinishDialog? = null
        private var getJob: Job? = null

        fun allowStart() {
            isCanStart = true
        }

        fun start() {
            if (!isCanStart || getJob?.isActive == true || mDialog != null) return
            getJob = scope.launch {
                val savingVideoInfo =
                    MsDataBase.database.savingVideoDao().getFinishInfo() ?: return@launch
                withContext(Dispatchers.Main) {
                    mDialog = DownloadFinishDialog(this@MainActivity, savingVideoInfo).apply {
                        setOnDismissListener {
                            mDialog = null
                        }
                        show()
                    }
                }
            }
        }
    }

}

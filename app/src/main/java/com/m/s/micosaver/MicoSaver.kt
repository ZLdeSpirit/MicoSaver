package com.m.s.micosaver

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import android.util.DisplayMetrics
import androidx.core.app.ActivityCompat
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.facebook.FacebookSdk
import com.facebook.appevents.AppEventsLogger
import com.m.s.micosaver.ad.AdFrequencyState
import com.m.s.micosaver.ad.AdHelper
import com.m.s.micosaver.broadcast.BroadcastHelper
import com.m.s.micosaver.channel.AppChannelHelper
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.helper.ApiRequestHelper
import com.m.s.micosaver.helper.ConditionalPollingManager
import com.m.s.micosaver.helper.FcmTopicsManager
import com.m.s.micosaver.helper.LifecycleHelper
import com.m.s.micosaver.helper.RecommendManager
import com.m.s.micosaver.helper.SendMsgHelper
import com.m.s.micosaver.helper.SceneNotificationManager
import com.m.s.micosaver.helper.VideoHelper
import java.io.File
import java.util.Locale
import kotlin.compareTo

lateinit var ms: MicoSaver
    private set

class MicoSaver : Application(){
    val data by lazy { AppDataHelper() }

    val languageList: List<Pair<String, String>>
        get() {
            return listOf(
                "en" to "English",
                "pt" to "Português",
                "fr" to "Français",
                "hi" to "हिंदी",
                "es" to "Español",
                "ru" to "Русский",
                "ja" to "日本語",
                "ko" to "한국인"
            )
        }

    val appInstallTime: Long
        get() {
            try {
                return packageManager.getPackageInfo(
                    packageName, PackageManager.GET_ACTIVITIES
                ).firstInstallTime
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return data.openAppTime
        }

    val isOpenMsg: Boolean
        get() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return ActivityCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            }
            return true
        }

    override fun onCreate() {
        super.onCreate()
        ms = this
        AppInitHelper().init()
        ConditionalPollingManager.start("application_on_create")
        FirebaseHelper.logEvent("ms_app_open")
    }

    fun initFacebook() {
        val (id, token) = FirebaseHelper.remoteConfig.initFacebookInfo ?: return
        if (id.isEmpty()) return
        if (token.isNotEmpty()) {
            try {
                FacebookSdk.setApplicationId(id)
                FacebookSdk.setClientToken(token)
                FacebookSdk.sdkInitialize(this)
                AppEventsLogger.activateApp(this)
                AdHelper.facebookInitSuccess()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        AppChannelHelper.initReyunChannel(id)
    }

    fun setProLanguage(lanCode: String?) {
        if (lanCode.isNullOrEmpty()) return
        val setLanCode = data.languageCode
        if (lanCode == setLanCode) return
        data.languageCode = lanCode
        setProLanguage(this)
        BroadcastHelper.sendBroadcast(BroadcastHelper.ACTION_SWITCH_LANGUAGE)
    }

    fun setProLanguage(context: Context?) {
        if (context == null) return
        val newLocale = getCurrentLanguage()
        setCurrentLocale(context, newLocale)
    }

    private fun getLanguageCode(): String? {
        // 加载程序支持的语言
        val lanArray = languageList
        val phoneLans = getSystemLanguageList()
        for (sysLocale in phoneLans) {
            val sysLanguage = sysLocale.language
            val sysCountry = sysLocale.country.lowercase(Locale.US)
            // 找出最相配（语言和国家都相同）和一般相配（只有语言相同）的语言代码
            var first: String? = null// 最相配语言代码（语言和国家完全匹配）
            var second: String? = null// 一般相配语言代码（语言匹配，国家不匹配）
            for (appLocale in lanArray) {
                if (appLocale.first.startsWith(sysLanguage)) {
                    if (appLocale.first.endsWith(sysCountry)) {
                        first = appLocale.first
                        break
                    } else {
                        second = appLocale.first
                    }
                }
            }
            // 优先使用语言和国家都完全匹配的语言代码，
            // 其次选择语言匹配的语言代码
            val code = first.orEmpty().ifEmpty { second }
            if (!code.isNullOrEmpty()) {
                return code
            }
        }
        return null
    }


    private fun getCurrentLanguage(): Locale {
        var setLanCode = data.languageCode
        if (setLanCode.isNullOrEmpty()) {
            setLanCode = getLanguageCode()
            if (setLanCode.isNullOrEmpty()) return Locale.ENGLISH
            data.languageCode = setLanCode
        }
        val (language, country) = if (setLanCode.contains("_")) {
            setLanCode.split("_".toRegex(), 2).map { it.trim() }
        } else {
            listOf(setLanCode, "")
        }
        return Locale(language, country.uppercase(Locale.US))
    }

    private fun getSystemLanguageList(): MutableList<Locale> {
        val phoneLans = mutableListOf<Locale>()
        val config = Resources.getSystem().configuration
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            for (i in 0 until config.locales.size()) {
                phoneLans.add(config.locales[i])
            }
        } else {
            @Suppress("DEPRECATION") phoneLans.add(config.locale)
        }
        return phoneLans
    }


    private fun setCurrentLocale(context: Context?, newLocale: Locale): Context? {
        if (context != null) {
            val res = context.resources
            val config = res.configuration
            config.setLocale(newLocale)

            val dm = res.displayMetrics
            val oldValue = DisplayMetrics()
            oldValue.setTo(dm)

            @Suppress("DEPRECATION") res.updateConfiguration(config, dm)
            res.displayMetrics.setTo(oldValue)
        }
        return context
    }

    fun shareVideo(pathList: List<String>) {
        if (pathList.isEmpty()) return
        try {
            val intent =
                Intent(if (pathList.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE)
            intent.flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
            intent.type = "video/*"
            if (pathList.size == 1) {
                intent.putExtra(
                    Intent.EXTRA_STREAM,
                    FileProvider.getUriForFile(
                        this,
                        "${packageName}.FileProvider",
                        File(pathList.first())
                    )
                )
            } else {
                val uriList = arrayListOf<Uri>()
                pathList.forEach {
                    uriList.add(
                        FileProvider.getUriForFile(
                            this,
                            "${packageName}.FileProvider",
                            File(it)
                        )
                    )
                }
                intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uriList)
            }
            startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    inner class AppInitHelper {

        fun init() {
            setProLanguage(this@MicoSaver)
            SendMsgHelper.createNotificationChannels()
            setOpenAppTime()
            FirebaseHelper.initFirebase()
            AdHelper.initAd()
            initFacebook()
            AppChannelHelper.initMarketChannel()
            LifecycleHelper.addLifecycleCallback()
            SceneNotificationManager.init()
//            SendMsgHelper.fcmToken.upload(0)
            VideoHelper.initVideo()
            RecommendManager.getPurchaseUserFunList{}
            ApiRequestHelper.requestApi()
            FcmTopicsManager.appStartRegisterTopics()

            val currentTime = System.currentTimeMillis()
            val firstDefaultDownloadSuccTime = ms.data.firstDefaultDownloadSuccTime
            val firstCopyDownloadSuccTime = ms.data.firstCopyDownloadSuccTime

            // 下载成功过默认视频24小时内回到应用
            if (firstDefaultDownloadSuccTime != 0L && currentTime - firstDefaultDownloadSuccTime < DateUtils.DAY_IN_MILLIS){
                if (!ms.data.hasSet24HDefaultDownloadSucc) {
                    ms.data.hasSet24HDefaultDownloadSucc = true
                    FirebaseHelper.logEvent("default_download_succ_back")
                }
            }

            // 下载成功过复制视频24小时内回到应用
            if (firstCopyDownloadSuccTime != 0L && currentTime - firstCopyDownloadSuccTime < DateUtils.DAY_IN_MILLIS) {
                if (!ms.data.hasSet24HCopyDownloadSucc) {
                    ms.data.hasSet24HCopyDownloadSucc = true
                    FirebaseHelper.logEvent("copy_download_succ_back")
                }
            }
        }

        private fun setOpenAppTime() {
            if (data.openAppTime <= 0L) {
                data.openAppTime = System.currentTimeMillis()
            }
        }
    }

    inner class AppDataHelper {
        private val data by lazy { getSharedPreferences("ms_app_data", MODE_PRIVATE) }

        var languageCode: String?
            get() {
                return data.getString("ms_lang_code", null)
            }
            set(value) {
                data.edit(commit = true) { putString("ms_lang_code", value) }
            }

        var isFirstOpen: Boolean
            get() {
                return data.getBoolean("ms_is_first_open", true)
            }
            set(value) {
                data.edit(commit = true) { putBoolean("ms_is_first_open", value) }
            }

        var floatingPermissionPromptCompleted: Boolean
            get() = data.getBoolean("ms_floating_permission_prompt_completed", false)
            set(value) {
                data.edit(commit = true) { putBoolean("ms_floating_permission_prompt_completed", value) }
            }

        var openAppTime: Long
            get() {
                return data.getLong("ms_open_app_time", 0)
            }
            set(value) {
                data.edit(commit = true) { putLong("ms_open_app_time", value) }
            }

        var appMarketChannel: String?
            get() {
                return data.getString("ms_app_market_channel", null)
            }
            set(value) {
                data.edit(commit = true) { putString("ms_app_market_channel", value) }
            }

        var reyunChannel: String?
            get() {
                return data.getString("ms_reyun_channel", null)
            }
            set(value) {
                data.edit(commit = true) { putString("ms_reyun_channel", value) }
            }

        var currentProKey: String
            get() {
                return data.getString("ms_current_drop_key", null).orEmpty()
                    .ifEmpty { "ms_key_dd" }
            }
            set(value) {
                data.edit(commit = true) { putString("ms_current_drop_key", value) }
            }

        fun setAdValue(type: String, value: Double, code: String?, isSet: Boolean = false) {
            val saveValue = if (isSet) {
                value
            } else {
                (data.getString("ms_ad_value_$type", "0.0")?.toDouble() ?: 0.0) + value
            }
            data.edit(commit = true) { putString("ms_ad_value_$type", saveValue.toString()) }
            data.edit(commit = true) { putString("ms_ad_value_code_$type", code) }
        }

        fun getAdValue(type: String): Pair<Double, String?> {
            return (data.getString(
                "ms_ad_value_$type", "0.0"
            )?.toDouble() ?: 0.0) to data.getString("ms_ad_value_code_$type", null)
        }

        var isUploadFacebookValue: Boolean
            get() {
                return data.getBoolean("ms_is_uplo_fb_value", true)
            }
            set(value) {
                data.edit(commit = true) { putBoolean("ms_is_uplo_fb_value", value) }
            }

        var fcmToken: String?
            get() {
                return data.getString("ms_fcm_token", null)
            }
            set(value) {
                data.edit(commit = true) { putString("ms_fcm_token", value) }
            }

        var fcmTokenTime: Long
            get() {
                return data.getLong("ms_fcm_token_time", 0)
            }
            set(value) {
                data.edit(commit = true) { putLong("ms_fcm_token_time", value) }
            }

        var isUploadedClack: Boolean
            get() {
                return data.getBoolean("ms_is_uplo_clack", false)
            }
            set(value) {
                data.edit(commit = true) { putBoolean("ms_is_uplo_clack", value) }
            }

        var firstReceiveMsgTime: Long
            get() {
                return data.getLong("ms_first_rece_msg_time", 0)
            }
            set(value) {
                data.edit(commit = true) { putLong("ms_first_rece_msg_time", value) }
            }
        var msgContentIndex: Int
            get() {
                return data.getInt("ms_msg_content_index", 0)
            }
            set(value) {
                data.edit(commit = true) { putInt("ms_msg_content_index", value) }
            }

        var showOpenMsgTime: Long
            get() {
                return data.getLong("ms_show_open_msg_time", 0)
            }
            set(value) {
                data.edit(commit = true) { putLong("ms_show_open_msg_time", value) }
            }

        var isShowedDefaultGuide: Boolean
            get() {
                return data.getBoolean("ms_is_showed_defa_guide", false)
            }
            set(value) {
                data.edit(commit = true) { putBoolean("ms_is_showed_defa_guide", value) }
            }

        var hasReqApiSuccess: Boolean
            get() {
                return data.getBoolean("sv_has_req_api_success", false)
            }
            set(value) {
                data.edit(commit = true) { putBoolean("sv_has_req_api_success", value) }
            }

        var isFirstCopyLinkOpen: Boolean
            get() {
                return data.getBoolean("is_first_copy_link_open", true)
            }
            set(value) {
                data.edit(commit = true) { putBoolean("is_first_copy_link_open", value) }
            }

        var firstDefaultDownloadSuccTime : Long
            get() {
                return data.getLong("first_default_download_succ", 0L)
            }
            set(value) {
                data.edit(commit = true) { putLong("first_default_download_succ", value) }
            }

        var firstCopyDownloadSuccTime : Long
            get() {
                return data.getLong("first_copy_download_succ", 0L)
            }
            set(value) {
                data.edit(commit = true) { putLong("first_copy_download_succ", value) }
            }

        var hasSet24HDefaultDownloadSucc: Boolean
            get() {
                return data.getBoolean("24h_default_download", false)
            }
            set(value) {
                data.edit(commit = true) { putBoolean("24h_default_download", value) }
            }

        var hasSet24HCopyDownloadSucc: Boolean
            get() {
                return data.getBoolean("24h_copy_download", false)
            }
            set(value) {
                data.edit(commit = true) { putBoolean("24h_copy_download", value) }
            }

        fun getAdShowTimeStamp(): Long {
            return data.getLong("ad_show_time_stamp", 0L)
        }

        fun setAdShowTimeStamp(timeStamp: Long) {
            data.edit(commit = true) { putLong("ad_show_time_stamp", timeStamp) }
        }

        fun getAdClickTimeStamp(): Long {
            return data.getLong("ad_click_time_stamp", 0L)
        }

        fun setAdClickTimeStamp(timeStamp: Long) {
            data.edit(commit = true) { putLong("ad_click_time_stamp", timeStamp) }
        }

        fun getAdShowCount(): Int {
            return data.getInt("ad_show_count", 0)
        }

        fun setAdShowCount(count: Int) {
            data.edit(commit = true) { putInt("ad_show_count", count) }
        }

        fun getAdClickCount(): Int{
            return data.getInt("ad_click_count", 0)
        }

        fun setAdClickCount(count: Int){
            data.edit(commit = true) { putInt("ad_click_count", count) }
        }

        fun setRecommendRequestTime(time: Long) {
            data.edit(commit = true) { putLong("recommend_request_time", time) }
        }
        fun getRecommendRequestTime(): Long{
            return data.getLong("recommend_request_time", 0)
        }

        var lastSplashAdEventTime: Long
            get() = data.getLong("last_splash_ad_event_time", 0L)
            set(value) {
                data.edit(commit = true) { putLong("last_splash_ad_event_time", value) }
            }

        fun getNoticeLastSentTime(scene: String): Long {
            return data.getLong("notice_last_sent_$scene", 0L)
        }

        fun setNoticeLastSentTime(scene: String, time: Long) {
            data.edit(commit = true) { putLong("notice_last_sent_$scene", time) }
        }

        internal fun getAdFrequencyState(): AdFrequencyState {
            return AdFrequencyState(
                startTime = data.getLong("ad_frequency_start_time", 0L),
                showCount = data.getInt("ad_frequency_show_count", 0),
                clickCount = data.getInt("ad_frequency_click_count", 0),
                showLimitReported = data.getBoolean("ad_frequency_show_limit_reported", false),
                clickLimitReported = data.getBoolean("ad_frequency_click_limit_reported", false),
            )
        }

        internal fun setAdFrequencyState(state: AdFrequencyState) {
            data.edit(commit = true) {
                putLong("ad_frequency_start_time", state.startTime)
                putInt("ad_frequency_show_count", state.showCount)
                putInt("ad_frequency_click_count", state.clickCount)
                putBoolean("ad_frequency_show_limit_reported", state.showLimitReported)
                putBoolean("ad_frequency_click_limit_reported", state.clickLimitReported)
            }
        }
    }
}

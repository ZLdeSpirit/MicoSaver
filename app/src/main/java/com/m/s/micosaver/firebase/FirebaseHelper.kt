package com.m.s.micosaver.firebase

import android.os.Bundle
import android.text.format.DateUtils
import android.util.Base64
import android.util.Log
import com.google.android.gms.tasks.OnCompleteListener
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.analytics
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import com.google.firebase.remoteconfig.remoteConfig
import com.m.s.micosaver.Constant
import com.m.s.micosaver.ad.AdHelper
import com.m.s.micosaver.channel.AppChannelHelper
import com.m.s.micosaver.helper.ApiRequestHelper
import com.m.s.micosaver.helper.DEFAULT_NOTICE_INTERVAL_SECONDS
import com.m.s.micosaver.helper.FcmTopicsManager
import com.m.s.micosaver.helper.NoticeInstallOther
import com.m.s.micosaver.helper.NoticeInstallRange
import com.m.s.micosaver.helper.NoticeIntervalConfig
import com.m.s.micosaver.ms
import org.json.JSONObject

object FirebaseHelper {

    val remoteConfig by lazy { RemoteConfig() }

    fun initFirebase() {
        try {
            FirebaseApp.initializeApp(ms)
            initEvent()
            remoteConfig.initRemoteConfig()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun setEventPro() {
        val pro = if (AppChannelHelper.isPro) {
            "pp"
        } else {
            if (ms.data.appMarketChannel.isNullOrEmpty() && ms.data.reyunChannel.isNullOrEmpty()) {
                "nn"
            } else {
                "dd"
            }
        }
        Firebase.analytics.setUserProperty("pro", pro)
        Log.d("AnalyticsManager", "pro: $pro")
    }

    fun logEvent(name: String, params: Bundle? = null) {
        Log.d("AnalyticsManager", "event: $name params: $params")
        Firebase.analytics.logEvent(name, params)
    }

    private fun initEvent() {
        setEventPro()
        var day = (System.currentTimeMillis() - ms.appInstallTime) / DateUtils.DAY_IN_MILLIS
        if (day < 0) day = 0
        Firebase.analytics.setUserProperty("day", day.toString())
        Log.d("AnalyticsManager", "day: $day")
    }


    class RemoteConfig : ConfigUpdateListener, OnCompleteListener<Boolean> {

        fun initRemoteConfig() {
            Firebase.remoteConfig.run {
                setDefaultsAsync(getRemoteConfigDefault())
                addOnConfigUpdateListener(this@RemoteConfig)
                fetchAndActivate().addOnCompleteListener(this@RemoteConfig)
            }
        }

        var isRemoteComplete = false

        private fun getRemoteConfigDefault(): Map<String, Any> {
            return hashMapOf<String, Any>().apply {
                // TODO 修改默认配置
                put("ms_key_pp", true)
                put("ms_key_dd", false)
                put(
                    "ms_ad_info_config",
                    "eyJtc19uYXRpdmUiOnsibXNfbGltaXQiOjIsIm1zX2lkX2xpc3QiOlt7Im1zX2lkIjoiY2EtYXBwLXB1Yi04MTA5NzU2NTAxODEwNTg0Lzc3MzYyMjMwODMiLCJtc19wcmlvcml0eSI6M30seyJtc19pZCI6ImNhLWFwcC1wdWItODEwOTc1NjUwMTgxMDU4NC85ODM5NjQyMjQ4IiwibXNfcHJpb3JpdHkiOjJ9LHsibXNfaWQiOiJjYS1hcHAtcHViLTgxMDk3NTY1MDE4MTA1ODQvNTM3NzY1MzA1NyIsIm1zX3ByaW9yaXR5IjoxfV19LCJtc19pbnRlcnMiOnsibXNfbGltaXQiOjIsIm1zX2lkX2xpc3QiOlt7Im1zX2lkIjoiY2EtYXBwLXB1Yi04MTA5NzU2NTAxODEwNTg0Lzk1Mjc4MTY5MDAiLCJtc19wcmlvcml0eSI6M30seyJtc19pZCI6ImNhLWFwcC1wdWItODEwOTc1NjUwMTgxMDU4NC82MTA0Mjg3NjU0IiwibXNfcHJpb3JpdHkiOjJ9LHsibXNfaWQiOiJjYS1hcHAtcHViLTgxMDk3NTY1MDE4MTA1ODQvNTc5MjU4NjAyMyIsIm1zX3ByaW9yaXR5IjoxfV19LCJtc19vcGVuIjp7Im1zX2xpbWl0IjoxLCJtc19pZF9saXN0IjpbeyJtc19pZCI6ImNhLWFwcC1wdWItODEwOTc1NjUwMTgxMDU4NC80NjcxMDc2MDQ4IiwibXNfcHJpb3JpdHkiOjQsIm1zX3R5cGUiOiJtc19vcGVuIn0seyJtc19pZCI6ImNhLWFwcC1wdWItODEwOTc1NjUwMTgxMDU4NC82MDk1ODM4MzU4IiwibXNfcHJpb3JpdHkiOjMsIm1zX3R5cGUiOiJtc19pbnRlcnMifSx7Im1zX2lkIjoiY2EtYXBwLXB1Yi04MTA5NzU2NTAxODEwNTg0LzYzMTYwNDA2NDQiLCJtc19wcmlvcml0eSI6MiwibXNfdHlwZSI6Im1zX2ludGVycyJ9LHsibXNfaWQiOiJjYS1hcHAtcHViLTgxMDk3NTY1MDE4MTA1ODQvOTA0OTMwNDc1MiIsIm1zX3ByaW9yaXR5IjoxLCJtc190eXBlIjoibXNfaW50ZXJzIn1dfX0="
                )
                put(
                    "ms_ad_pos_info_config",
                    "WwogIHsKICAgICJtc19wb3MiOiAibXNfd2VsY29tZSIsCiAgICAibXNfZW5hYmxlIjogMCwKICAgICJtc19wcmVfbG9hZF9lbmFibGUiOjAKICB9LAogIHsKICAgICJtc19wb3MiOiAibXNfbGFuX2ludGVycyIsCiAgICAibXNfZW5hYmxlIjogMSwKICAgICJtc19wcmVfbG9hZF9lbmFibGUiOjEKICB9LAogIHsKICAgICJtc19wb3MiOiAibXNfbGFuX25hdGl2ZSIsCiAgICAibXNfZW5hYmxlIjogMSwKICAgICJtc19wcmVfbG9hZF9lbmFibGUiOjEKICB9LAogIHsKICAgICJtc19wb3MiOiAibXNfY2xvc2VfaW50ZXJzIiwKICAgICJtc19lbmFibGUiOiAxLAogICAgIm1zX3ByZV9sb2FkX2VuYWJsZSI6MQogIH0sCiAgewogICAgIm1zX3BvcyI6ICJtc19tYWluX25hdGl2ZSIsCiAgICAibXNfZW5hYmxlIjogMCwKICAgICJtc19wcmVfbG9hZF9lbmFibGUiOjAKICB9LAogIHsKICAgICJtc19wb3MiOiAibXNfbWFpbl9pbnRlcnMiLAogICAgIm1zX2VuYWJsZSI6IDEsCiAgICAibXNfcHJlX2xvYWRfZW5hYmxlIjoxCiAgfSwKICB7CiAgICAibXNfcG9zIjogIm1zX3BhcnNlX25hdGl2ZSIsCiAgICAibXNfZW5hYmxlIjogMCwKICAgICJtc19wcmVfbG9hZF9lbmFibGUiOjAKICB9LAogIHsKICAgICJtc19wb3MiOiAibXNfcGFyc2VfaW50ZXJzIiwKICAgICJtc19lbmFibGUiOiAwLAogICAgIm1zX3ByZV9sb2FkX2VuYWJsZSI6MAogIH0sCiAgewogICAgIm1zX3BvcyI6ICJtc19kb3dubG9hZF9pbnRlcnMiLAogICAgIm1zX2VuYWJsZSI6IDEsCiAgICAibXNfcHJlX2xvYWRfZW5hYmxlIjoxCiAgfSwKICB7CiAgICAibXNfcG9zIjogIm1zX3NhdmVkX25hdGl2ZSIsCiAgICAibXNfZW5hYmxlIjogMSwKICAgICJtc19wcmVfbG9hZF9lbmFibGUiOjEKICB9LAogIHsKICAgICJtc19wb3MiOiAibXNfZWxzZV9uYXRpdmUiLAogICAgIm1zX2VuYWJsZSI6IDEsCiAgICAibXNfcHJlX2xvYWRfZW5hYmxlIjoxCiAgfSwKICB7CiAgICAibXNfcG9zIjogIm1zX2Zsb2F0aW5nX2ludGVycyIsCiAgICAibXNfZW5hYmxlIjogLTEsCiAgICAibXNfcHJlX2xvYWRfZW5hYmxlIjogLTEKICB9Cl0="
                )
                put("ms_fb_value_mul", 1.0)
                put("ms_channel_max_time", 2 * DateUtils.DAY_IN_MILLIS)
                put(
                    "ms_defa_guide_posts_config",
                    "WwogICJodHRwczovL3d3dy5pbnN0YWdyYW0uY29tL3JlZWxzL0RRemk2UnlFenpiLyIsCiAgImh0dHBzOi8vd3d3Lmluc3RhZ3JhbS5jb20vcmVlbHMvRFE5SjNEeWlKSVEvIiwKICAiaHR0cHM6Ly93d3cuaW5zdGFncmFtLmNvbS9yZWVscy9EUHlFNDdqalhreS8iLAogICJodHRwczovL3d3dy5pbnN0YWdyYW0uY29tL3JlZWxzL0RQdi1pbVNFOHUyLyIKXQ=="
                )
                put("ms_hot_open_enable", 1)
                put("ms_ad_sh_loading_state", 0)
                put("ms_ad_sh_pre_enable", true)
                put("ms_ad_fail_retry_enable", false)
                put(
                    "ms_api_req_switch",
                    false
                )
                put("ms_fb_ad_value_threshold", 0.0)

                put("ms_re_yun_id", Constant.RE_YUN_KEY)

                // 是否优先展示广告价值较高的广告
                put("ms_ad_value_pre", true)
                put(
                    "taichi_ad_value_config",
                    "eyJ0YWljaGlfMDAzIjowLjAzLCJ0YWljaGlfMDA1IjowLjA1LCJ0YWljaGlfMDA4IjowLjA4fQ==",
                )

                put("ad_frequency_limit",
//                    "ewoiYWRfc2hvd19jbGlja19pbnRlcnZhbCI6MTQ0MCwKImFkX21heF9zaG93X2NvdW50IjoxMCwKImFkX21heF9jbGlja19jb3VudCI6NQp9")
                    "ewoiYWRfc2hvd19jbGlja19pbnRlcnZhbCI6MTQ0MCwKImFkX21heF9zaG93X2NvdW50Ijo1MCwKImFkX21heF9jbGlja19jb3VudCI6MjAKfQ==")
                put("circle_notice_config","ewoiY2lyY2xlX2NvdW50IjoxNSwKImludGVydmFsX3RpbWUiOjQKfQ==")
                put("media_notice_switch", true)
                put("notification_splash_ad_interval_minutes", 0L)
                put("float_window_config", "eyJ1bmxvY2siOnsiaW5zdGFsbF90aW1lIjowLCJpbnN0YWxsX2VuZF90aW1lIjowLCJkZWZhdWx0X2ludGVydmFsIjowLCJpbnN0YWxsX3JhbmdlIjpudWxsLCJpbnN0YWxsX290aGVyIjpudWxsfSwiaG9tZSI6eyJpbnN0YWxsX3RpbWUiOjAsImluc3RhbGxfZW5kX3RpbWUiOjAsImRlZmF1bHRfaW50ZXJ2YWwiOjMwMCwiaW5zdGFsbF9yYW5nZSI6bnVsbCwiaW5zdGFsbF9vdGhlciI6bnVsbH19")
                put("floating_window_close_percent", 100L)
                put(
                    "notice_interval_config",
                    "eyJmY21fcHVzaCI6eyJpbnN0YWxsX3RpbWUiOjAsImluc3RhbGxfZW5kX3RpbWUiOjAsImRlZmF1bHRfaW50ZXJ2YWwiOjMwMCwiaW5zdGFsbF9yYW5nZSI6bnVsbCwiaW5zdGFsbF9vdGhlciI6bnVsbH0sImZjbV9wZXJtYW5lbnQiOnsiaW5zdGFsbF90aW1lIjowLCJpbnN0YWxsX2VuZF90aW1lIjowLCJkZWZhdWx0X2ludGVydmFsIjozMDAsImluc3RhbGxfcmFuZ2UiOm51bGwsImluc3RhbGxfb3RoZXIiOm51bGx9LCJob21lIjp7Imluc3RhbGxfdGltZSI6MCwiaW5zdGFsbF9lbmRfdGltZSI6MCwiZGVmYXVsdF9pbnRlcnZhbCI6MzAwLCJpbnN0YWxsX3JhbmdlIjpudWxsLCJpbnN0YWxsX290aGVyIjpudWxsfSwiYmFja2dyb3VuZCI6eyJpbnN0YWxsX3RpbWUiOjAsImluc3RhbGxfZW5kX3RpbWUiOjAsImRlZmF1bHRfaW50ZXJ2YWwiOjMwMCwiaW5zdGFsbF9yYW5nZSI6bnVsbCwiaW5zdGFsbF9vdGhlciI6bnVsbH0sInVubG9jayI6eyJpbnN0YWxsX3RpbWUiOjAsImluc3RhbGxfZW5kX3RpbWUiOjAsImRlZmF1bHRfaW50ZXJ2YWwiOjMwMCwiaW5zdGFsbF9yYW5nZSI6bnVsbCwiaW5zdGFsbF9vdGhlciI6bnVsbH0sInVzYl9jb25uZWN0ZWQiOnsiaW5zdGFsbF90aW1lIjowLCJpbnN0YWxsX2VuZF90aW1lIjowLCJkZWZhdWx0X2ludGVydmFsIjozMDAsImluc3RhbGxfcmFuZ2UiOm51bGwsImluc3RhbGxfb3RoZXIiOm51bGx9LCJhZF9jbGljayI6eyJpbnN0YWxsX3RpbWUiOjAsImluc3RhbGxfZW5kX3RpbWUiOjAsImRlZmF1bHRfaW50ZXJ2YWwiOjMwMCwiaW5zdGFsbF9yYW5nZSI6bnVsbCwiaW5zdGFsbF9vdGhlciI6bnVsbH0sInJlY2VudF9hcHBzIjp7Imluc3RhbGxfdGltZSI6MCwiaW5zdGFsbF9lbmRfdGltZSI6MCwiZGVmYXVsdF9pbnRlcnZhbCI6MzAwLCJpbnN0YWxsX3JhbmdlIjpudWxsLCJpbnN0YWxsX290aGVyIjpudWxsfSwid2lmaV9jaGFuZ2VkIjp7Imluc3RhbGxfdGltZSI6MCwiaW5zdGFsbF9lbmRfdGltZSI6MCwiZGVmYXVsdF9pbnRlcnZhbCI6MzAwLCJpbnN0YWxsX3JhbmdlIjpudWxsLCJpbnN0YWxsX290aGVyIjpudWxsfSwiYXBwX2luc3RhbGxlZCI6eyJpbnN0YWxsX3RpbWUiOjAsImluc3RhbGxfZW5kX3RpbWUiOjAsImRlZmF1bHRfaW50ZXJ2YWwiOjMwMCwiaW5zdGFsbF9yYW5nZSI6bnVsbCwiaW5zdGFsbF9vdGhlciI6bnVsbH0sImJvb3QiOnsiaW5zdGFsbF90aW1lIjowLCJpbnN0YWxsX2VuZF90aW1lIjowLCJkZWZhdWx0X2ludGVydmFsIjozMDAsImluc3RhbGxfcmFuZ2UiOm51bGwsImluc3RhbGxfb3RoZXIiOm51bGx9LCJmaWxlX2NoYW5nZWQiOnsiaW5zdGFsbF90aW1lIjowLCJpbnN0YWxsX2VuZF90aW1lIjowLCJkZWZhdWx0X2ludGVydmFsIjozMDAsImluc3RhbGxfcmFuZ2UiOm51bGwsImluc3RhbGxfb3RoZXIiOm51bGx9LCJzY3JlZW5zaG90Ijp7Imluc3RhbGxfdGltZSI6MCwiaW5zdGFsbF9lbmRfdGltZSI6MCwiZGVmYXVsdF9pbnRlcnZhbCI6MzAwLCJpbnN0YWxsX3JhbmdlIjpudWxsLCJpbnN0YWxsX290aGVyIjpudWxsfSwicG93ZXJfY29ubmVjdGVkIjp7Imluc3RhbGxfdGltZSI6MCwiaW5zdGFsbF9lbmRfdGltZSI6MCwiZGVmYXVsdF9pbnRlcnZhbCI6MzAwLCJpbnN0YWxsX3JhbmdlIjpudWxsLCJpbnN0YWxsX290aGVyIjpudWxsfX0=",
                )
            }
        }

        val isPro: Boolean
            get() = Firebase.remoteConfig.getBoolean(ms.data.currentProKey)

        //ewogICJtc19pZCI6ICIxMjM0NTYiLAogICJtc190b2tlbiI6ICIxMjM0NTYiCn0=
        private val initFacebookConfig: String
            get() {
                return Firebase.remoteConfig.getString("ms_init_face_config")
            }

        val initFacebookInfo: Pair<String, String>?
            get() {
                val config = initFacebookConfig
                if (config.isEmpty()) return null
                try {
                    val json = JSONObject(String(Base64.decode(config, Base64.NO_WRAP)))
                    return json.getString("ms_id") to json.getString("ms_token")
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                return null
            }

        val adInfoConfig: String
            get() = Firebase.remoteConfig.getString("ms_ad_info_config")

        val adPositionInfoConfig: String
            get() = Firebase.remoteConfig.getString("ms_ad_pos_info_config")

        val facebookValueMul: Double
            get() = Firebase.remoteConfig.getDouble("ms_fb_value_mul")

        val facebookValueLimit: Double
            get() = Firebase.remoteConfig.getDouble("ms_fb_value_limit")

        val channelMaxTime: Long
            get() = Firebase.remoteConfig.getLong("ms_channel_max_time")

        val defaultGuidePostsConfig: String
            get() = Firebase.remoteConfig.getString("ms_defa_guide_posts_config")

        val hotOpenEnable: Int
            get() = Firebase.remoteConfig.getLong("ms_hot_open_enable").toInt()

        val adFailRetryEnable: Boolean
            get() = Firebase.remoteConfig.getBoolean("ms_ad_fail_retry_enable")

        val adShowPreloadEnable: Boolean
            get() = Firebase.remoteConfig.getBoolean("ms_ad_sh_pre_enable")

        val adShowLoadingState: Int
            get() = Firebase.remoteConfig.getLong("ms_ad_sh_loading_state").toInt()

        val apiReqSwitch: Boolean
            get() {
                return Firebase.remoteConfig.getBoolean("ms_api_req_switch")
            }

        val fbAdValueThreshold: Double
            get() {
                return Firebase.remoteConfig.getDouble("ms_fb_ad_value_threshold")
            }

        val reYunId: String
            get() {
                return Firebase.remoteConfig.getString("ms_re_yun_id")
            }

        //是否是广告价值优先
        val isAdValuePre: Boolean
            get() {
                return Firebase.remoteConfig.getBoolean("ms_ad_value_pre")
            }

        fun getTaichiAdValueConfig(): Map<String, Double>? {
            return try {
                val config = Firebase.remoteConfig.getString("taichi_ad_value_config")
                val json = JSONObject(String(Base64.decode(config, Base64.NO_WRAP)))
                buildMap {
                    json.keys().forEach { key -> put(key, json.getDouble(key)) }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }

        val googleFlavorConfig: String
            get() {
                return Firebase.remoteConfig.getString("ms_google_flavor_config")
            }

        /**
         * WwoiIgpd
         */
        fun getFcmTopics(): String{
            return Firebase.remoteConfig.getString("fcm_topics")
        }

        /**
         * 广告频率限制
         */
        fun getAdFrequencyLimit(): String {
            return Firebase.remoteConfig.getString("ad_frequency_limit")
        }

        /**
         * 循环通知次数
         */
        val CIRCLE_COUNT = "circle_count"

        /**
         * 循环通知间隔时间
         */
        val INTERVAL_TIME = "interval_time"

        fun getCircleNoticeConfig(): Map<String, Long>? {
            try {
                val config = Firebase.remoteConfig.getString("circle_notice_config")
                val json = JSONObject(String(Base64.decode(config, Base64.NO_WRAP)))
                val circleCount = json.getLong(CIRCLE_COUNT)
                val intervalTime = json.getLong(INTERVAL_TIME)
                return mapOf(
                    CIRCLE_COUNT to circleCount,
                    INTERVAL_TIME to intervalTime,
                )
            }catch (e: Exception){
                e.printStackTrace()
                return null
            }
        }

        /**
         * 是否开启媒体通知开关
         */
        fun getMediaNoticeSwitch(): Boolean = Firebase.remoteConfig.getBoolean("media_notice_switch")

        fun getNotificationSplashAdIntervalMinutes(): Long =
            Firebase.remoteConfig.getLong("notification_splash_ad_interval_minutes")

        internal fun getNoticeIntervalConfig(): Map<String, NoticeIntervalConfig>? =
            readNoticeIntervalConfig("notice_interval_config", DEFAULT_NOTICE_INTERVAL_SECONDS)

        internal fun getFloatingWindowConfig(): Map<String, NoticeIntervalConfig>? =
            readNoticeIntervalConfig("float_window_config", 600L)

        fun getFloatingWindowClosePercent(): Int =
            (Firebase.remoteConfig.getString("floating_window_close_percent").trim().toIntOrNull() ?: 100)
                .coerceIn(0, 100)

        private fun readNoticeIntervalConfig(key: String, defaultInterval: Long): Map<String, NoticeIntervalConfig>? {
            return try {
                val config = Firebase.remoteConfig.getString(key)
                val json = JSONObject(String(Base64.decode(config, Base64.NO_WRAP)))
                buildMap {
                    json.keys().forEach { key ->
                        val scene = json.optJSONObject(key) ?: return@forEach
                        val range = scene.optJSONObject("install_range")?.let {
                            NoticeInstallRange(
                                startTimeSeconds = it.optLong("start_time", 0L),
                                endTimeSeconds = it.optLong("end_time", 0L),
                                intervalSeconds = it.optLong(
                                    "interval",
                                    defaultInterval,
                                ),
                            )
                        }
                        val other = scene.optJSONObject("install_other")?.let {
                            NoticeInstallOther(
                                timeSeconds = it.optLong("time", 0L),
                                intervalSeconds = it.optLong(
                                    "interval",
                                    defaultInterval,
                                ),
                            )
                        }
                        put(
                            key,
                            NoticeIntervalConfig(
                                installTimeSeconds = scene.optLong("install_time", 0L),
                                defaultIntervalSeconds = scene.optLong(
                                    "default_interval",
                                    defaultInterval,
                                ),
                                installRange = range,
                                installOther = other,
                                installEndTimeSeconds = scene.optLong("install_end_time", 0L),
                            ),
                        )
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }


        override fun onUpdate(configUpdate: ConfigUpdate) {
            configChange()
        }

        override fun onError(error: FirebaseRemoteConfigException) {

        }

        override fun onComplete(p0: Task<Boolean>) {
            if (p0.isSuccessful) {
                configChange()
            }
            isRemoteComplete = true
        }

        private fun configChange() {
            ms.initFacebook()
            AdHelper.resetData()
            ApiRequestHelper.requestApi()
            AppChannelHelper.remoteConfigChange()
            FcmTopicsManager.remoteFcmTopicsRegister()
        }

    }

}

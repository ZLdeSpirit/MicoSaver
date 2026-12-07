package com.m.s.micosaver.ad

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.text.format.DateUtils
import android.util.Log
import android.util.TypedValue
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdValue
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.nativead.NativeAd
import com.m.s.micosaver.channel.AppChannelHelper
import com.m.s.micosaver.databinding.MsLayoutNativeBuyAdBinding
import com.m.s.micosaver.databinding.MsLayoutNativeNormalAdBinding
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.helper.SceneNotificationManager
import com.m.s.micosaver.helper.SplashAdNotificationGate
import com.m.s.micosaver.ms
import com.m.s.micosaver.ui.base.BaseActivity
import com.m.s.micosaver.utils.Logger
import java.util.Locale

class MsAd(val adId: AdHelper.AdId, val ad: Any, val loadAdType: String) {

    private var isShowed = false
    private var loadTime = SystemClock.elapsedRealtime()

    val isCanUse: Boolean
        get() = !isShowed && SystemClock.elapsedRealtime() - loadTime <= DateUtils.HOUR_IN_MILLIS

    private var showPosition: String? = null
    private var showAdValue: AdValue? = null
    private var hasCountedClick = false
    private var splashAdShown = false

    fun show(showConfig: ShowConfig) {
        if (!showConfig.canShowAfterFrequencyLimit && AdFrequencyLimiter.isLimited()) {
            Logger.logDebugI("AdManager", "show: ad frequency limited pos: ${showConfig.position}")
            showConfig.close?.invoke()
            return
        }
        when (ad) {
            is InterstitialAd -> {
                showInters(showConfig, ad)
            }

            is AppOpenAd -> {
                showOpen(showConfig, ad)
            }

            is NativeAd -> {
                showNative(showConfig, ad)
            }

            else -> {
                Logger.logDebugI("AdManager", "show: ad type not support pos: ${showConfig.position}")
                isShowed = true
                showConfig.close?.invoke()
            }
        }
    }

    private fun showInters(showConfig: ShowConfig, ad: InterstitialAd) {
        isShowed = true
        showPosition = showConfig.position
        ad.setOnPaidEventListener {
            showAdValue = it
            AdHelper.uploadShowAdValue(
                it,
                3,
                adId.id,
                ad.responseInfo.loadedAdapterResponseInfo?.adSourceName,
                showPosition
            )
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                recordSplashAdEvent("closed")
                super.onAdDismissedFullScreenContent()
                Logger.logDebugI("AdManager", "show: close ad pos: ${showConfig.position}")
                showConfig.close?.invoke()
            }

            override fun onAdClicked() {
                super.onAdClicked()
                clickAd()
            }

            override fun onAdFailedToShowFullScreenContent(p0: AdError) {
                super.onAdFailedToShowFullScreenContent(p0)
                Logger.logDebugI("AdManager", "show: show error: ${p0.message} pos: ${showConfig.position}")
                showConfig.close?.invoke()
            }

            override fun onAdShowedFullScreenContent() {
                onFullScreenAdShown()
                super.onAdShowedFullScreenContent()
                showAdSuccess()
            }
        }
        ad.show(showConfig.activity)
        callShowAd()
    }

    private fun showOpen(showConfig: ShowConfig, ad: AppOpenAd) {
        isShowed = true
        showPosition = showConfig.position
        ad.setOnPaidEventListener {
            showAdValue = it
            AdHelper.uploadShowAdValue(
                it,
                2,
                adId.id,
                ad.responseInfo.loadedAdapterResponseInfo?.adSourceName,
                showPosition
            )
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                recordSplashAdEvent("closed")
                super.onAdDismissedFullScreenContent()
                Logger.logDebugI("AdManager", "show: close ad pos: ${showConfig.position}")
                showConfig.close?.invoke()
            }

            override fun onAdClicked() {
                super.onAdClicked()
                clickAd()
            }

            override fun onAdFailedToShowFullScreenContent(p0: AdError) {
                super.onAdFailedToShowFullScreenContent(p0)
                Logger.logDebugI("AdManager", "show: show error: ${p0.message} pos: ${showConfig.position}")
                showConfig.close?.invoke()
            }

            override fun onAdShowedFullScreenContent() {
                onFullScreenAdShown()
                super.onAdShowedFullScreenContent()
                showAdSuccess()
            }
        }
        ad.show(showConfig.activity)
        callShowAd()
    }

    private fun showNative(showConfig: ShowConfig, ad: NativeAd) {
        val nativeLayout = showConfig.nativeLayout
        if (nativeLayout == null) {
            Logger.logDebugI("AdManager", "show: native layout is null pos: ${showConfig.position}")
            showConfig.close?.invoke()
            return
        }
        showPosition = showConfig.position
        isShowed = true
        nativeLayout.isVisible = true
        ad.setOnPaidEventListener {
            showAdValue = it
            AdHelper.uploadShowAdValue(
                it,
                6,
                adId.id,
                ad.responseInfo?.loadedAdapterResponseInfo?.adSourceName,
                showPosition
            )
        }
        ShowNativeAd().show(ad, nativeLayout)
        callShowAd()
        showAdSuccess()
    }

    fun clickAd() {
        val clickedAt = System.currentTimeMillis()
        recordSplashAdEvent("clicked", clickedAt)
        Logger.logDebugI("AdManager", "click ad pos: $showPosition")
        SceneNotificationManager.schedule(SceneNotificationManager.Scene.AD_CLICK, 60_000L, clickedAt)
        showAdValue?.let {
            AdHelper.uploadClickAdValue(it)
        }
        showPosition?.let {
            FirebaseHelper.logEvent("ms_ad_click_$it")
        }
        if (!hasCountedClick) {
            hasCountedClick = true
            AdFrequencyLimiter.recordClick()
        }
        adClickCountEvent()
    }

    private fun onFullScreenAdShown() {
        if (showPosition != AdHelper.Position.WELCOME) return
        splashAdShown = true
        recordSplashAdEvent("shown")
    }

    private fun recordSplashAdEvent(event: String, occurredAt: Long = System.currentTimeMillis()) {
        if (splashAdShown) SplashAdNotificationGate.record(event, occurredAt)
    }

    fun adClickCountEvent(){
        if (System.currentTimeMillis() - ms.data.getAdClickTimeStamp() > DateUtils.DAY_IN_MILLIS){
            ms.data.setAdClickTimeStamp(System.currentTimeMillis())
            ms.data.setAdClickCount(0)
        }
        var clickCount = ms.data.getAdClickCount() + 1
        ms.data.setAdClickCount(clickCount)
        if (clickCount % 5 == 0){
            if (clickCount >= 50){
                clickCount = 50
            }
            FirebaseHelper.logEvent("ad_click_$clickCount", bundleOf(
                "info" to "${Locale.getDefault().country}"
            ))
        }
    }

    fun adShowCountEvent(){
        if (System.currentTimeMillis() - ms.data.getAdShowTimeStamp() > DateUtils.DAY_IN_MILLIS){
            ms.data.setAdShowTimeStamp(System.currentTimeMillis())
            ms.data.setAdShowCount(0)
        }
        var showCount = ms.data.getAdShowCount() + 1
        ms.data.setAdShowCount(showCount)
        if (showCount % 5 == 0){
            if (showCount >= 50){
                showCount = 50
            }
            FirebaseHelper.logEvent("ad_show_$showCount", bundleOf(
                "info" to "${Locale.getDefault().country}"
            ))
        }
    }

    private fun callShowAd() {
        showPosition?.let {
            FirebaseHelper.logEvent("ms_ad_call_$it")
        }
    }

    private fun showAdSuccess() {
        Logger.logDebugI("AdManager", "show: show ad success pos: $showPosition")
        AdFrequencyLimiter.recordShow()
        FirebaseHelper.logEvent("ms_ad_show_$showPosition")
        if (isConnectVpn()){
            FirebaseHelper.logEvent("ad_sh_vpn_connect", bundleOf(
                "device" to "${Locale.getDefault().country}"
            ))
            FirebaseHelper.logEvent("ad_sh_v_con_${showPosition}", bundleOf(
                "device" to "${Locale.getDefault().country}"
            ))
        }else{
            FirebaseHelper.logEvent("ad_sh_vpn_not_connect", bundleOf(
                "device" to "${Locale.getDefault().country}"
            ))
            FirebaseHelper.logEvent("ad_sh_v_no_con_${showPosition}", bundleOf(
                "device" to "${Locale.getDefault().country}"
            ))
        }
        adShowCountEvent()
        if (FirebaseHelper.remoteConfig.adShowPreloadEnable) {
            AdHelper.preload1(loadAdType)
        }
    }

    fun isConnectVpn(): Boolean {
        try {
            val cm = ms.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val activeNetwork = cm.activeNetwork ?: return false
            val cap = cm.getNetworkCapabilities(activeNetwork) ?: return false
            return cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }catch (e: Exception){
            return false
        }
    }

    inner class ShowNativeAd {

        fun show(ad: NativeAd, nativeLayout: FrameLayout) {
            if (AppChannelHelper.isPro) {
                showBuyLayout(ad, nativeLayout)
            } else {
                showNormalLayout(ad, nativeLayout)
            }
        }

        private fun showBuyLayout(ad: NativeAd, nativeLayout: FrameLayout) {
            val binding =
                MsLayoutNativeBuyAdBinding.inflate(LayoutInflater.from(nativeLayout.context))
            binding.run {
                root.headlineView = titleTv
                root.bodyView = descTv
                root.mediaView = mediaView
                root.callToActionView = actionBtn
                root.iconView = iconIv
                (root.headlineView as TextView).text = ad.headline
                root.bodyView?.isVisible = false
                root.callToActionView?.isVisible = false
                root.iconView?.isVisible = false
                ad.callToAction?.let {
                    root.callToActionView?.isVisible = true
                    (root.callToActionView as TextView).text = it
                }
                ad.icon?.let {
                    root.iconView?.isVisible = true
                    (root.iconView as ImageView).setImageDrawable(it.drawable)
                }
                ad.mediaContent?.let {
                    root.mediaView?.mediaContent = it
                }
                ad.body?.let {
                    root.bodyView?.isVisible = true
                    (root.bodyView as TextView).text = it
                }
                root.setNativeAd(ad)
                nativeLayout.removeAllViews()
                nativeLayout.addView(root)
            }
            val padding = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 10f, nativeLayout.context.resources.displayMetrics
            ).toInt()
            nativeLayout.setPadding(padding, 0, padding, padding)
            nativeLayout.background = null
        }

        private fun showNormalLayout(ad: NativeAd, nativeLayout: FrameLayout) {
            val binding =
                MsLayoutNativeNormalAdBinding.inflate(LayoutInflater.from(nativeLayout.context))
            binding.run {
                root.headlineView = titleTv
                root.bodyView = descTv
                root.mediaView = mediaView
                root.callToActionView = actionBtn
                root.iconView = iconIv
                (root.headlineView as TextView).text = ad.headline
                root.bodyView?.isVisible = false
                root.callToActionView?.isVisible = false
                root.iconView?.isVisible = false
                ad.callToAction?.let {
                    root.callToActionView?.isVisible = true
                    (root.callToActionView as TextView).text = it
                }
                ad.icon?.let {
                    root.iconView?.isVisible = true
                    (root.iconView as ImageView).setImageDrawable(it.drawable)
                }
                ad.mediaContent?.let {
                    root.mediaView?.mediaContent = it
                }
                ad.body?.let {
                    root.bodyView?.isVisible = true
                    (root.bodyView as TextView).text = it
                }
                root.setNativeAd(ad)
                nativeLayout.removeAllViews()
                nativeLayout.addView(root)
            }
        }

    }

    class ShowConfig(val activity: BaseActivity, val position: String) {

        var close: (() -> Unit)? = null
            private set

        var nativeLayout: FrameLayout? = null
            private set

        internal var canShowAfterFrequencyLimit = false
            private set

        fun setCloseCallback(close: () -> Unit): ShowConfig {
            this.close = close
            return this
        }

        fun setNativeLayout(nativeLayout: FrameLayout): ShowConfig {
            this.nativeLayout = nativeLayout
            return this
        }

        internal fun allowShowAfterFrequencyLimit() {
            canShowAfterFrequencyLimit = true
        }

    }

}

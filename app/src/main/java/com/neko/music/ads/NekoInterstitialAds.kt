package com.neko.music.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.hzhj.openads.HJAdsSdkInterstitial
import com.hzhj.openads.domain.HJAdError
import com.hzhj.openads.listener.HJOnAdsSdkInterstitialListener
import com.hzhj.openads.req.HJInterstitialAdRequest
import com.neko.music.debug.NekoLog as Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * 播放音乐时按概率询问用户是否观看插屏广告。
 *
 * 只有用户主动点击“观看广告”后才会加载和展示广告；选择“今日不再提示”后，
 * 当天不再触发询问。
 */
object NekoInterstitialAds {
    private const val PREFS_NAME = "ad_interstitial_preferences"
    private const val KEY_SKIP_DATE = "skip_date"
    private const val PLACEMENT_ID = "4972011382387298"
    private const val SHOW_PROBABILITY = 0.30f

    private val mainHandler = Handler(Looper.getMainLooper())
    private val _promptVisible = MutableStateFlow(false)
    val promptVisible: StateFlow<Boolean> = _promptVisible.asStateFlow()

    private var appContext: Context? = null
    private var currentAd: HJAdsSdkInterstitial? = null
    private var currentAdLoaded = false
    private var showing = false

    fun loadPreferences(context: Context) {
        appContext = context.applicationContext
    }

    fun onMusicPlaybackStarted() {
        val context = appContext ?: return
        if (!NekoAds.adsEnabled) return
        if (NekoAds.initializationState != NekoAds.InitializationState.Ready) return
        if (_promptVisible.value || showing) return
        if (isSkippedToday(context)) return
        if (Random.nextFloat() >= SHOW_PROBABILITY) return
        _promptVisible.value = true
    }

    fun declinePrompt() {
        _promptVisible.value = false
    }

    fun skipForToday() {
        appContext?.let { context ->
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SKIP_DATE, todayKey())
                .apply()
        }
        _promptVisible.value = false
    }

    fun dismissPrompt() {
        _promptVisible.value = false
    }

    fun show(activity: Activity) {
        _promptVisible.value = false
        if (!NekoAds.adsEnabled || showing || activity.isFinishing) return
        showing = true

        val request = HJInterstitialAdRequest(
            PLACEMENT_ID,
            null,
            emptyMap(),
        )
        val listener = object : HJOnAdsSdkInterstitialListener {
            override fun onInterstitialAdLoadSuccess(placementId: String) {
                mainHandler.post {
                    val ad = currentAd ?: return@post
                    if (!ad.isReady() || activity.isFinishing) {
                        destroyCurrentAd()
                        return@post
                    }
                    currentAdLoaded = true
                    runCatching {
                        ad.show(activity, HashMap<String, Any>())
                    }.onFailure {
                        Log.e("NekoInterstitialAds", "插屏广告展示异常", it)
                        destroyCurrentAd()
                    }
                }
            }

            override fun onInterstitialAdLoadError(error: HJAdError, placementId: String) {
                Log.w(
                    "NekoInterstitialAds",
                    "插屏广告加载失败: ${error.code} ${error.msg}",
                )
                mainHandler.post { destroyCurrentAd() }
            }

            override fun onInterstitialAdPlayStart() = Unit

            override fun onInterstitialAdPlayEnd() = Unit

            override fun onInterstitialAdClicked() = Unit

            override fun onInterstitialAdClosed() {
                mainHandler.post { destroyCurrentAd() }
            }

            override fun onInterstitialAdPlayError(error: HJAdError, placementId: String) {
                Log.w(
                    "NekoInterstitialAds",
                    "插屏广告播放失败: ${error.code} ${error.msg}",
                )
                mainHandler.post { destroyCurrentAd() }
            }
        }

        try {
            val ad = HJAdsSdkInterstitial(activity, request, listener)
            currentAd = ad
            ad.loadAd()
        } catch (e: Exception) {
            Log.e("NekoInterstitialAds", "创建插屏广告失败", e)
            destroyCurrentAd()
        }
    }

    fun release() {
        mainHandler.post { destroyCurrentAd() }
    }

    private fun destroyCurrentAd() {
        val ad = currentAd
        val loaded = currentAdLoaded
        currentAd = null
        currentAdLoaded = false
        showing = false
        if (loaded) {
            runCatching { ad?.destroy() }
        }
    }

    private fun isSkippedToday(context: Context): Boolean {
        val skipDate = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SKIP_DATE, null)
        return skipDate == todayKey()
    }

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}

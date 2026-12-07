package com.neko.music.ads

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hzhj.openads.HJAdsSdk
import com.mobads.vivatb.WindMillAd
import com.neko.music.BuildConfig
import com.neko.music.debug.NekoLog as Log

/**
 * 灰鲸聚合广告入口。
 *
 * 只有用户同意隐私政策后，[initialize] 才会被调用；初始化失败时首页直接跳过广告，
 * 不阻塞启动、登录和音乐播放等主流程。
 */
object NekoAds {
    private const val PREFS_NAME = "ad_preferences"
    private const val KEY_ADS_ENABLED = "ads_enabled"
    private const val APP_ID = "251472"
    const val HOME_BANNER_PLACEMENT_ID = "1626325454940234"

    enum class InitializationState {
        Idle,
        Initializing,
        Ready,
        Failed,
    }

    var initializationState by mutableStateOf(InitializationState.Idle)
        private set

    var adsEnabled by mutableStateOf(true)
        private set

    private var initializationStarted = false
    private val mainHandler = Handler(Looper.getMainLooper())

    fun loadPreferences(context: Context) {
        adsEnabled = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ADS_ENABLED, true)
    }

    fun setAdsEnabled(context: Context, enabled: Boolean) {
        adsEnabled = enabled
        if (!enabled) {
            NekoInterstitialAds.dismissPrompt()
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ADS_ENABLED, enabled)
            .apply()

        if (enabled &&
            (initializationState == InitializationState.Idle ||
                initializationState == InitializationState.Failed)
        ) {
            initializationStarted = false
            val application = context.applicationContext as? Application ?: return
            initialize(application)
        }
    }

    fun initialize(application: Application) {
        if (!adsEnabled) return
        if (initializationStarted) return
        initializationStarted = true
        initializationState = InitializationState.Initializing

        try {
            val ads = HJAdsSdk.sharedAds()
            ads.setAdult(true)
            // 默认请求非个性化广告；后续如增加广告偏好开关，再由用户主动开启。
            ads.setPersonalizedAdvertisingOn(false)
            ads.setDebugEnable(BuildConfig.DEBUG)
            ads.setWindMillAdInitListener(
                object : WindMillAd.WindMillAdInitListener {
                    override fun onInitSuccess() {
                        mainHandler.post {
                            initializationState = InitializationState.Ready
                            Log.i("NekoAds", "聚合广告初始化成功")
                        }
                    }

                    override fun onInitFailed(code: Int, message: String?) {
                        mainHandler.post {
                            initializationState = InitializationState.Failed
                            Log.e("NekoAds", "聚合广告初始化失败: $code $message")
                        }
                    }
                },
            )
            ads.startWithAppId(application, APP_ID)
        } catch (e: Exception) {
            initializationState = InitializationState.Failed
            Log.e("NekoAds", "聚合广告初始化异常", e)
        }
    }
}

package com.neko.music.ads

import android.app.Activity
import android.os.Handler
import android.os.Looper
import com.hzhj.openads.HJAdsSdkReward
import com.hzhj.openads.HJRewardVerify
import com.hzhj.openads.domain.HJAdError
import com.hzhj.openads.listener.HJOnAdsSdkRewardListener
import com.hzhj.openads.req.HJRewardAdRequest
import com.neko.music.debug.NekoLog as Log

/**
 * VIP 页激励视频。
 *
 * [userId] 会通过广告请求回传给灰鲸服务端，奖励由 wk 的服务端回调发放；
 * 客户端不直接修改会员到期时间。
 */
object NekoRewardVideo {
    private const val PLACEMENT_ID = "2851833430266794"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var requestSerial = 0L
    private var activeRequest = 0L
    private var currentAd: HJAdsSdkReward? = null
    private var showing = false
    private var rewardDispatched = false

    fun show(
        activity: Activity,
        userId: String?,
        onRewarded: () -> Unit,
        onClosed: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!NekoAds.adsEnabled) {
            onError("广告已被关闭")
            return
        }
        if (NekoAds.initializationState != NekoAds.InitializationState.Ready) {
            onError("广告 SDK 尚未准备好")
            return
        }
        if (showing || activity.isFinishing || activity.isDestroyed) {
            onError("激励视频正在展示或页面已关闭")
            return
        }
        showing = true
        val requestId = ++requestSerial
        activeRequest = requestId

        val listener = object : HJOnAdsSdkRewardListener {
            override fun onVideoAdLoadSuccess(placementId: String) {
                mainHandler.post {
                    if (activeRequest != requestId) return@post
                    val ad = currentAd ?: return@post
                    if (!ad.isReady() || activity.isFinishing || activity.isDestroyed) {
                        fail("激励视频未准备好", onError)
                        return@post
                    }
                    runCatching {
                        ad.show(activity, HashMap<String, Any>())
                    }.onFailure {
                        Log.e("NekoRewardVideo", "激励视频展示异常", it)
                        fail("激励视频展示失败", onError)
                    }
                }
            }

            override fun onVideoAdLoadError(error: HJAdError, placementId: String) {
                Log.w(
                    "NekoRewardVideo",
                    "激励视频加载失败: ${error.code} ${error.msg}",
                )
                mainHandler.post {
                    if (activeRequest != requestId) return@post
                    fail("激励视频加载失败", onError)
                }
            }

            override fun onVideoAdPlayStart() = Unit

            override fun onVideoAdPlayEnd() = Unit

            override fun onVideoAdClicked() = Unit

            override fun onVideoRewarded(transId: String, rewardVerify: HJRewardVerify) {
                Log.i("NekoRewardVideo", "激励视频完成 transId=$transId")
                if (rewardVerify.isReward) {
                    mainHandler.post {
                        if (activeRequest != requestId) return@post
                        if (!rewardDispatched) {
                            rewardDispatched = true
                            onRewarded()
                        }
                    }
                } else {
                    val detail = rewardVerify.errorMsg ?: rewardVerify.errorCode ?: "奖励校验失败"
                    mainHandler.post {
                        if (activeRequest != requestId) return@post
                        fail(detail, onError)
                    }
                }
            }

            override fun onVideoAdClosed() {
                mainHandler.post {
                    if (activeRequest != requestId) return@post
                    cleanup()
                    onClosed()
                }
            }

            override fun onVideoAdPlayError(error: HJAdError, placementId: String) {
                Log.w(
                    "NekoRewardVideo",
                    "激励视频播放失败: ${error.code} ${error.msg}",
                )
                mainHandler.post {
                    if (activeRequest != requestId) return@post
                    fail("激励视频播放失败", onError)
                }
            }
        }

        try {
            val ad = HJAdsSdkReward(
                activity,
                HJRewardAdRequest(PLACEMENT_ID, userId, emptyMap()),
                listener,
            )
            currentAd = ad
            if (ad.isReady()) {
                ad.show(activity, HashMap<String, Any>())
            } else {
                ad.loadAd()
            }
        } catch (e: Exception) {
            Log.e("NekoRewardVideo", "创建激励视频失败", e)
            fail("激励视频初始化失败", onError)
        }
    }

    fun release() {
        mainHandler.post {
            activeRequest = 0L
            cleanup()
        }
    }

    private fun fail(message: String, onError: (String) -> Unit) {
        cleanup()
        onError(message)
    }

    private fun cleanup() {
        val ad = currentAd
        activeRequest = 0L
        currentAd = null
        showing = false
        rewardDispatched = false
        runCatching { ad?.destroy() }
    }
}

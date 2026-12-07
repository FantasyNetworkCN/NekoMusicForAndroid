package com.neko.music.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.hzhj.openads.HJAdsSdkBanner
import com.hzhj.openads.domain.HJAdError
import com.hzhj.openads.listener.HJOnAdsSdkBannerListener
import com.hzhj.openads.req.HJBannerAdRequest
import com.neko.music.debug.NekoLog as Log

/**
 * 页面内 Banner 广告。
 *
 * 广告未加载或加载失败时高度为 0，不占用首页内容空间；离开首页时立即销毁广告对象，
 * 避免 Banner 自动刷新在后台继续进行。
 */
@Composable
fun NekoBannerAd(
    modifier: Modifier = Modifier,
    placementId: String = NekoAds.HOME_BANNER_PLACEMENT_ID,
) {
    if (!NekoAds.adsEnabled) return
    if (NekoAds.initializationState != NekoAds.InitializationState.Ready) return

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    var visible by remember { mutableStateOf(false) }
    val holder = remember { BannerHolder() }

    Column(modifier = modifier) {
        if (visible) {
            Spacer(modifier = Modifier.height(12.dp))
        }
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (visible) 50.dp else 0.dp),
            factory = { viewContext ->
                FrameLayout(viewContext).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    holder.container = this

                    val adView = HJAdsSdkBanner(
                        activity,
                        object : HJOnAdsSdkBannerListener {
                            override fun onAdLoadSuccess(placementId: String) {
                                activity.runOnUiThread {
                                    if (holder.disposed) return@runOnUiThread
                                    val currentBanner = holder.banner ?: return@runOnUiThread
                                    val currentContainer = holder.container ?: return@runOnUiThread
                                    if (currentBanner.isReady()) {
                                        holder.loaded = true
                                        currentBanner.showAd(
                                            currentContainer,
                                            FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                Gravity.CENTER,
                                            ),
                                        )
                                        visible = true
                                    }
                                }
                            }

                            override fun onAdLoadError(error: HJAdError, placementId: String) {
                                activity.runOnUiThread {
                                    if (holder.disposed || holder.banner == null) {
                                        return@runOnUiThread
                                    }
                                    holder.loaded = false
                                    visible = false
                                    Log.w(
                                        "HomeBannerAd",
                                        "Banner 加载失败: ${error.code} ${error.msg}",
                                    )
                                }
                            }

                            override fun onAdShown() = Unit

                            override fun onAdClicked() = Unit

                            override fun onAdClosed() {
                                activity.runOnUiThread {
                                    if (holder.disposed) return@runOnUiThread
                                    visible = false
                                    holder.container?.removeAllViews()
                                }
                            }

                            override fun onAdAutoRefreshed() = Unit

                            override fun onAdAutoRefreshFail(
                                error: HJAdError,
                                placementId: String,
                            ) {
                                Log.w(
                                    "HomeBannerAd",
                                    "Banner 刷新失败: ${error.code} ${error.msg}",
                                )
                            }
                        },
                    )
                    holder.banner = adView
                    adView.loadAd(
                        HJBannerAdRequest(
                            placementId,
                            null,
                            emptyMap(),
                        ),
                    )
                }
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            holder.disposed = true
            val currentBanner = holder.banner
            holder.banner = null
            if (holder.loaded) {
                currentBanner?.destroy()
            }
            holder.container?.removeAllViews()
            holder.container = null
        }
    }
}

private class BannerHolder {
    var banner: HJAdsSdkBanner? = null
    var container: FrameLayout? = null
    var loaded = false
    var disposed = false
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

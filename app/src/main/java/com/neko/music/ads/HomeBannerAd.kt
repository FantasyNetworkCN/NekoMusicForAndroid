package com.neko.music.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.view.Gravity
import android.view.View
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
import com.qq.e.comm.compliance.ApkDownloadComplianceInterface
import com.qq.e.comm.compliance.DownloadConfirmCallBack
import com.qq.e.comm.compliance.DownloadConfirmListener
import com.hzhj.openads.HJAdsSdkBanner
import com.hzhj.openads.domain.HJAdError
import com.hzhj.openads.listener.HJOnAdsSdkBannerListener
import com.hzhj.openads.req.HJBannerAdRequest
import com.neko.music.debug.NekoLog as Log

/**
 * 首页 Banner 广告。
 *
 * 广告未加载或加载失败时高度为 0，不占用首页内容空间；离开首页时立即销毁广告对象，
 * 避免 Banner 自动刷新在后台继续进行。
 */
@Composable
fun HomeBannerAd(modifier: Modifier = Modifier) {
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
                                    val currentBanner = holder.banner ?: return@runOnUiThread
                                    val currentContainer = holder.container ?: return@runOnUiThread
                                    if (currentBanner.isReady()) {
                                        currentBanner.showAd(
                                            currentContainer,
                                            FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                Gravity.CENTER,
                                            ),
                                        )
                                        blockAdDownloads(currentContainer)
                                        visible = true
                                    }
                                }
                            }

                            override fun onAdLoadError(error: HJAdError, placementId: String) {
                                activity.runOnUiThread {
                                    if (holder.banner == null) return@runOnUiThread
                                    visible = false
                                    Log.w(
                                        "HomeBannerAd",
                                        "Banner 加载失败: ${error.code} ${error.msg}",
                                    )
                                }
                            }

                            override fun onAdShown() {
                                activity.runOnUiThread {
                                    holder.container?.let(::blockAdDownloads)
                                }
                            }

                            override fun onAdClicked() {
                                activity.runOnUiThread {
                                    holder.container?.let(::blockAdDownloads)
                                }
                            }

                            override fun onAdClosed() {
                                activity.runOnUiThread {
                                    visible = false
                                    holder.container?.removeAllViews()
                                }
                            }

                            override fun onAdAutoRefreshed() {
                                activity.runOnUiThread {
                                    holder.container?.let(::blockAdDownloads)
                                }
                            }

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
                            NekoAds.HOME_BANNER_PLACEMENT_ID,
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
            holder.banner?.destroy()
            holder.banner = null
            holder.container?.removeAllViews()
            holder.container = null
        }
    }
}

private class BannerHolder {
    var banner: HJAdsSdkBanner? = null
    var container: FrameLayout? = null
}

private object CancelAdDownloadListener : DownloadConfirmListener {
    override fun onDownloadConfirm(
        activity: Activity,
        scenes: Int,
        url: String,
        callBack: DownloadConfirmCallBack,
    ) {
        callBack.onCancel()
    }
}

/**
 * 广点通 Banner 可能投放应用下载广告。通过公开的下载确认接口统一取消，
 * 保留广告展示，但不允许广告下载或安装推广应用。
 */
private fun blockAdDownloads(root: View) {
    if (root is ApkDownloadComplianceInterface) {
        root.setDownloadConfirmListener(CancelAdDownloadListener)
    }
    if (root is ViewGroup) {
        for (index in 0 until root.childCount) {
            blockAdDownloads(root.getChildAt(index))
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

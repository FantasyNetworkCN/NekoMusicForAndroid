package com.neko.music.ui.screens

import com.neko.music.ui.icons.NekoIcon

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import com.neko.music.R
import com.neko.music.ui.components.SkeletonBlock
import com.neko.music.ui.components.rememberSkeletonPulse
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.alpha

/**
 * 在应用内加载 ZPay / 支付宝 H5 收银台，拦截 weixin://、alipays:// 并拉起对应 App。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun VipPayWebScreen(
    url: String,
    title: String,
    onClose: () -> Unit,
    onPaymentAppLaunched: () -> Unit = onClose
) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(10f)
            .background(MaterialTheme.colorScheme.background)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            NekoIcon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    actions = {
                        IconButton(onClick = onClose) {
                            NekoIcon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadsImagesAutomatically = true
                            settings.userAgentString =
                                "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 " +
                                    "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    loading = false
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val target = request?.url?.toString() ?: return false
                                    return handlePaymentRedirect(context, target, onPaymentAppLaunched)
                                }

                                @Deprecated("Deprecated in Java")
                                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                                    if (url == null) return false
                                    return handlePaymentRedirect(context, url, onPaymentAppLaunched)
                                }
                            }
                            loadUrl(url)
                        }
                    }
                )
                if (loading) {
                    VipPayWebSkeleton(modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun VipPayWebSkeleton(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val pulse = rememberSkeletonPulse()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .alpha(pulse),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SkeletonBlock(
            modifier = Modifier
                .fillMaxWidth(0.46f)
                .height(24.dp),
            color = color,
            corner = 7.dp,
        )
        SkeletonBlock(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp),
            color = color,
            corner = 18.dp,
        )
        repeat(3) { index ->
            SkeletonBlock(
                modifier = Modifier
                    .fillMaxWidth(if (index == 2) 0.62f else 0.88f)
                    .height(12.dp),
                color = color,
                corner = 4.dp,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        SkeletonBlock(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            color = color,
            corner = 24.dp,
        )
    }
}

private fun handlePaymentRedirect(
    context: android.content.Context,
    url: String,
    onLaunched: () -> Unit
): Boolean {
    val lower = url.lowercase()
    val isAppScheme = lower.startsWith("weixin://") ||
        lower.startsWith("wxp://") ||
        lower.startsWith("alipays://") ||
        lower.startsWith("alipay://") ||
        lower.startsWith("intent://")
    if (!isAppScheme) {
        return false
    }
    return try {
        if (lower.startsWith("intent://")) {
            val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } else {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        onLaunched()
        true
    } catch (_: Exception) {
        false
    }
}

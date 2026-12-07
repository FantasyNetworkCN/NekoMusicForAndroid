package com.neko.music.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.neko.music.ui.icons.NekoIcon

import androidx.compose.foundation.Image
import com.neko.music.ui.theme.isAppDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.neko.music.R
import com.neko.music.ads.NekoAds
import com.neko.music.ads.NekoRewardVideo
import com.neko.music.data.api.PlaylistApi
import com.neko.music.data.api.VipApi
import com.neko.music.data.api.VipPricingItem
import com.neko.music.data.manager.TokenManager
import com.neko.music.ui.components.GlassSurface
import com.neko.music.ui.components.LiquidGlassDefaults
import com.neko.music.ui.components.LiquidGlassPanel
import com.neko.music.ui.components.LocalLiquidLayerBackdrop
import com.neko.music.ui.components.NekoAdaptivePageContent
import com.neko.music.ui.components.NekoInlineSkeleton
import com.neko.music.ui.components.SkeletonBlock
import com.neko.music.ui.components.rememberSkeletonPulse
import androidx.compose.ui.draw.alpha
import com.neko.music.ui.components.VipPill
import com.neko.music.ui.components.PlaylistPageDarkTintOverlay
import com.neko.music.ui.components.rememberLiquidPageBackdrop
import com.neko.music.ui.components.AppPageBackgroundImage
import com.neko.music.ui.theme.RoseRed
import com.neko.music.util.PayLauncher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VipScreen(
    token: String,
    onBackClick: () -> Unit,
    onVipStatusUpdated: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokenManager = remember { TokenManager(context) }
    val vipApi = remember(token) { VipApi(token) }

    var loading by remember { mutableStateOf(true) }
    var payingId by remember { mutableStateOf<Int?>(null) }
    var items by remember { mutableStateOf<List<VipPricingItem>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isVip by remember { mutableStateOf(tokenManager.isVip()) }
    var vipExpiresAt by remember { mutableStateOf(tokenManager.getVipExpiresAt()) }
    var payWeb by remember { mutableStateOf<Pair<String, String>?>(null) }
    var rewardLoading by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { NekoRewardVideo.release() }
    }

    val scheme = MaterialTheme.colorScheme
    val isDarkTheme = isAppDarkTheme()
    val pageBackdrop = rememberLiquidPageBackdrop(scheme.background)
    val heroGlass = LiquidGlassDefaults.vipCenterHero
    val pricingGlass = LiquidGlassDefaults.vipCenterPricingCard
    val listBottomInset = LiquidGlassDefaults.vipCenterListBottomInsetDp

    LaunchedEffect(token) {
        loading = true
        errorMessage = null
        val env = vipApi.fetchPricing()
        loading = false
        if (env.success) {
            items = env.data.sortedBy { it.sortOrder }
        } else {
            errorMessage = env.message.ifBlank { context.getString(R.string.vip_pricing_load_failed) }
        }
    }

    LaunchedEffect(token) {
        val pl = PlaylistApi(token, context).getMyPlaylists()
        if (pl.success) {
            tokenManager.updateVipStatus(pl.isVip, pl.vipExpiresAt)
            isVip = pl.isVip
            vipExpiresAt = pl.vipExpiresAt
            onVipStatusUpdated()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
        ) {
            AppPageBackgroundImage(
                modifier = Modifier.fillMaxSize(),
            )
            PlaylistPageDarkTintOverlay(enabled = isDarkTheme)
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentColor = if (isDarkTheme) Color(0xFFF0F0F5) else scheme.onSurface,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.vip_center_title),
                            fontWeight = FontWeight.Bold,
                            color = if (isDarkTheme) {
                                Color(0xFFF0F0F5).copy(alpha = 0.95f)
                            } else {
                                scheme.onSurface
                            }
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            NekoIcon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                                tint = if (isDarkTheme) {
                                    Color(0xFFB8B8D1).copy(alpha = 0.9f)
                                } else {
                                    scheme.onSurface
                                }
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent
                    )
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                CompositionLocalProvider(LocalLiquidLayerBackdrop provides pageBackdrop) {
                    NekoAdaptivePageContent {
                    when {
                        loading -> {
                            VipSkeleton(
                                modifier = Modifier.fillMaxSize(),
                                isDarkTheme = isDarkTheme,
                                heroGlass = heroGlass,
                                pricingGlass = pricingGlass,
                                listBottomInset = listBottomInset,
                            )
                        }

                        errorMessage != null -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(errorMessage!!, color = MaterialTheme.colorScheme.error)
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(onClick = {
                                    scope.launch {
                                        loading = true
                                        errorMessage = null
                                        val env = vipApi.fetchPricing()
                                        loading = false
                                        if (env.success) {
                                            items = env.data.sortedBy { it.sortOrder }
                                        } else {
                                            errorMessage = env.message.ifBlank {
                                                context.getString(R.string.vip_pricing_load_failed)
                                            }
                                        }
                                    }
                                }) {
                                    Text(stringResource(R.string.retry))
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 16.dp,
                                    bottom = listBottomInset
                                ),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                item {
                                    VipStatusHeroCard(
                                        isVip = isVip,
                                        vipExpiresAt = vipExpiresAt,
                                        isDarkTheme = isDarkTheme,
                                        glass = heroGlass
                                    )
                                }
                                if (NekoAds.adsEnabled) {
                                    item {
                                        VipRewardAdCard(
                                            loading = rewardLoading,
                                            enabled = NekoAds.initializationState ==
                                                NekoAds.InitializationState.Ready,
                                            isDarkTheme = isDarkTheme,
                                            glass = heroGlass,
                                            onClick = {
                                                val activity = context.findActivity()
                                                val userId = tokenManager.getUserId()
                                                    .takeIf { it > 0 }
                                                    ?.toString()
                                                if (activity == null || userId == null) {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        context.getString(
                                                            R.string.vip_reward_account_unavailable
                                                        ),
                                                        android.widget.Toast.LENGTH_LONG,
                                                    ).show()
                                                } else {
                                                    rewardLoading = true
                                                    NekoRewardVideo.show(
                                                        activity = activity,
                                                        userId = userId,
                                                        onRewarded = {
                                                            android.widget.Toast.makeText(
                                                                context,
                                                                context.getString(
                                                                    R.string.vip_reward_completed
                                                                ),
                                                                android.widget.Toast.LENGTH_LONG,
                                                            ).show()
                                                            val previousExpires = vipExpiresAt
                                                            scope.launch {
                                                                repeat(5) {
                                                                    delay(1_000)
                                                                    val pl = PlaylistApi(
                                                                        token,
                                                                        context,
                                                                    ).getMyPlaylists()
                                                                    if (pl.success) {
                                                                        tokenManager.updateVipStatus(
                                                                            pl.isVip,
                                                                            pl.vipExpiresAt,
                                                                        )
                                                                        isVip = pl.isVip
                                                                        vipExpiresAt = pl.vipExpiresAt
                                                                        onVipStatusUpdated()
                                                                        if (vipExpiresAt != previousExpires) {
                                                                            return@launch
                                                                        }
                                                                    }
                                                                }
                                                                android.widget.Toast.makeText(
                                                                    context,
                                                                    context.getString(
                                                                        R.string.vip_reward_pending
                                                                    ),
                                                                    android.widget.Toast.LENGTH_LONG,
                                                                ).show()
                                                            }
                                                        },
                                                        onClosed = { rewardLoading = false },
                                                        onError = {
                                                            rewardLoading = false
                                                            android.widget.Toast.makeText(
                                                                context,
                                                                context.getString(
                                                                    R.string.vip_reward_unavailable
                                                                ),
                                                                android.widget.Toast.LENGTH_LONG,
                                                            ).show()
                                                        },
                                                    )
                                                }
                                            },
                                        )
                                    }
                                }
                                item {
                                    Text(
                                        text = stringResource(R.string.vip_choose_plan),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDarkTheme) {
                                            Color(0xFFF0F0F5).copy(alpha = 0.92f)
                                        } else {
                                            scheme.onSurface
                                        },
                                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                                    )
                                }
                                items(items, key = { it.id }) { item ->
                                    VipPricingCard(
                                        item = item,
                                        paying = payingId == item.id,
                                        isDarkTheme = isDarkTheme,
                                        glass = pricingGlass,
                                        onPay = { payType ->
                                            scope.launch {
                                                payingId = item.id
                                                val res = vipApi.createPayOrder(item.id, payType)
                                                payingId = null
                                                if (res.success && res.data != null) {
                                                    when (
                                                        val outcome = PayLauncher.launch(
                                                            context,
                                                            payType,
                                                            res.data
                                                        )
                                                    ) {
                                                        is PayLauncher.PayLaunchOutcome.Ok -> { }
                                                        is PayLauncher.PayLaunchOutcome.OpenWeb -> {
                                                            val title = if (payType == "wxpay") {
                                                                context.getString(R.string.vip_pay_wechat)
                                                            } else {
                                                                context.getString(R.string.vip_pay_alipay)
                                                            }
                                                            payWeb = outcome.url to title
                                                        }
                                                        is PayLauncher.PayLaunchOutcome.Fail -> {
                                                            val msg = when (outcome.reason) {
                                                                "wechat_missing" ->
                                                                    context.getString(R.string.vip_wechat_not_installed)
                                                                "wechat_failed", "alipay_failed" ->
                                                                    context.getString(R.string.vip_pay_launch_failed)
                                                                "empty" -> context.getString(R.string.vip_pay_no_url)
                                                                else -> context.getString(R.string.vip_pay_launch_failed)
                                                            }
                                                            android.widget.Toast.makeText(
                                                                context,
                                                                msg,
                                                                android.widget.Toast.LENGTH_LONG
                                                            ).show()
                                                        }
                                                    }
                                                } else {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        res.message
                                                            ?: context.getString(R.string.vip_pay_create_failed),
                                                        android.widget.Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
        }

        payWeb?.let { (webUrl, webTitle) ->
            VipPayWebScreen(
                url = webUrl,
                title = webTitle,
                onClose = { payWeb = null },
                onPaymentAppLaunched = { payWeb = null }
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun VipRewardAdCard(
    loading: Boolean,
    enabled: Boolean,
    isDarkTheme: Boolean,
    glass: LiquidGlassPanel,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val accent = Color(0xFFFFB300)
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        backgroundAlpha = glass.tint.background(isDarkTheme),
        borderAlpha = glass.tint.border(isDarkTheme),
        highlightAlpha = glass.tint.highlight(isDarkTheme),
        liquidBlur = glass.liquid.blur,
        liquidLensHeight = glass.liquid.lensHeight,
        liquidLensAmount = glass.liquid.lensAmount,
        borderColor = accent.copy(alpha = if (isDarkTheme) 0.5f else 0.35f),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = stringResource(R.string.vip_reward_title),
                color = if (isDarkTheme) Color(0xFFFFE7A3) else scheme.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.vip_reward_subtitle),
                color = if (isDarkTheme) Color(0xFFB8B8D1) else scheme.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onClick,
                enabled = enabled && !loading,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color(0xFF3A2700),
                ),
            ) {
                if (loading) {
                    NekoInlineSkeleton(
                        width = 96.dp,
                        height = 10.dp,
                        color = Color(0xFF3A2700),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.vip_reward_watch),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun VipSkeleton(
    modifier: Modifier,
    isDarkTheme: Boolean,
    heroGlass: LiquidGlassPanel,
    pricingGlass: LiquidGlassPanel,
    listBottomInset: androidx.compose.ui.unit.Dp,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val pulse = rememberSkeletonPulse()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            bottom = listBottomInset,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                backgroundAlpha = heroGlass.tint.background(isDarkTheme),
                borderAlpha = heroGlass.tint.border(isDarkTheme),
                highlightAlpha = heroGlass.tint.highlight(isDarkTheme),
                liquidBlur = heroGlass.liquid.blur,
                liquidLensHeight = heroGlass.liquid.lensHeight,
                liquidLensAmount = heroGlass.liquid.lensAmount,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                        .alpha(pulse),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .height(18.dp),
                        color = color,
                        corner = 6.dp,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .height(13.dp),
                        color = color,
                        corner = 4.dp,
                    )
                }
            }
        }
        item {
            SkeletonBlock(
                modifier = Modifier
                    .padding(start = 4.dp, bottom = 4.dp)
                    .width(120.dp)
                    .height(16.dp)
                    .alpha(pulse),
                color = color,
                corner = 5.dp,
            )
        }
        items(2) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                backgroundAlpha = pricingGlass.tint.background(isDarkTheme),
                borderAlpha = pricingGlass.tint.border(isDarkTheme),
                highlightAlpha = pricingGlass.tint.highlight(isDarkTheme),
                liquidBlur = pricingGlass.liquid.blur,
                liquidLensHeight = pricingGlass.liquid.lensHeight,
                liquidLensAmount = pricingGlass.liquid.lensAmount,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                        .alpha(pulse),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SkeletonBlock(
                            modifier = Modifier
                                .width(96.dp)
                                .height(18.dp),
                            color = color,
                            corner = 5.dp,
                        )
                        SkeletonBlock(
                            modifier = Modifier
                                .width(62.dp)
                                .height(22.dp),
                            color = color,
                            corner = 6.dp,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        repeat(2) {
                            SkeletonBlock(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp),
                                color = color,
                                corner = 12.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VipStatusHeroCard(
    isVip: Boolean,
    vipExpiresAt: String?,
    isDarkTheme: Boolean,
    glass: LiquidGlassPanel
) {
    val shape = RoundedCornerShape(20.dp)
    val scheme = MaterialTheme.colorScheme

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        backgroundAlpha = glass.tint.background(isDarkTheme),
        borderAlpha = glass.tint.border(isDarkTheme),
        highlightAlpha = glass.tint.highlight(isDarkTheme),
        liquidBlur = glass.liquid.blur,
        liquidLensHeight = glass.liquid.lensHeight,
        liquidLensAmount = glass.liquid.lensAmount,
        borderColor = if (isVip) {
            Color(0xFFFFB300).copy(alpha = if (isDarkTheme) 0.45f else 0.35f)
        } else {
            if (isDarkTheme) Color.White else scheme.outline
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isVip) {
                            stringResource(R.string.vip_status_active)
                        } else {
                            stringResource(R.string.vip_open_membership)
                        },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDarkTheme) {
                            Color(0xFFF0F0F5).copy(alpha = 0.95f)
                        } else {
                            scheme.onSurface
                        }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val exp = vipExpiresAt?.take(10)?.takeIf { it.length == 10 }
                    Text(
                        text = when {
                            isVip && exp != null -> stringResource(R.string.vip_status_expires, exp)
                            isVip -> stringResource(R.string.vip_member_benefits)
                            else -> stringResource(R.string.vip_non_member_benefits)
                        },
                        fontSize = 13.sp,
                        color = if (isDarkTheme) {
                            Color(0xFFB8B8D1).copy(alpha = 0.85f)
                        } else {
                            scheme.onSurfaceVariant
                        },
                        lineHeight = 18.sp
                    )
                }
                VipPill(isVip = isVip, onClick = { })
            }
        }
    }
}

@Composable
private fun VipPricingCard(
    item: VipPricingItem,
    paying: Boolean,
    isDarkTheme: Boolean,
    glass: LiquidGlassPanel,
    onPay: (String) -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val scheme = MaterialTheme.colorScheme
    val label = buildString {
        if (item.months > 0) append(item.months).append(stringResource(R.string.vip_months_suffix))
        if (item.days > 0) append(item.days).append(stringResource(R.string.vip_days_suffix))
    }.ifBlank { stringResource(R.string.vip_plan_default) }

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        backgroundAlpha = glass.tint.background(isDarkTheme),
        borderAlpha = glass.tint.border(isDarkTheme),
        highlightAlpha = glass.tint.highlight(isDarkTheme),
        liquidBlur = glass.liquid.blur,
        liquidLensHeight = glass.liquid.lensHeight,
        liquidLensAmount = glass.liquid.lensAmount,
        borderColor = if (isDarkTheme) Color.White else scheme.outline
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    label,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isDarkTheme) {
                        Color(0xFFF0F0F5).copy(alpha = 0.95f)
                    } else {
                        scheme.onSurface
                    },
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(R.string.vip_price_yuan, item.priceYuan),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    color = RoseRed
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onPay("alipay") },
                    enabled = !paying,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RoseRed)
                ) {
                    if (paying) {
                        NekoInlineSkeleton(
                            width = 72.dp,
                            height = 10.dp,
                            color = Color.White,
                        )
                    } else {
                        Text(stringResource(R.string.vip_pay_alipay))
                    }
                }
                OutlinedButton(
                    onClick = { onPay("wxpay") },
                    enabled = !paying,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.vip_pay_wechat))
                }
            }
        }
    }
}

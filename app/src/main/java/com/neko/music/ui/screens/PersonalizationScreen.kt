package com.neko.music.ui.screens

import com.neko.music.ui.icons.NekoIcon
import com.neko.music.ui.icons.NekoSymbol
import com.neko.music.ui.icons.NekoSymbolIcon

import android.app.Activity
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.neko.music.R
import com.neko.music.config.AppConfig
import com.neko.music.data.manager.AppBackgroundKind
import com.neko.music.data.manager.AppPageBackgroundStore
import com.neko.music.ui.components.AppPageBackgroundImage
import com.neko.music.ui.components.LiquidGlassSlider
import com.neko.music.ui.components.LiquidGlassUiScale
import com.neko.music.ui.components.LocalLiquidLayerBackdrop
import com.neko.music.ui.components.NekoAdaptivePageContent
import com.neko.music.ui.components.NekoOverlaySkeleton
import com.neko.music.ui.components.PlaylistPageDarkTintOverlay
import com.neko.music.ui.components.isLiquidGlassEffectActive
import com.neko.music.ui.components.rememberLiquidPageBackdrop
import com.neko.music.ui.theme.RoseRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonalizationScreen(
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    }
    var themeMode by remember {
        mutableStateOf(
            prefs.getString(AppConfig.PrefConfig.KEY_THEME, AppConfig.PrefConfig.DEFAULT_THEME)
                ?: AppConfig.PrefConfig.DEFAULT_THEME
        )
    }
    var useDynamicColor by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppConfig.PrefConfig.KEY_DYNAMIC_COLOR,
                AppConfig.PrefConfig.DEFAULT_DYNAMIC_COLOR
            )
        )
    }

    var liquidHardwareEffects by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LIQUID_GLASS_HARDWARE_EFFECTS,
                AppConfig.PrefConfig.DEFAULT_LIQUID_GLASS_HARDWARE_EFFECTS
            )
        )
    }
    var hideCustomBackgroundInMaterial3 by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppConfig.PrefConfig.KEY_HIDE_CUSTOM_BACKGROUND_IN_MATERIAL3,
                AppConfig.PrefConfig.DEFAULT_HIDE_CUSTOM_BACKGROUND_IN_MATERIAL3,
            )
        )
    }

    var liqTint by remember {
        mutableFloatStateOf(
            prefs.getFloat(
                AppConfig.PrefConfig.KEY_LIQUID_GLASS_TINT,
                AppConfig.PrefConfig.DEFAULT_LIQUID_GLASS_STRENGTH
            ).coerceIn(LiquidGlassUiScale.StrengthMin, LiquidGlassUiScale.StrengthMax)
        )
    }
    var liqBlur by remember {
        mutableFloatStateOf(
            prefs.getFloat(
                AppConfig.PrefConfig.KEY_LIQUID_GLASS_BLUR,
                AppConfig.PrefConfig.DEFAULT_LIQUID_GLASS_STRENGTH
            ).coerceIn(LiquidGlassUiScale.StrengthMin, LiquidGlassUiScale.StrengthMax)
        )
    }
    var liqLensH by remember {
        mutableFloatStateOf(
            prefs.getFloat(
                AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_HEIGHT,
                AppConfig.PrefConfig.DEFAULT_LIQUID_GLASS_STRENGTH
            ).coerceIn(LiquidGlassUiScale.StrengthMin, LiquidGlassUiScale.StrengthMax)
        )
    }
    var liqLensA by remember {
        mutableFloatStateOf(
            prefs.getFloat(
                AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_AMOUNT,
                AppConfig.PrefConfig.DEFAULT_LIQUID_GLASS_STRENGTH
            ).coerceIn(LiquidGlassUiScale.StrengthMin, LiquidGlassUiScale.StrengthMax)
        )
    }

    val isDarkChrome = com.neko.music.ui.theme.resolveAppDarkTheme(themeMode, isSystemInDarkTheme())
    val scheme = MaterialTheme.colorScheme
    val pageBackdrop = rememberLiquidPageBackdrop(scheme.background)
    val scope = rememberCoroutineScope()
    var customBackgroundByKind by remember {
        mutableStateOf(
            AppBackgroundKind.entries.associateWith { AppPageBackgroundStore.hasCustom(context, it) },
        )
    }
    var pickingBackgroundKind by remember { mutableStateOf<AppBackgroundKind?>(null) }
    var savingBackgroundKind by remember { mutableStateOf<AppBackgroundKind?>(null) }
    val backgroundAppliedText = stringResource(R.string.personalization_background_applied)
    val backgroundFailedText = stringResource(R.string.personalization_background_failed)
    val pickBackgroundLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        val kind = pickingBackgroundKind
        if (uri == null || kind == null) {
            pickingBackgroundKind = null
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            savingBackgroundKind = kind
            val ok = withContext(Dispatchers.IO) {
                AppPageBackgroundStore.setFromUri(context, kind, uri)
            }
            savingBackgroundKind = null
            pickingBackgroundKind = null
            if (ok) {
                customBackgroundByKind = customBackgroundByKind + (kind to true)
                Toast.makeText(context, backgroundAppliedText, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, backgroundFailedText, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun applyTheme(mode: String) {
        if (mode == themeMode) return
        themeMode = mode
        prefs.edit().putString(AppConfig.PrefConfig.KEY_THEME, mode).apply()
        (context as? Activity)?.recreate()
    }

    fun applyDynamicColor(enabled: Boolean) {
        if (enabled == useDynamicColor) return
        useDynamicColor = enabled
        prefs.edit().putBoolean(AppConfig.PrefConfig.KEY_DYNAMIC_COLOR, enabled).apply()
        (context as? Activity)?.recreate()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
        ) {
            AppPageBackgroundImage(
                kind = AppBackgroundKind.SubPage,
                modifier = Modifier.fillMaxSize(),
            )
            PlaylistPageDarkTintOverlay(enabled = isDarkChrome)
        }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = if (isDarkChrome) Color(0xFFF0F0F5) else scheme.onSurface,
        topBar = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                TopAppBar(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth(),
                    title = {
                        Text(
                            stringResource(id = R.string.personalization),
                            color = if (isDarkChrome) Color(0xFFF0F0F5).copy(alpha = 0.95f) else scheme.onSurface
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            NekoIcon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.back),
                                tint = if (isDarkChrome) Color(0xFFB8B8D1).copy(alpha = 0.9f) else scheme.onSurface
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent
                    )
                )
            }
        }
    ) { paddingValues ->
        NekoAdaptivePageContent(
            modifier = Modifier.padding(paddingValues),
            maxWidth = 720.dp,
        ) {
            CompositionLocalProvider(LocalLiquidLayerBackdrop provides pageBackdrop) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                    Spacer(modifier = Modifier.height(8.dp))

                    SettingSection(
                        title = stringResource(id = R.string.theme_mode),
                        useDarkAppearance = isDarkChrome
                    ) {
                        ThemeModeOptionRow(
                            symbol = NekoSymbol.Devices,
                            label = stringResource(id = R.string.theme_follow_system),
                            selected = themeMode == "auto",
                            isDarkChrome = isDarkChrome,
                            onClick = { applyTheme("auto") }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            color = if (isDarkChrome) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
                        )
                        ThemeModeOptionRow(
                            symbol = NekoSymbol.Sparkles,
                            label = stringResource(id = R.string.theme_light),
                            selected = themeMode == "light",
                            isDarkChrome = isDarkChrome,
                            onClick = { applyTheme("light") }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            color = if (isDarkChrome) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
                        )
                        ThemeModeOptionRow(
                            symbol = NekoSymbol.Moon,
                            label = stringResource(id = R.string.theme_dark),
                            selected = themeMode == "dark",
                            isDarkChrome = isDarkChrome,
                            onClick = { applyTheme("dark") }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingSection(
                            title = stringResource(id = R.string.dynamic_color),
                            useDarkAppearance = isDarkChrome
                        ) {
                            SettingSwitchItem(
                                symbol = NekoSymbol.Sparkles,
                                title = stringResource(id = R.string.dynamic_color),
                                subtitle = stringResource(id = R.string.dynamic_color_subtitle),
                                checked = useDynamicColor,
                                onCheckedChange = { applyDynamicColor(it) },
                                useDarkAppearance = isDarkChrome
                            )
                        }
                    } else {
                        SettingSection(
                            title = stringResource(id = R.string.dynamic_color),
                            useDarkAppearance = isDarkChrome
                        ) {
                            Text(
                                text = stringResource(id = R.string.dynamic_color_unavailable),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                fontSize = 14.sp,
                                color = if (isDarkChrome) Color(0xFFB8B8D1).copy(alpha = 0.85f) else scheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    SettingSection(
                        title = stringResource(id = R.string.personalization_background_section),
                        useDarkAppearance = isDarkChrome,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                text = stringResource(id = R.string.personalization_background_subtitle),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = if (isDarkChrome) {
                                    Color(0xFFB8B8D1).copy(alpha = 0.85f)
                                } else {
                                    scheme.onSurfaceVariant
                                },
                            )
                            SettingSwitchItem(
                                symbol = NekoSymbol.PictureInPicture,
                                title = stringResource(R.string.personalization_hide_background_material3),
                                subtitle = stringResource(R.string.personalization_hide_background_material3_subtitle),
                                checked = hideCustomBackgroundInMaterial3,
                                useDarkAppearance = isDarkChrome,
                                onCheckedChange = { enabled ->
                                    hideCustomBackgroundInMaterial3 = enabled
                                    prefs.edit()
                                        .putBoolean(
                                            AppConfig.PrefConfig.KEY_HIDE_CUSTOM_BACKGROUND_IN_MATERIAL3,
                                            enabled,
                                        )
                                        .apply()
                                },
                            )
                            AppBackgroundKind.entries.forEach { kind ->
                                val hasCustom = customBackgroundByKind[kind] == true
                                val isSavingThis = savingBackgroundKind == kind
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(id = kind.titleResId),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isDarkChrome) {
                                            Color(0xFFF0F0F5).copy(alpha = 0.95f)
                                        } else {
                                            scheme.onSurface
                                        },
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(96.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                    ) {
                                        AppPageBackgroundImage(
                                            kind = kind,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        if (kind == AppBackgroundKind.SubPage) {
                                            PlaylistPageDarkTintOverlay(enabled = isDarkChrome)
                                        }
                                        if (isSavingThis) {
                                            NekoOverlaySkeleton(modifier = Modifier.fillMaxSize())
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Button(
                                            onClick = {
                                                if (savingBackgroundKind == null) {
                                                    pickingBackgroundKind = kind
                                                    pickBackgroundLauncher.launch("image/*")
                                                }
                                            },
                                            enabled = savingBackgroundKind == null,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            NekoSymbolIcon(
                                                symbol = NekoSymbol.PictureInPicture,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(id = R.string.personalization_background_choose))
                                        }
                                        TextButton(
                                            onClick = {
                                                if (savingBackgroundKind == null && hasCustom) {
                                                    scope.launch(Dispatchers.IO) {
                                                        AppPageBackgroundStore.clear(context, kind)
                                                        customBackgroundByKind = customBackgroundByKind + (kind to false)
                                                    }
                                                }
                                            },
                                            enabled = savingBackgroundKind == null && hasCustom,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            NekoIcon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(id = R.string.personalization_background_reset))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    val liqRange = LiquidGlassUiScale.StrengthMin..LiquidGlassUiScale.StrengthMax

                    SettingSection(
                        title = stringResource(id = R.string.liquid_glass_section),
                        useDarkAppearance = isDarkChrome
                    ) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            SettingSwitchItem(
                                symbol = NekoSymbol.Apps,
                                title = stringResource(id = R.string.liquid_glass_hardware_effects),
                                subtitle = stringResource(id = R.string.liquid_glass_hardware_effects_subtitle),
                                checked = liquidHardwareEffects,
                                useDarkAppearance = isDarkChrome,
                                onCheckedChange = { enabled ->
                                    liquidHardwareEffects = enabled
                                    prefs.edit()
                                        .putBoolean(
                                            AppConfig.PrefConfig.KEY_LIQUID_GLASS_HARDWARE_EFFECTS,
                                            enabled
                                        )
                                        .apply()
                                }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                color = if (isDarkChrome) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
                            )
                        } else {
                            Text(
                                text = stringResource(id = R.string.liquid_glass_hardware_effects_unavailable),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                fontSize = 13.sp,
                                color = if (isDarkChrome) Color(0xFFB8B8D1).copy(alpha = 0.85f) else scheme.onSurfaceVariant
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                color = if (isDarkChrome) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
                            )
                        }
                        LiquidGlassStrengthSlider(
                            label = stringResource(id = R.string.liquid_glass_tint),
                            value = liqTint,
                            onValueChange = {
                                liqTint = it
                                prefs.edit()
                                    .putFloat(AppConfig.PrefConfig.KEY_LIQUID_GLASS_TINT, it)
                                    .apply()
                            },
                            isDarkChrome = isDarkChrome
                        )
                        LiquidGlassStrengthSlider(
                            label = stringResource(id = R.string.liquid_glass_blur),
                            value = liqBlur,
                            onValueChange = {
                                liqBlur = it
                                prefs.edit()
                                    .putFloat(AppConfig.PrefConfig.KEY_LIQUID_GLASS_BLUR, it)
                                    .apply()
                            },
                            isDarkChrome = isDarkChrome
                        )
                        LiquidGlassStrengthSlider(
                            label = stringResource(id = R.string.liquid_glass_lens_height),
                            value = liqLensH,
                            onValueChange = {
                                liqLensH = it
                                prefs.edit()
                                    .putFloat(AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_HEIGHT, it)
                                    .apply()
                            },
                            isDarkChrome = isDarkChrome
                        )
                        LiquidGlassStrengthSlider(
                            label = stringResource(id = R.string.liquid_glass_lens_amount),
                            value = liqLensA,
                            onValueChange = {
                                liqLensA = it
                                prefs.edit()
                                    .putFloat(AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_AMOUNT, it)
                                    .apply()
                            },
                            isDarkChrome = isDarkChrome
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextButton(
                                onClick = {
                                    prefs.edit()
                                        .remove(AppConfig.PrefConfig.KEY_LIQUID_GLASS_TINT)
                                        .remove(AppConfig.PrefConfig.KEY_LIQUID_GLASS_BLUR)
                                        .remove(AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_HEIGHT)
                                        .remove(AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_AMOUNT)
                                        .remove(AppConfig.PrefConfig.KEY_LIQUID_GLASS_HARDWARE_EFFECTS)
                                        .apply()
                                    val defaultStrength = AppConfig.PrefConfig.DEFAULT_LIQUID_GLASS_STRENGTH
                                        .coerceIn(liqRange.start, liqRange.endInclusive)
                                    liqTint = defaultStrength
                                    liqBlur = defaultStrength
                                    liqLensH = defaultStrength
                                    liqLensA = defaultStrength
                                    liquidHardwareEffects =
                                        AppConfig.PrefConfig.DEFAULT_LIQUID_GLASS_HARDWARE_EFFECTS
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(id = R.string.liquid_glass_reset_default))
                            }
                            Button(
                                onClick = {
                                    prefs.edit()
                                        .putFloat(
                                            AppConfig.PrefConfig.KEY_LIQUID_GLASS_TINT,
                                            liqTint.coerceIn(liqRange.start, liqRange.endInclusive)
                                        )
                                        .putFloat(
                                            AppConfig.PrefConfig.KEY_LIQUID_GLASS_BLUR,
                                            liqBlur.coerceIn(liqRange.start, liqRange.endInclusive)
                                        )
                                        .putFloat(
                                            AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_HEIGHT,
                                            liqLensH.coerceIn(liqRange.start, liqRange.endInclusive)
                                        )
                                        .putFloat(
                                            AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_AMOUNT,
                                            liqLensA.coerceIn(liqRange.start, liqRange.endInclusive)
                                        )
                                        .apply()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(id = R.string.liquid_glass_save_apply))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(150.dp))
                }
            }
        }
    }
    }
    }
}

@Composable
private fun LiquidGlassStrengthSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    isDarkChrome: Boolean,
) {
    val range = LiquidGlassUiScale.StrengthMin..LiquidGlassUiScale.StrengthMax
    val backdrop = LocalLiquidLayerBackdrop.current
    val useLiquidStyle = isLiquidGlassEffectActive(backdrop)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = 14.sp,
                color = if (isDarkChrome) Color(0xFFE8E8F0).copy(alpha = 0.92f) else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = String.format("%.2f", value),
                fontSize = 13.sp,
                color = if (isDarkChrome) Color(0xFFB8B8D1) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (useLiquidStyle && backdrop != null) {
            LiquidGlassSlider(
                value = value,
                onValueChange = onValueChange,
                valueRange = range,
                backdrop = backdrop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
            )
        } else {
            val sliderState = remember(range) {
                SliderState(value = value, trackRange = range)
            }
            androidx.compose.runtime.SideEffect {
                sliderState.value = value.coerceIn(range)
            }
            Slider(
                state = sliderState,
                onValueChange = { changedValue ->
                    sliderState.value = changedValue
                    onValueChange(changedValue)
                },
            )
        }
    }
}

@Composable
private fun ThemeModeOptionRow(
    symbol: NekoSymbol,
    label: String,
    selected: Boolean,
    isDarkChrome: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(28.dp),
                contentAlignment = Alignment.Center
            ) {
                NekoSymbolIcon(
                    symbol = symbol,
                    contentDescription = null,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDarkChrome) Color(0xFFF0F0F5).copy(alpha = 0.95f) else Color.Black
            )
            if (selected) {
                NekoIcon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = RoseRed,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

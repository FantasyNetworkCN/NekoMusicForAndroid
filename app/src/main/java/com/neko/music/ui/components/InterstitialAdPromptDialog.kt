package com.neko.music.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.neko.music.R
import com.neko.music.ui.theme.RoseRed
import com.neko.music.ui.theme.isAppDarkTheme

@Composable
fun InterstitialAdPromptDialog(
    onWatch: () -> Unit,
    onLater: () -> Unit,
    onSkipToday: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = isAppDarkTheme()
    val glass = LiquidGlassDefaults.appUpdateDialog
    Dialog(
        onDismissRequest = onLater,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            shape = RoundedCornerShape(24.dp),
            material3Shape = RoundedCornerShape(28.dp),
            material3Container = scheme.surfaceContainerHigh,
            sampleBackdrop = LocalNavHostRecordingBackdrop.current
                ?: LocalLiquidLayerBackdrop.current,
            backgroundAlpha = glass.tint.background(isDark),
            borderAlpha = glass.tint.border(isDark),
            highlightAlpha = glass.tint.highlight(isDark),
            borderColor = scheme.outline,
            liquidBlur = glass.liquid.blur,
            liquidLensHeight = glass.liquid.lensHeight,
            liquidLensAmount = glass.liquid.lensAmount,
        ) {
            Column(modifier = Modifier.padding(28.dp)) {
                Text(
                    text = stringResource(R.string.interstitial_ad_title),
                    color = scheme.onSurface,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.interstitial_ad_message),
                    color = scheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onWatch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RoseRed),
                ) {
                    Text(
                        text = stringResource(R.string.interstitial_ad_watch),
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        onClick = onLater,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.interstitial_ad_later))
                    }
                    TextButton(
                        onClick = onSkipToday,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.interstitial_ad_skip_today))
                    }
                }
            }
        }
    }
}

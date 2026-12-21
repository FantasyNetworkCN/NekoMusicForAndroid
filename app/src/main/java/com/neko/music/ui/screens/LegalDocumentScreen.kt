package com.neko.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.neko.music.R
import com.neko.music.data.manager.LegalRepository
import com.neko.music.data.manager.SelectedLegalDocument
import com.neko.music.ui.components.AppPageBackgroundImage
import com.neko.music.ui.components.GlassSurface
import com.neko.music.ui.components.LiquidGlassDefaults
import com.neko.music.ui.components.LocalLiquidLayerBackdrop
import com.neko.music.ui.components.MarkdownContent
import com.neko.music.ui.components.NekoAdaptivePageContent
import com.neko.music.ui.components.PlaylistPageDarkTintOverlay
import com.neko.music.ui.components.rememberLiquidPageBackdrop
import com.neko.music.ui.icons.NekoIcon
import com.neko.music.ui.theme.RoseRed
import com.neko.music.ui.theme.isAppDarkTheme

/**
 * 隐私政策 / 用户协议统一页面：内容来自后端 `/api/legal/documents`，本地缓存离线可用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalDocumentScreen(
    docType: String,
    onBackClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val isTerms = docType == "user_agreement"
    val isDarkTheme = isAppDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val pageBackdrop = rememberLiquidPageBackdrop(scheme.background)
    val glassTint = LiquidGlassDefaults.screenListCard
    val glassBg = glassTint.background(isDarkTheme)
    val glassBorder = glassTint.border(isDarkTheme)
    val glassHighlight = glassTint.highlight(isDarkTheme)
    val textColor = if (isDarkTheme) Color(0xFFF0F0F5).copy(alpha = 0.95f) else scheme.onSurface
    val mutedColor = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.84f) else scheme.onSurfaceVariant

    var reloadToken by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<SelectedLegalDocument?>(null) }

    LaunchedEffect(docType, reloadToken) {
        loading = true
        errorMessage = ""
        try {
            val data = LegalRepository.load(
                context = context,
            )
            val payload = if (isTerms) data.userAgreement else data.privacyPolicy
            val chosen = LegalRepository.select(payload)
            if (chosen == null) {
                selected = null
                errorMessage = context.getString(R.string.legal_load_failed)
            } else {
                selected = chosen
            }
        } catch (e: Exception) {
            selected = null
            errorMessage = e.message?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.legal_load_failed)
        } finally {
            loading = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
        ) {
            AppPageBackgroundImage(modifier = Modifier.fillMaxSize())
            PlaylistPageDarkTintOverlay(enabled = isDarkTheme)
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    TopAppBar(
                        modifier = Modifier
                            .widthIn(max = 840.dp)
                            .fillMaxWidth(),
                        title = {
                            Text(
                                text = stringResource(
                                    if (isTerms) R.string.legal_terms_title else R.string.legal_privacy_title
                                ),
                                color = textColor,
                                fontWeight = FontWeight.Bold,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onBackClick) {
                                NekoIcon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.back),
                                    tint = mutedColor,
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent,
                        ),
                    )
                }
            },
        ) { paddingValues ->
            CompositionLocalProvider(LocalLiquidLayerBackdrop provides pageBackdrop) {
                NekoAdaptivePageContent(
                    modifier = Modifier.padding(paddingValues),
                    maxWidth = 840.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when {
                            loading -> PrivacyCard(glassBg, glassBorder, glassHighlight) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        CircularProgressIndicator(
                                            color = RoseRed,
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Text(
                                            text = stringResource(R.string.legal_loading),
                                            color = mutedColor,
                                            fontSize = 13.sp,
                                        )
                                    }
                                }
                            }

                            errorMessage.isNotBlank() -> PrivacyCard(glassBg, glassBorder, glassHighlight) {
                                Text(
                                    text = stringResource(R.string.legal_load_failed),
                                    color = textColor,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = errorMessage,
                                    color = mutedColor,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(onClick = { reloadToken += 1 }) {
                                    Text(
                                        text = stringResource(R.string.legal_retry),
                                        color = RoseRed,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }

                            selected != null -> {
                                val current = selected!!
                                PrivacyCard(glassBg, glassBorder, glassHighlight) {
                                    Text(
                                        text = current.title,
                                        color = textColor,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (current.summary.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = current.summary,
                                            color = mutedColor,
                                            fontSize = 14.sp,
                                            lineHeight = 22.sp,
                                        )
                                    }
                                    val meta = buildList {
                                        if (current.document.publishedAt.isNotBlank()) {
                                            add(
                                                "${context.getString(R.string.legal_published)}：${
                                                    LegalRepository.formatDate(current.document.publishedAt)
                                                }"
                                            )
                                        }
                                        if (current.document.updatedAt.isNotBlank()) {
                                            add(
                                                "${context.getString(R.string.legal_updated)}：${
                                                    LegalRepository.formatDate(current.document.updatedAt)
                                                }"
                                            )
                                        }
                                        if (current.document.effectiveAt.isNotBlank()) {
                                            add(
                                                "${context.getString(R.string.legal_effective)}：${
                                                    LegalRepository.formatDate(current.document.effectiveAt)
                                                }"
                                            )
                                        }
                                    }
                                    if (meta.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = meta.joinToString("  ·  "),
                                            color = mutedColor.copy(alpha = 0.72f),
                                            fontSize = 12.sp,
                                            lineHeight = 18.sp,
                                        )
                                    }
                                }

                                PrivacyCard(glassBg, glassBorder, glassHighlight) {
                                    MarkdownContent(
                                        markdown = current.content,
                                        textColor = textColor,
                                        mutedColor = mutedColor,
                                        accent = RoseRed,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(120.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyCard(
    glassBg: Float,
    glassBorder: Float,
    glassHighlight: Float,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        backgroundAlpha = glassBg,
        borderAlpha = glassBorder,
        highlightAlpha = glassHighlight,
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            content()
        }
    }
}

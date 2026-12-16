package dev.finall.signaldigest.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakLargeTitle
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.TeakTopGlassButton
import com.aritxonly.teak.common.chrome.TrackTeakPageScroll
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import com.aritxonly.teak.common.settings.TeakSettingsActionRow
import com.aritxonly.teak.common.settings.TeakSettingsCard
import dev.finall.signaldigest.ai.LocalFallbackSummarizer
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.DailyDigest
import dev.finall.signaldigest.ui.DigestAccent
import dev.finall.signaldigest.ui.DigestIcons
import dev.finall.signaldigest.ui.components.DigestCardShape
import dev.finall.signaldigest.ui.components.EmptyPlaceholder
import dev.finall.signaldigest.ui.components.Glyph
import dev.finall.signaldigest.ui.components.MarkdownDocument
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun DigestScreen(
    captures: List<CaptureItem>,
    cachedUnreadDigest: DailyDigest?,
    hasApiKey: Boolean,
    onGenerateDigest: suspend (List<CaptureItem>) -> String?,
    onMarkAllRead: (List<String>) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val borderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val unreadItems = remember(captures) { captures.filter { !it.isRead } }
    val unreadIds = remember(unreadItems) { unreadItems.map { it.id }.toSet() }
    val isCacheFresh = remember(cachedUnreadDigest, unreadIds) {
        cachedUnreadDigest != null &&
            unreadIds.isNotEmpty() &&
            cachedUnreadDigest.sourceIds.toSet() == unreadIds
    }
    var generating by remember { mutableStateOf(false) }

    val previewMarkdown = if (isCacheFresh) {
        cachedUnreadDigest!!.markdownContent
    } else {
        remember(unreadItems) { LocalFallbackSummarizer.buildLocalUnreadDigest(unreadItems) }
    }

    val subtitle = when {
        generating -> "正在合成 ${unreadItems.size} 条未读简报…"
        unreadItems.isEmpty() -> "暂无未读积压"
        isCacheFresh -> "${unreadItems.size} 条未读 · 已生成合辑"
        hasApiKey -> "${unreadItems.size} 条未读 · 点右上角刷新生成 AI 合辑"
        else -> "${unreadItems.size} 条未读 · 本地预览"
    }

    TeakPageScaffold(
        title = "合辑",
        onBack = {},
        showBackButton = false,
        pageState = pageState,
        topBarActions = {
            TeakTopGlassButton(
                onClick = {
                    if (!generating && unreadItems.isNotEmpty()) {
                        generating = true
                        scope.launch {
                            val err = onGenerateDigest(unreadItems)
                            generating = false
                            val msg = if (err == null) {
                                "已刷新未读合辑"
                            } else {
                                "接口报错已切本地预览：$err"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            ) {
                Glyph(DigestIcons.Refresh, colors.onSurface, size = 20.dp)
            }
            TeakTopGlassButton(
                onClick = {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm.setPrimaryClip(ClipData.newPlainText("UnreadDigest", previewMarkdown))
                    Toast.makeText(context, "已复制未读合辑 Markdown", Toast.LENGTH_SHORT).show()
                },
            ) {
                Glyph(DigestIcons.Copy, colors.onSurface, size = 20.dp)
            }
            TeakTopGlassButton(onClick = onOpenSettings) {
                Glyph(DigestIcons.Settings, colors.onSurface, size = 20.dp)
            }
        },
    ) {
        TrackTeakPageScroll(listState, pageState)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                    TeakChromeDefaults.ContentTopPadding,
                bottom = 148.dp,
            ),
        ) {
            item(key = "page_title") {
                TeakLargeTitle(
                    title = "合辑",
                    subtitle = subtitle,
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            if (unreadItems.isEmpty()) {
                item(key = "empty_digest") {
                    Spacer(Modifier.height(10.dp))
                    EmptyPlaceholder(
                        icon = DigestIcons.Check,
                        title = "所有收藏均已消化",
                        subtitle = "暂无未读条目需要汇总；刷到暂时没力气看的长文或攻略时，按 AI 键先丢进来即可。",
                    )
                }
            } else {
                item(key = "markdown_doc") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(DigestCardShape)
                            .background(colors.surfaceContainer)
                            .border(0.5.dp, borderColor, DigestCardShape)
                            .padding(18.dp),
                    ) {
                        MarkdownDocument(markdown = previewMarkdown)
                    }
                }

                item(key = "mark_all_read") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        TeakSettingsCard("待读清仓") {
                            TeakSettingsActionRow(
                                title = "将这 ${unreadItems.size} 条未读全部标为已读",
                                color = DigestAccent,
                                onClick = {
                                    val ids = unreadItems.map { it.id }
                                    onMarkAllRead(ids)
                                    Toast.makeText(context, "已将 ${ids.size} 条标记为已读", Toast.LENGTH_SHORT).show()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

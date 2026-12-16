package dev.finall.signaldigest.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakLargeTitle
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.TeakTopGlassButton
import com.aritxonly.teak.common.chrome.TrackTeakPageScroll
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.ui.DigestAccent
import dev.finall.signaldigest.ui.DigestIcons
import dev.finall.signaldigest.ui.components.DigestCard
import dev.finall.signaldigest.ui.components.DigestCardShape
import dev.finall.signaldigest.ui.components.EmptyPlaceholder
import dev.finall.signaldigest.ui.components.Glyph
import dev.finall.signaldigest.ui.components.SectionHeaderLabel
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun FeedScreen(
    captures: List<CaptureItem>,
    a11yConnected: Boolean,
    hasApiKey: Boolean,
    banner: String?,
    onDismissBanner: () -> Unit,
    onOpenCapture: (CaptureItem) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onInjectSamples: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()
    val context = LocalContext.current

    val unread = remember(captures) { captures.count { !it.isRead } }
    val grouped = remember(captures) { captures.groupBy { it.digestDate } }
    val subtitle = buildString {
        append("${captures.size} 条收录")
        if (unread > 0) append(" · $unread 未读")
        append(if (a11yConnected) " · 无障碍就绪" else " · 需开启无障碍")
        if (!hasApiKey) append(" · 本地提炼")
    }

    TeakPageScaffold(
        title = "瞬摘",
        onBack = {},
        showBackButton = false,
        pageState = pageState,
        topBarActions = {
            TeakTopGlassButton(onClick = onOpenSettings) {
                Glyph(DigestIcons.Settings, colors.onSurface, size = 21.dp)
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
                    title = "瞬摘",
                    subtitle = subtitle,
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            if (!banner.isNullOrBlank()) {
                item(key = "banner") {
                    CompactNoticeRow(
                        text = banner,
                        actionText = "收起",
                        onAction = onDismissBanner,
                    )
                }
            }

            if (!a11yConnected) {
                item(key = "a11y_prompt") {
                    CompactNoticeRow(
                        text = "开启无障碍捕获服务后，按 AI 键即可无感抓取屏幕图文",
                        actionText = "去开启",
                        accentAction = true,
                        onAction = onOpenAccessibilitySettings,
                    )
                }
            }

            if (captures.isEmpty()) {
                item(key = "empty") {
                    Spacer(Modifier.height(12.dp))
                    EmptyPlaceholder(
                        icon = DigestIcons.Bolt,
                        title = "按下 AI 键，即刻瞬摘",
                        subtitle = "在「设置 → AI键 → 单击AI键 → 打开应用」中绑定橙色「一键瞬摘」，或通过系统分享投递，这里会自动沉淀高信噪比卡片。",
                        actionLabel = "注入演示卡片",
                        onAction = onInjectSamples,
                    )
                }
            } else {
                grouped.forEach { (dateKey, dayItems) ->
                    item(key = "hdr_$dateKey") {
                        SectionHeaderLabel(text = dateKey, trailing = "${dayItems.size} 条")
                    }
                    items(dayItems, key = { it.id }) { item ->
                        DigestCard(
                            item = item,
                            onClick = { onOpenCapture(item) },
                            onCopyEntity = { entity ->
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm.setPrimaryClip(ClipData.newPlainText(entity.type.label, entity.value))
                                Toast.makeText(context, "已复制 ${entity.label}", Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StarredScreen(
    captures: List<CaptureItem>,
    onOpenCapture: (CaptureItem) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val starred = remember(captures) { captures.filter { it.isStarred } }

    TeakPageScaffold(
        title = "星标",
        onBack = {},
        showBackButton = false,
        pageState = pageState,
        topBarActions = {
            TeakTopGlassButton(onClick = onOpenSettings) {
                Glyph(DigestIcons.Settings, colors.onSurface, size = 21.dp)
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
                    title = "星标",
                    subtitle = "${starred.size} 条长期留存",
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            if (starred.isEmpty()) {
                item(key = "empty_starred") {
                    Spacer(Modifier.height(12.dp))
                    EmptyPlaceholder(
                        icon = DigestIcons.Star,
                        title = "暂无星标收藏",
                        subtitle = "在详情页点击右上角星标，把最常用或待复现的项目与攻略单独收在这里。",
                    )
                }
            } else {
                items(starred, key = { it.id }) { item ->
                    DigestCard(
                        item = item,
                        onClick = { onOpenCapture(item) },
                        onCopyEntity = { entity ->
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm.setPrimaryClip(ClipData.newPlainText(entity.type.label, entity.value))
                            Toast.makeText(context, "已复制 ${entity.label}", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactNoticeRow(
    text: String,
    actionText: String,
    accentAction: Boolean = false,
    onAction: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(DigestCardShape)
            .background(colors.surfaceContainer)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = colors.onSurface,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Text(
            text = actionText,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (accentAction) DigestAccent else colors.onBackgroundVariant,
            modifier = Modifier.clickable(onClick = onAction),
        )
    }
}

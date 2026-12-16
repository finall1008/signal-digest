package dev.finall.signaldigest.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakContinuousCornerShape
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.TeakTopGlassButton
import com.aritxonly.teak.common.chrome.TrackTeakPageScroll
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import com.aritxonly.teak.common.settings.TeakSettingsActionRow
import com.aritxonly.teak.common.settings.TeakSettingsCard
import dev.finall.signaldigest.model.CaptureEntity
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.EntityType
import dev.finall.signaldigest.ui.components.DigestCardShape
import dev.finall.signaldigest.ui.components.DigestThumbShape
import dev.finall.signaldigest.ui.components.Glyph
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    item: CaptureItem,
    onBack: () -> Unit,
    onToggleRead: () -> Unit,
    onToggleStar: () -> Unit,
    onReprocess: () -> Unit,
    onDelete: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val borderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()

    var showRawText by remember { mutableStateOf(false) }
    var zoomedShotPath by remember { mutableStateOf<String?>(null) }

    val timeLabel = remember(item.createdAt) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(item.createdAt))
    }

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
    }

    fun openSourceApp() {
        if (item.sourcePackage.isBlank() ||
            item.sourcePackage == "android.intent.action.SEND" ||
            item.sourcePackage == "unknown"
        ) {
            Toast.makeText(context, "该记录无关联原 App 入口", Toast.LENGTH_SHORT).show()
            return
        }
        val launch = context.packageManager.getLaunchIntentForPackage(item.sourcePackage)
        if (launch != null) {
            runCatching { context.startActivity(launch) }
        } else {
            Toast.makeText(context, "未找到可启动的原应用", Toast.LENGTH_SHORT).show()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        TeakPageScaffold(
            title = item.title.ifBlank { item.sourceAppLabel },
            onBack = onBack,
            showBackButton = true,
            pageState = pageState,
            topBarActions = {
                TeakTopGlassButton(onClick = onToggleStar) {
                    Glyph(
                        icon = if (item.isStarred) DigestIcons.StarFilled else DigestIcons.Star,
                        tint = if (item.isStarred) Color(0xFFF59E0B) else colors.onSurface,
                        size = 20.dp,
                    )
                }
                TeakTopGlassButton(
                    onClick = { copyText("Markdown", DigestMarkdownExporter.formatSingle(item)) },
                ) {
                    Glyph(DigestIcons.Copy, colors.onSurface, size = 19.dp)
                }
            },
        ) {
            TrackTeakPageScroll(listState, pageState)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                        TeakChromeDefaults.TopOverlayHeight + 6.dp,
                    bottom = 48.dp,
                ),
            ) {
                // 1. Editorial header card
                item(key = "header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(DigestCardShape)
                            .background(colors.surfaceContainer)
                            .border(0.5.dp, borderColor, DigestCardShape)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "${item.sourceAppLabel} · ${item.sourceCategory.displayName} · $timeLabel",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackgroundVariant,
                        )
                        Text(
                            text = item.title.ifBlank { "屏幕摘录" },
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            lineHeight = 28.sp,
                        )
                        if (item.summaryOneLiner.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(TeakContinuousCornerShape(12.dp))
                                    .background(if (isDark) Color(0xFF1A2332) else Color(0xFFF1F5FF))
                                    .height(IntrinsicSize.Min)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(DigestAccent),
                                )
                                Text(
                                    text = item.summaryOneLiner,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                    lineHeight = 20.sp,
                                )
                            }
                        }
                        if (item.tags.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                item.tags.forEach { tag ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(colors.surfaceVariant)
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "#$tag",
                                            fontSize = 11.5.sp,
                                            color = colors.onBackgroundVariant,
                                        )
                                    }
                                }
                            }
                        }
                        if (item.aiError.isNotBlank()) {
                            Text(
                                text = "外部接口报错（已自动切回本地提炼）：${item.aiError}",
                                fontSize = 12.sp,
                                color = Color(0xFFDC2626),
                            )
                        } else if (item.aiModel.isNotBlank()) {
                            Text(
                                text = "提炼引擎：${item.aiModel}",
                                fontSize = 11.5.sp,
                                color = colors.onBackgroundVariant,
                            )
                        }
                    }
                }

                // 2. Key points
                if (item.keyPoints.isNotEmpty()) {
                    item(key = "points") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(DigestCardShape)
                                .background(colors.surfaceContainer)
                                .border(0.5.dp, borderColor, DigestCardShape)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "核心要点",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            item.keyPoints.forEachIndexed { idx, point ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "${idx + 1}.",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DigestAccent,
                                    )
                                    Text(
                                        text = point,
                                        fontSize = 14.sp,
                                        color = colors.onSurface,
                                        lineHeight = 21.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Caveats
                if (item.caveats.isNotEmpty()) {
                    item(key = "caveats") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(DigestCardShape)
                                .background(if (isDark) Color(0xFF282012) else Color(0xFFFFFBEB))
                                .border(
                                    0.5.dp,
                                    if (isDark) Color(0xFF6B4C15) else Color(0xFFFDE68A),
                                    DigestCardShape,
                                )
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "避坑与前提条件",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309),
                            )
                            item.caveats.forEach { caveat ->
                                Text(
                                    text = "• $caveat",
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                    color = if (isDark) Color(0xFFFDE68A) else Color(0xFF78350F),
                                )
                            }
                        }
                    }
                }

                // 4. Entities (links, commands, repos, packages)
                if (item.entities.isNotEmpty()) {
                    item(key = "entities") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            TeakSettingsCard("链接 · 命令 · 实体") {
                                item.entities.forEach { entity ->
                                    EntityDetailRow(
                                        entity = entity,
                                        onCopy = { copyText(entity.type.label, entity.value) },
                                        onOpen = { url ->
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }.onFailure { copyText("链接", url) }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Original screenshots gallery
                if (item.screenshotPaths.isNotEmpty()) {
                    item(key = "shots") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(DigestCardShape)
                                .background(colors.surfaceContainer)
                                .border(0.5.dp, borderColor, DigestCardShape)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "原始截图（${item.screenshotPaths.size} 帧，点击放大）",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                item.screenshotPaths.forEach { path ->
                                    val bmp = remember(path) {
                                        File(path).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(path)?.asImageBitmap() }
                                    }
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = "原始屏幕截图",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .width(120.dp)
                                                .height(210.dp)
                                                .clip(DigestThumbShape)
                                                .border(0.5.dp, borderColor, DigestThumbShape)
                                                .clickable { zoomedShotPath = path },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 6. Enriched GitHub context
                if (item.fetchedContext.isNotBlank()) {
                    item(key = "enriched") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(DigestCardShape)
                                .background(colors.surfaceContainer)
                                .border(0.5.dp, borderColor, DigestCardShape)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "GitHub / 外链自动补全",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            Text(
                                text = item.fetchedContext,
                                fontSize = 13.sp,
                                color = colors.onSurfaceSecondary,
                                lineHeight = 19.sp,
                            )
                        }
                    }
                }

                // 7. Collapsible raw screen text
                item(key = "raw") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(DigestCardShape)
                            .background(colors.surfaceContainer)
                            .border(0.5.dp, borderColor, DigestCardShape)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { showRawText = !showRawText },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "原始视图树文本（${item.rawText.length} 字）",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface,
                            )
                            Text(
                                text = if (showRawText) "收起" else "展开",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = DigestAccent,
                            )
                        }
                        if (showRawText) {
                            Text(
                                text = item.rawText,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                fontFamily = FontFamily.Monospace,
                                color = colors.onSurfaceSecondary,
                            )
                        }
                    }
                }

                // 8. Actions section using Miuix settings list styling
                item(key = "actions") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        TeakSettingsCard("操作") {
                            TeakSettingsActionRow(
                                title = if (item.isRead) "标记为未读" else "标记为已读",
                                color = DigestAccent,
                                onClick = onToggleRead,
                            )
                            TeakSettingsActionRow(
                                title = "重新 AI 提炼",
                                onClick = onReprocess,
                            )
                            TeakSettingsActionRow(
                                title = "打开来源应用",
                                onClick = ::openSourceApp,
                            )
                            TeakSettingsActionRow(
                                title = "删除此收藏",
                                color = Color(0xFFDC2626),
                                onClick = onDelete,
                            )
                        }
                    }
                }
            }
        }

        if (zoomedShotPath != null) {
            val zoomBmp = remember(zoomedShotPath) {
                BitmapFactory.decodeFile(zoomedShotPath)?.asImageBitmap()
            }
            if (zoomBmp != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xEB000000))
                        .clickable { zoomedShotPath = null }
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = zoomBmp,
                        contentDescription = "截图放大预览",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        }
    }
}

@Composable
private fun EntityDetailRow(
    entity: CaptureEntity,
    onCopy: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val isUrl = entity.type == EntityType.LINK || entity.type == EntityType.REPO ||
        entity.value.startsWith("http://") || entity.value.startsWith("https://")
    val colors = MiuixTheme.colorScheme
    BasicComponent(
        title = "${entity.type.label} · ${entity.label}",
        summary = entity.value,
        onClick = { if (isUrl) onOpen(entity.value) else onCopy() },
        endActions = {
            if (isUrl) {
                Text(
                    text = "打开",
                    fontSize = 13.sp,
                    color = DigestAccent,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .clickable { onOpen(entity.value) },
                )
            }
            Text(
                text = "复制",
                fontSize = 13.sp,
                color = colors.onSurfaceVariantActions,
                modifier = Modifier.clickable(onClick = onCopy),
            )
        },
    )
}

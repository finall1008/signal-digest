package dev.finall.signaldigest.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakLargeTitle
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.TrackTeakPageScroll
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import dev.finall.signaldigest.SignalDigestApp
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.ui.DigestAccent
import dev.finall.signaldigest.ui.DigestIcons
import dev.finall.signaldigest.ui.components.DigestCard
import dev.finall.signaldigest.ui.components.EmptyPlaceholder
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class SearchScope(val label: String) {
    ALL("全部"),
    UNREAD("未读"),
    STARRED("星标"),
}

@Composable
fun SearchScreen(
    captures: List<CaptureItem>,
    onBack: () -> Unit,
    onOpenCapture: (CaptureItem) -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val app = SignalDigestApp.from(context)
    val colors = MiuixTheme.colorScheme
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }

    var query by rememberSaveable { mutableStateOf("") }
    var scopeFilter by rememberSaveable { mutableStateOf(SearchScope.ALL) }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var searchResults by remember { mutableStateOf(captures) }

    val allTags = remember(captures) {
        captures.flatMap { it.tags }.distinct().take(12)
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(query, captures) {
        searchResults = if (query.isBlank()) {
            captures
        } else {
            app.repository.search(query)
        }
    }

    val filtered = remember(searchResults, scopeFilter, selectedTag) {
        searchResults.filter { item ->
            val matchScope = when (scopeFilter) {
                SearchScope.ALL -> true
                SearchScope.UNREAD -> !item.isRead
                SearchScope.STARRED -> item.isStarred
            }
            val matchTag = selectedTag == null || item.tags.contains(selectedTag)
            matchScope && matchTag
        }
    }

    TeakPageScaffold(
        title = "检索",
        onBack = onBack,
        showBackButton = true,
        pageState = pageState,
    ) {
        TrackTeakPageScroll(listState, pageState)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                    TeakChromeDefaults.ContentTopPadding,
                bottom = 48.dp,
            ),
        ) {
            item(key = "page_title") {
                TeakLargeTitle(
                    title = "检索",
                    subtitle = "共匹配 ${filtered.size} 条（支持中文子串与全文索引）",
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            item(key = "search_input") {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "搜索标题、要点、原文或 URL",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .focusRequester(focusRequester),
                )
            }

            item(key = "filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchScope.entries.forEach { scope ->
                        val active = scope == scopeFilter
                        FilterPill(
                            label = scope.label,
                            selected = active,
                            selectedColor = DigestAccent,
                            onClick = { scopeFilter = scope },
                        )
                    }
                    allTags.forEach { tag ->
                        val active = selectedTag == tag
                        FilterPill(
                            label = "#$tag",
                            selected = active,
                            selectedColor = colors.onBackground,
                            onClick = { selectedTag = if (active) null else tag },
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item(key = "empty_search") {
                    Spacer(Modifier.height(10.dp))
                    EmptyPlaceholder(
                        icon = DigestIcons.Search,
                        title = "没有找到匹配结果",
                        subtitle = if (query.isBlank()) "尝试切换筛选标签，或去首页收集新内容。" else "没有命中「$query」，换个关键词试试。",
                    )
                }
            } else {
                items(filtered, key = { it.id }) { item ->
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
private fun FilterPill(
    label: String,
    selected: Boolean,
    selectedColor: Color,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) selectedColor else colors.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else colors.onSurface,
        )
    }
}

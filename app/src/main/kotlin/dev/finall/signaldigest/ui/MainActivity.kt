package dev.finall.signaldigest.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.aritxonly.teak.common.material.LocalTeakBackdrop
import com.aritxonly.teak.common.material.TeakGlassIconButton
import com.aritxonly.teak.common.navigation.TeakFloatingTabBar
import com.aritxonly.teak.common.navigation.TeakFloatingTabBarDefaults
import com.aritxonly.teak.common.navigation.TeakFloatingTabItem
import com.aritxonly.teak.common.navigation.TeakFloatingTabLayout
import dev.finall.signaldigest.SignalDigestApp
import dev.finall.signaldigest.ai.LocalFallbackSummarizer
import dev.finall.signaldigest.capture.DigestAccessibilityService
import dev.finall.signaldigest.model.AppSettings
import dev.finall.signaldigest.model.CaptureEntity
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.CaptureStatus
import dev.finall.signaldigest.model.DailyDigest
import dev.finall.signaldigest.model.DigestDates
import dev.finall.signaldigest.model.EntityType
import dev.finall.signaldigest.model.SourceCategory
import dev.finall.signaldigest.ui.components.Glyph
import dev.finall.signaldigest.ui.screens.DigestScreen
import dev.finall.signaldigest.ui.screens.FeedScreen
import dev.finall.signaldigest.ui.screens.SearchScreen
import dev.finall.signaldigest.ui.screens.SettingsScreen
import dev.finall.signaldigest.ui.screens.StarredScreen
import java.util.UUID
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class RootTab(val key: String, val label: String) {
    FEED("feed", "瞬摘"),
    DIGEST("digest", "合辑"),
    STARRED("starred", "星标"),
}

private sealed interface SubRoute {
    data class Detail(val captureId: String) : SubRoute
    data object Search : SubRoute
    data object Settings : SubRoute
}

class MainActivity : ComponentActivity() {

    private val requestedCaptureId = mutableStateOf<String?>(null)

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestedCaptureId.value = intent?.getStringExtra(EXTRA_CAPTURE_ID)
        requestNotificationPermissionIfNeeded()

        val app = SignalDigestApp.from(this)
        setContent {
            val captures by app.repository.capturesFlow.collectAsState()
            val digests by app.repository.digestsFlow.collectAsState()
            val settings by app.settingsStore.settingsFlow.collectAsState()
            val a11yConnected by DigestAccessibilityService.connectedFlow.collectAsState()
            val banner by app.captureCoordinator.lastBannerFlow.collectAsState()
            val externalTargetId by requestedCaptureId
            val scope = rememberCoroutineScope()

            SignalDigestTheme {
                var activeTab by remember { mutableStateOf(RootTab.FEED) }
                val backStack = remember { mutableStateListOf<SubRoute>() }
                var navForward by remember { mutableStateOf(true) }

                fun push(route: SubRoute) {
                    navForward = true
                    backStack.add(route)
                }

                fun pop() {
                    if (backStack.isNotEmpty()) {
                        navForward = false
                        backStack.removeAt(backStack.lastIndex)
                    } else if (activeTab != RootTab.FEED) {
                        activeTab = RootTab.FEED
                    }
                }

                LaunchedEffect(externalTargetId) {
                    val cid = externalTargetId
                    if (!cid.isNullOrBlank()) {
                        backStack.clear()
                        push(SubRoute.Detail(cid))
                        requestedCaptureId.value = null
                    }
                }

                BackHandler(enabled = backStack.isNotEmpty() || activeTab != RootTab.FEED) {
                    pop()
                }

                val bg = MiuixTheme.colorScheme.background
                val shellBackdrop = rememberLayerBackdrop {
                    drawRect(bg)
                    drawContent()
                }

                Box(modifier = Modifier.fillMaxSize().background(bg)) {
                    Box(modifier = Modifier.fillMaxSize().layerBackdrop(shellBackdrop)) {
                        val currentTarget: Any = backStack.lastOrNull() ?: activeTab
                        AnimatedContent(
                            targetState = currentTarget,
                            transitionSpec = {
                                if (targetState is RootTab && initialState is RootTab) {
                                    fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                                } else if (navForward) {
                                    (slideInHorizontally(tween(320)) { it } + fadeIn(tween(220))) togetherWith
                                        (slideOutHorizontally(tween(320)) { -it / 4 } + fadeOut(tween(260)))
                                } else {
                                    (slideInHorizontally(tween(320)) { -it / 4 } + fadeIn(tween(240))) togetherWith
                                        (slideOutHorizontally(tween(320)) { it } + fadeOut(tween(200)))
                                }
                            },
                            label = "signal_nav",
                        ) { target ->
                            when (target) {
                                RootTab.FEED -> FeedScreen(
                                    captures = captures,
                                    a11yConnected = a11yConnected,
                                    hasApiKey = settings.apiKey.isNotBlank(),
                                    banner = banner,
                                    onDismissBanner = { app.captureCoordinator.clearBanner() },
                                    onOpenCapture = { push(SubRoute.Detail(it.id)) },
                                    onOpenSettings = { push(SubRoute.Settings) },
                                    onOpenAccessibilitySettings = {
                                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                    },
                                    onInjectSamples = {
                                        scope.launch {
                                            injectSampleCaptures(app)
                                            Toast.makeText(this@MainActivity, "已注入 2 条演示收藏", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                )
                                RootTab.DIGEST -> DigestScreen(
                                    captures = captures,
                                    cachedUnreadDigest = digests[UNREAD_DIGEST_KEY],
                                    hasApiKey = settings.apiKey.isNotBlank(),
                                    onGenerateDigest = { unreadItems ->
                                        generateUnreadDigest(app, unreadItems, settings)
                                    },
                                    onMarkAllRead = { ids ->
                                        scope.launch { app.repository.markManyRead(ids) }
                                    },
                                    onOpenSettings = { push(SubRoute.Settings) },
                                )
                                RootTab.STARRED -> StarredScreen(
                                    captures = captures,
                                    onOpenCapture = { push(SubRoute.Detail(it.id)) },
                                    onOpenSettings = { push(SubRoute.Settings) },
                                )
                                is SubRoute.Detail -> {
                                    val detailItem = captures.firstOrNull { it.id == target.captureId }
                                    if (detailItem != null) {
                                        LaunchedEffect(detailItem.id) {
                                            if (!detailItem.isRead) {
                                                app.repository.markRead(detailItem.id, read = true)
                                            }
                                        }
                                        DetailScreen(
                                            item = detailItem,
                                            onBack = { pop() },
                                            onToggleRead = { scope.launch { app.repository.toggleRead(detailItem.id) } },
                                            onToggleStar = { scope.launch { app.repository.toggleStar(detailItem.id) } },
                                            onReprocess = {
                                                app.captureCoordinator.enqueueAiPipeline(detailItem.id)
                                                Toast.makeText(this@MainActivity, "已重新加入提炼队列", Toast.LENGTH_SHORT).show()
                                            },
                                            onDelete = {
                                                val id = detailItem.id
                                                pop()
                                                scope.launch { app.repository.deleteCapture(id) }
                                            },
                                        )
                                    } else {
                                        LaunchedEffect(Unit) { pop() }
                                    }
                                }
                                SubRoute.Search -> SearchScreen(
                                    captures = captures,
                                    onBack = { pop() },
                                    onOpenCapture = { push(SubRoute.Detail(it.id)) },
                                )
                                SubRoute.Settings -> SettingsScreen(
                                    settings = settings,
                                    a11yConnected = a11yConnected,
                                    pendingCount = captures.count {
                                        it.status == CaptureStatus.PENDING ||
                                            it.status == CaptureStatus.FAILED ||
                                            it.status == CaptureStatus.COLLECTING
                                    },
                                    onBack = { pop() },
                                    onOpenAccessibilitySettings = {
                                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                    },
                                    onTriggerDelayedTest = {
                                        Toast.makeText(this@MainActivity, "3 秒后自动抓取当前屏幕", Toast.LENGTH_SHORT).show()
                                        app.captureCoordinator.triggerFromAiKey(delayOverrideMs = 3000L)
                                    },
                                    onInjectSamples = {
                                        scope.launch {
                                            injectSampleCaptures(app)
                                            Toast.makeText(this@MainActivity, "已注入 2 条演示收藏", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onReprocessPending = {
                                        app.captureCoordinator.reprocessPendingOrFailed()
                                    },
                                    onUpdateSettings = { next -> app.settingsStore.replace(next) },
                                    onTestConnection = { cfg -> app.aiClient.testConnection(cfg) },
                                )
                            }
                        }
                    }

                    CompositionLocalProvider(LocalTeakBackdrop provides shellBackdrop) {
                        FloatingBottomDock(
                            visible = backStack.isEmpty(),
                            activeTab = activeTab,
                            unreadCount = captures.count { !it.isRead },
                            onSelectTab = { activeTab = it },
                            onOpenSearch = { push(SubRoute.Search) },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val cid = intent.getStringExtra(EXTRA_CAPTURE_ID)
        if (!cid.isNullOrBlank()) {
            requestedCaptureId.value = cid
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private suspend fun generateUnreadDigest(
        app: SignalDigestApp,
        unreadItems: List<CaptureItem>,
        settings: AppSettings,
    ): String? {
        var fallbackReason: String? = null
        val md = if (settings.apiKey.isNotBlank()) {
            runCatching {
                app.aiClient.generateUnreadDigest(unreadItems, settings)
            }.getOrElse { err ->
                fallbackReason = err.message ?: err.javaClass.simpleName
                LocalFallbackSummarizer.buildLocalUnreadDigest(unreadItems)
            }
        } else {
            LocalFallbackSummarizer.buildLocalUnreadDigest(unreadItems)
        }
        app.repository.saveDailyDigest(
            DailyDigest(
                dateKey = UNREAD_DIGEST_KEY,
                generatedAt = System.currentTimeMillis(),
                markdownContent = md,
                itemCount = unreadItems.size,
                sourceIds = unreadItems.map { it.id },
            ),
        )
        return fallbackReason
    }

    private suspend fun injectSampleCaptures(app: SignalDigestApp) {
        val now = System.currentTimeMillis()
        val today = DigestDates.dateKeyFor(now)
        val tech = CaptureItem(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            updatedAt = now,
            digestDate = today,
            sourcePackage = "com.coolapk.market",
            sourceAppLabel = "酷安",
            sourceCategory = SourceCategory.TECH,
            rawText = "HyperOS 4 推荐用 RearCardBridge 配合 Shizuku 写背屏交互卡片，开源地址 https://github.com/octocat/Hello-World ，命令行调试 adb shell dumpsys usagestats",
            extractedUrls = listOf("https://github.com/octocat/Hello-World"),
            status = CaptureStatus.DONE,
            title = "HyperOS 背屏卡片与无障碍双路调试方案",
            summaryOneLiner = "用 Accessibility takeScreenshot 替代录屏授权，零弹窗完成图文收录",
            keyPoints = listOf(
                "Android 11+ 无障碍 takeScreenshot 免 MediaProjection 弹窗",
                "使用 TYPE_ACCESSIBILITY_OVERLAY 可免悬浮窗权限弹补抓胶囊",
                "结合本地 FTS4 与 LIKE 联合查询解决中文短词检索",
            ),
            caveats = listOf("连续截屏需间隔 >= 1000ms，否则系统返回限流错误码"),
            entities = listOf(
                CaptureEntity(EntityType.REPO, "octocat/Hello-World", "https://github.com/octocat/Hello-World"),
                CaptureEntity(EntityType.COMMAND, "调试命令", "adb shell dumpsys usagestats"),
            ),
            tags = listOf("HyperOS", "无障碍", "Android17"),
            aiModel = "本地演示样例",
        )

        val guide = CaptureItem(
            id = UUID.randomUUID().toString(),
            createdAt = now - 60_000L,
            updatedAt = now - 60_000L,
            digestDate = today,
            sourcePackage = "com.xingin.xhs",
            sourceAppLabel = "小红书",
            sourceCategory = SourceCategory.SOCIAL_GUIDE,
            rawText = "东京新干线 EX App 选 E 座能看到富士山，特大行李超过 160cm 必须提前预约末排席位，否则补票 1000 日元",
            status = CaptureStatus.DONE,
            title = "东海道新干线选座与大件行李避坑",
            summaryOneLiner = "去大阪选 E 座看富士山，超 160cm 行李务必免费预留末排席",
            keyPoints = listOf(
                "普通车厢 3+2 排布中 E 座靠富士山一侧",
                "三边之和 161-250cm 行李需通过 SmartEX 免费勾选特大行李席",
            ),
            caveats = listOf("未预约强行携带特大行李上车会被加收 1000 日元手续费"),
            entities = listOf(
                CaptureEntity(EntityType.PRICE, "未预约加收", "1000日元"),
            ),
            tags = listOf("出行", "新干线", "避坑"),
            aiModel = "本地演示样例",
            isStarred = true,
        )
        app.repository.upsert(tech)
        app.repository.upsert(guide)
    }

    companion object {
        const val EXTRA_CAPTURE_ID = "extra_capture_id"
        private const val UNREAD_DIGEST_KEY = "unread"
    }
}

@Composable
private fun FloatingBottomDock(
    visible: Boolean,
    activeTab: RootTab,
    unreadCount: Int,
    onSelectTab: (RootTab) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val feedIcon = rememberVectorPainter(DigestIcons.Feed)
    val digestIcon = rememberVectorPainter(DigestIcons.Digest)
    val starIcon = rememberVectorPainter(DigestIcons.Star)
    val starFilledIcon = rememberVectorPainter(DigestIcons.StarFilled)

    val items = remember(feedIcon, digestIcon, starIcon, starFilledIcon, unreadCount) {
        listOf(
            TeakFloatingTabItem(
                key = RootTab.FEED.key,
                label = RootTab.FEED.label,
                selectedIcon = feedIcon,
                unselectedIcon = feedIcon,
                badge = if (unreadCount > 0) unreadCount.coerceAtMost(99).toString() else null,
            ),
            TeakFloatingTabItem(
                key = RootTab.DIGEST.key,
                label = RootTab.DIGEST.label,
                selectedIcon = digestIcon,
                unselectedIcon = digestIcon,
            ),
            TeakFloatingTabItem(
                key = RootTab.STARRED.key,
                label = RootTab.STARRED.label,
                selectedIcon = starFilledIcon,
                unselectedIcon = starIcon,
            ),
        )
    }

    val height = TeakFloatingTabBarDefaults.CurrentHeight
    val gap = TeakFloatingTabBarDefaults.DetachedSpacing

    AnimatedVisibility(
        visible = visible,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
        enter = slideInVertically { it * 2 } + fadeIn(),
        exit = slideOutVertically { it * 2 } + fadeOut(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TeakFloatingTabBar(
                items = items,
                selectedKey = activeTab.key,
                onItemSelected = { item ->
                    onSelectTab(RootTab.entries.first { it.key == item.key })
                },
                modifier = Modifier.weight(1f, fill = false),
                layout = TeakFloatingTabLayout.Stacked,
                selectedContentColor = DigestAccent,
            )
            Spacer(Modifier.width(gap))
            TeakGlassIconButton(
                onClick = onOpenSearch,
                size = height,
            ) {
                Glyph(
                    icon = DigestIcons.Search,
                    tint = colors.onSurface,
                    size = TeakFloatingTabBarDefaults.DetachedIconSize,
                )
            }
        }
    }
}

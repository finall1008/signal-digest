package dev.finall.signaldigest.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import com.aritxonly.teak.common.settings.TeakSettingsActionRow
import com.aritxonly.teak.common.settings.TeakSettingsCard
import com.aritxonly.teak.common.settings.TeakSettingsDropdownRow
import com.aritxonly.teak.common.settings.TeakSettingsPage
import com.aritxonly.teak.common.settings.TeakSettingsSwitchRow
import com.aritxonly.teak.common.settings.TeakSettingsValueRow
import dev.finall.signaldigest.model.AiProvider
import dev.finall.signaldigest.model.AppSettings
import dev.finall.signaldigest.ui.DigestAccent
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SettingsScreen(
    settings: AppSettings,
    a11yConnected: Boolean,
    pendingCount: Int,
    onBack: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onTriggerDelayedTest: () -> Unit,
    onInjectSamples: () -> Unit,
    onReprocessPending: () -> Unit,
    onUpdateSettings: (AppSettings) -> Unit,
    onTestConnection: suspend (AppSettings) -> String,
) {
    BackHandler(onBack = onBack)

    val pageState = rememberTeakPageScrollState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme

    var baseUrl by remember(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var model by remember(settings.model) { mutableStateOf(settings.model) }
    var opencodeSessionId by remember(settings.opencodeSessionId) { mutableStateOf(settings.opencodeSessionId) }
    var customPrompt by remember(settings.customPrompt) { mutableStateOf(settings.customPrompt) }
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }

    fun persist(provider: AiProvider = settings.apiProvider): AppSettings {
        val next = settings.copy(
            apiProvider = provider,
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            model = model.trim(),
            opencodeSessionId = opencodeSessionId.trim(),
            customPrompt = customPrompt.trim(),
        )
        onUpdateSettings(next)
        return next
    }

    TeakPageScaffold(
        title = "设置",
        onBack = onBack,
        showBackButton = true,
        pageState = pageState,
    ) {
        TeakSettingsPage(
            title = "设置",
            subtitle = "AI 键触发、本地提炼与多模态接口",
            pageState = pageState,
            contentPadding = PaddingValues(
                start = TeakChromeDefaults.ContentHorizontalPadding,
                end = TeakChromeDefaults.ContentHorizontalPadding,
                top = TeakChromeDefaults.ContentTopPadding,
                bottom = 80.dp,
            ),
        ) {
            item(key = "sec_a11y") {
                TeakSettingsCard("触发与无障碍") {
                    TeakSettingsValueRow(
                        title = "无障碍抓屏服务",
                        value = if (a11yConnected) "已连接" else "未开启",
                    )
                    TeakSettingsActionRow(
                        title = if (a11yConnected) "管理无障碍权限" else "前往系统设置开启",
                        color = if (a11yConnected) null else DigestAccent,
                        onClick = onOpenAccessibilitySettings,
                    )
                    BasicComponent(
                        title = "小米 AI 键绑定说明",
                        summary = "设置 → AI键 → 单击AI键 → 打开应用 → 选择橙色「一键瞬摘」。",
                    )
                }
            }

            item(key = "sec_ai") {
                TeakSettingsCard("AI 提炼引擎（留空 Key 自动本地提炼）") {
                    TeakSettingsDropdownRow(
                        title = "模型协议",
                        options = AiProvider.entries.map { it.label },
                        selected = settings.apiProvider.ordinal,
                        onSelected = { idx ->
                            val target = AiProvider.entries[idx]
                            val trimmedUrl = baseUrl.trim()
                            val trimmedModel = model.trim()
                            when (target) {
                                AiProvider.OPENCODE -> {
                                    if (trimmedUrl.isEmpty() ||
                                        trimmedUrl.contains("api.openai.com", ignoreCase = true) ||
                                        trimmedUrl.contains("generativelanguage.googleapis.com", ignoreCase = true)
                                    ) {
                                        baseUrl = "https://opencode.ai/zen/go/v1"
                                    }
                                    if (trimmedModel.isEmpty() ||
                                        trimmedModel == "gpt-4o-mini" ||
                                        trimmedModel == "gemini-2.5-flash"
                                    ) {
                                        model = "kimi-k2.5"
                                    }
                                }
                                AiProvider.GEMINI -> {
                                    if (trimmedUrl.isEmpty() ||
                                        trimmedUrl.contains("openai.com", ignoreCase = true) ||
                                        trimmedUrl.contains("opencode.ai", ignoreCase = true)
                                    ) {
                                        baseUrl = "https://generativelanguage.googleapis.com"
                                    }
                                    if (trimmedModel.isEmpty() ||
                                        trimmedModel == "gpt-4o-mini" ||
                                        trimmedModel == "kimi-k2.5"
                                    ) {
                                        model = "gemini-2.5-flash"
                                    }
                                }
                                AiProvider.OPENAI_COMPAT -> {
                                    if (trimmedUrl.isEmpty() ||
                                        trimmedUrl.contains("googleapis.com", ignoreCase = true) ||
                                        trimmedUrl.contains("opencode.ai", ignoreCase = true)
                                    ) {
                                        baseUrl = "https://api.openai.com/v1"
                                    }
                                    if (trimmedModel.isEmpty() ||
                                        trimmedModel == "gemini-2.5-flash" ||
                                        trimmedModel == "kimi-k2.5"
                                    ) {
                                        model = "gpt-4o-mini"
                                    }
                                }
                            }
                            persist(target)
                        },
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = "Base URL",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        )
                        TextField(
                            value = model,
                            onValueChange = { model = it },
                            label = "模型名称",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = "API Key",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        )
                        if (settings.apiProvider == AiProvider.OPENCODE ||
                            baseUrl.contains("opencode", ignoreCase = true) ||
                            opencodeSessionId.isNotBlank()
                        ) {
                            TextField(
                                value = opencodeSessionId,
                                onValueChange = { opencodeSessionId = it },
                                label = "x-opencode-session（留空自动生成 ses_...）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        TextField(
                            value = customPrompt,
                            onValueChange = { customPrompt = it },
                            label = "自定义提炼偏好（可选）",
                            singleLine = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    TeakSettingsSwitchRow(
                        title = "显示 API Key 明文",
                        checked = showKey,
                        onCheckedChange = { showKey = it },
                    )
                    TeakSettingsActionRow(
                        title = "保存模型配置",
                        color = DigestAccent,
                    ) {
                        persist()
                        Toast.makeText(context, "配置已保存", Toast.LENGTH_SHORT).show()
                    }
                    TeakSettingsActionRow(
                        title = if (testing) "正在测试连通性…" else "测试模型连接",
                        trailing = testResult.orEmpty().take(18),
                    ) {
                        val next = persist()
                        if (!testing) {
                            testing = true
                            scope.launch {
                                val res = runCatching { "成功 · ${onTestConnection(next)}" }
                                    .getOrElse { "失败 · ${it.message}" }
                                testResult = res
                                testing = false
                                Toast.makeText(context, res, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    if (!testResult.isNullOrBlank()) {
                        Text(
                            text = testResult.orEmpty(),
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            item(key = "sec_pipeline") {
                TeakSettingsCard("捕获管道开关") {
                    TeakSettingsSwitchRow(
                        title = "多模态附带屏幕截图",
                        description = "调用大模型时同时传截图，能看懂代码、表格与照片细节",
                        checked = settings.attachScreenshot,
                        onCheckedChange = { onUpdateSettings(settings.copy(attachScreenshot = it)) },
                    )
                    TeakSettingsSwitchRow(
                        title = "外链与 GitHub 自动拉取正文",
                        description = "识别到文章链接或 GitHub 仓库时，后台自动抓取正文或 README 补全内容",
                        checked = settings.enableGithubEnrich,
                        onCheckedChange = { onUpdateSettings(settings.copy(enableGithubEnrich = it)) },
                    )
                    TeakSettingsSwitchRow(
                        title = "显示「+ 补抓一屏」悬浮胶囊",
                        description = "触发后在右侧边缘悬停 4 秒，点击可继续收评论区或下一页",
                        checked = settings.enableAppendOverlay,
                        onCheckedChange = { onUpdateSettings(settings.copy(enableAppendOverlay = it)) },
                    )
                }
            }

            item(key = "sec_tools") {
                TeakSettingsCard("验证与维护") {
                    TeakSettingsActionRow(
                        title = "延时 3 秒测试抓当前屏",
                        color = DigestAccent,
                        onClick = onTriggerDelayedTest,
                    )
                    TeakSettingsActionRow(
                        title = "注入演示卡片（技术 + 出行攻略）",
                        onClick = onInjectSamples,
                    )
                    TeakSettingsActionRow(
                        title = "重跑待处理条目",
                        trailing = if (pendingCount > 0) "$pendingCount 条" else "0",
                        onClick = onReprocessPending,
                    )
                }
            }
        }
    }
}

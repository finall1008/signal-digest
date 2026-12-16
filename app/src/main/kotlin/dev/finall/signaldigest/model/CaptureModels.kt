package dev.finall.signaldigest.model

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable

@Serializable
enum class CaptureStatus {
    COLLECTING,
    PENDING,
    PROCESSING,
    DONE,
    FAILED,
}

@Serializable
enum class SourceCategory(val displayName: String) {
    TECH("技术极客"),
    SOCIAL_GUIDE("生活攻略"),
    LONG_READ("深度阅读"),
    VIDEO("视频信息"),
    CHAT("聊天沉淀"),
    OTHER("通用收藏"),
}

@Serializable
enum class EntityType(val label: String) {
    LINK("链接"),
    REPO("GitHub"),
    COMMAND("命令"),
    PACKAGE("包名"),
    PRICE("价格"),
}

@Serializable
data class CaptureEntity(
    val type: EntityType,
    val label: String,
    val value: String,
)

@Serializable
data class CaptureItem(
    val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val digestDate: String,
    val sourcePackage: String,
    val sourceAppLabel: String,
    val sourceCategory: SourceCategory,
    val rawText: String,
    val extractedUrls: List<String> = emptyList(),
    val screenshotPaths: List<String> = emptyList(),
    val fetchedContext: String = "",
    val status: CaptureStatus = CaptureStatus.PENDING,
    val title: String = "",
    val summaryOneLiner: String = "",
    val keyPoints: List<String> = emptyList(),
    val caveats: List<String> = emptyList(),
    val entities: List<CaptureEntity> = emptyList(),
    val tags: List<String> = emptyList(),
    val aiModel: String = "",
    val aiError: String = "",
    val isRead: Boolean = false,
    val isStarred: Boolean = false,
)

@Serializable
data class DailyDigest(
    val dateKey: String,
    val generatedAt: Long,
    val markdownContent: String,
    val itemCount: Int,
    val sourceIds: List<String> = emptyList(),
)

@Serializable
enum class AiProvider(val label: String) {
    OPENAI_COMPAT("OpenAI 兼容接口"),
    OPENCODE("OpenCode 套餐 (Go / Zen)"),
    GEMINI("Google Gemini"),
}

data class AppSettings(
    val apiProvider: AiProvider = AiProvider.OPENAI_COMPAT,
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val opencodeSessionId: String = "",
    val attachScreenshot: Boolean = true,
    val enableGithubEnrich: Boolean = true,
    val enableAppendOverlay: Boolean = true,
    val captureDelayMs: Long = 180L,
    val customPrompt: String = "",
)

object DigestDates {
    private val dayFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun dateKeyFor(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        return Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate().format(dayFormatter)
    }

    fun todayKey(zoneId: ZoneId = ZoneId.systemDefault()): String {
        return dateKeyFor(System.currentTimeMillis(), zoneId)
    }
}

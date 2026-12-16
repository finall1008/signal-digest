package dev.finall.signaldigest.ai

import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.EntityType
import dev.finall.signaldigest.model.SourceCategory
import dev.finall.signaldigest.ui.DigestMarkdownExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalFallbackSummarizerTest {

    @Test
    fun `extracts commands packages repos and prices locally without API key`() {
        val item = CaptureItem(
            id = "local-1",
            createdAt = 1_765_880_000_000L,
            updatedAt = 1_765_880_000_000L,
            digestDate = "2026-12-16",
            sourcePackage = "com.coolapk.market",
            sourceAppLabel = "酷安",
            sourceCategory = SourceCategory.TECH,
            rawText = """
                HyperOS 无线调试工具实测
                推荐搭配 dev.finall.rearcardbridge 使用，注意开启无障碍权限否则无法触发
                adb shell dumpsys usagestats
                开源仓库：https://github.com/octocat/Hello-World 硬件成本 199元
            """.trimIndent(),
        )

        val res = LocalFallbackSummarizer.summarize(item)
        assertEquals("HyperOS 无线调试工具实测", res.title)
        assertTrue(res.caveats.any { it.contains("注意") })
        assertTrue(res.entities.any { it.type == EntityType.COMMAND && it.value.contains("adb shell") })
        assertTrue(res.entities.any { it.type == EntityType.REPO && it.label == "octocat/Hello-World" })
        assertTrue(res.entities.any { it.type == EntityType.PACKAGE && it.value == "dev.finall.rearcardbridge" })
        assertTrue(res.entities.any { it.type == EntityType.PRICE && it.value.contains("199") })

        val enriched = item.copy(
            title = res.title,
            summaryOneLiner = res.oneLiner,
            keyPoints = res.keyPoints,
            caveats = res.caveats,
            entities = res.entities,
            tags = res.tags,
        )
        val md = DigestMarkdownExporter.formatSingle(enriched)
        assertTrue(md.contains("# HyperOS 无线调试工具实测"))
        assertTrue(md.contains("## 避坑与限制"))
        assertTrue(md.contains("adb shell dumpsys usagestats"))

        val dailyMd = LocalFallbackSummarizer.buildLocalDailyDigest("2026-12-16", listOf(enriched))
        assertTrue(dailyMd.contains("# 2026-12-16 个人情报简报"))
        assertTrue(dailyMd.contains("## 技术极客 (1)"))
    }

    @Test
    fun `strips inline leading url before extracting clean title`() {
        val sharedWithLeadingUrl = CaptureItem(
            id = "share-1",
            createdAt = 1_765_880_000_000L,
            updatedAt = 1_765_880_000_000L,
            digestDate = "2026-12-16",
            sourcePackage = "android.intent.action.SEND",
            sourceAppLabel = "系统分享",
            sourceCategory = SourceCategory.OTHER,
            rawText = "https://github.com/octocat/Hello-World SignalDigest 模拟器端到端测试，含 CLI 命令与中文搜索验证",
        )
        val res = LocalFallbackSummarizer.summarize(sharedWithLeadingUrl)
        assertTrue(res.title.startsWith("SignalDigest 模拟器端到端测试"))
        assertTrue(res.entities.any { it.type == EntityType.REPO && it.label == "octocat/Hello-World" })

        val bareGithubOnly = sharedWithLeadingUrl.copy(
            id = "share-2",
            rawText = "https://github.com/octocat/Hello-World",
        )
        val bareRes = LocalFallbackSummarizer.summarize(bareGithubOnly)
        assertEquals("octocat/Hello-World", bareRes.title)
    }

    @Test
    fun `builds local unread digest excluding empty state and formatting multi-date items`() {
        val emptyMd = LocalFallbackSummarizer.buildLocalUnreadDigest(emptyList())
        assertTrue(emptyMd.contains("当前暂无未读收藏"))

        val itemA = CaptureItem(
            id = "u1",
            createdAt = 1_765_880_000_000L,
            updatedAt = 1_765_880_000_000L,
            digestDate = "2026-12-15",
            sourcePackage = "com.coolapk.market",
            sourceAppLabel = "酷安",
            sourceCategory = SourceCategory.TECH,
            rawText = "Kotlin coroutine structured concurrency note",
            title = "协程结构化并发备忘",
            summaryOneLiner = "用 SupervisorScope 隔离失败传播",
        )
        val itemB = itemA.copy(
            id = "u2",
            digestDate = "2026-12-16",
            sourcePackage = "com.xingin.xhs",
            sourceAppLabel = "小红书",
            sourceCategory = SourceCategory.SOCIAL_GUIDE,
            title = "新干线行李预约",
            summaryOneLiner = "160cm 以上行李务必选末排席",
        )
        val unreadMd = LocalFallbackSummarizer.buildLocalUnreadDigest(listOf(itemA, itemB))
        assertTrue(unreadMd.contains("# 待读未消化合辑"))
        assertTrue(unreadMd.contains("**2** 条未读积压"))
        assertTrue(unreadMd.contains("2026-12-15"))
        assertTrue(unreadMd.contains("2026-12-16"))
        assertTrue(unreadMd.contains("协程结构化并发备忘"))
        assertTrue(unreadMd.contains("新干线行李预约"))
    }
}

package dev.finall.signaldigest.ai

import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.SourceCategory

data class PromptPair(
    val systemPrompt: String,
    val userPrompt: String,
)

/**
 * Generates source-aware, high-signal prompts that forbid vague summaries and enforce strict JSON.
 */
object SourcePromptRouter {

    fun buildForCapture(item: CaptureItem, customPrompt: String): PromptPair {
        val categoryGuidance = when (item.sourceCategory) {
            SourceCategory.TECH -> """
                场景：技术/极客内容（来源：${item.sourceAppLabel}）。
                要求：
                1. 必须完整保留仓库名、包名、命令行、版本号、性能参数、优缺点对比与原链接。
                2. 严禁出现"本文介绍了""作者分享了"等废话，直接写结论与用法。
                3. 若有安装/配置前提或兼容限制（如 Android 版本、Root/LSPosed 依赖），列入 caveats。
            """.trimIndent()
            SourceCategory.SOCIAL_GUIDE -> """
                场景：生活/消费/出行攻略（来源：${item.sourceAppLabel}）。
                要求：
                1. 去除标题党与情绪化修饰，提炼可执行事实（地点、价格、时间、型号、替代方案）。
                2. 把评论区或正文中的踩坑提醒、隐藏费用、真实缺点放进 caveats。
            """.trimIndent()
            SourceCategory.LONG_READ -> """
                场景：深度阅读或长图文（来源：${item.sourceAppLabel}）。
                要求：
                1. 用极高信息密度提炼核心论点、关键数据与反常识结论。
                2. 保留可追溯的出处或引用链接到 entities。
            """.trimIndent()
            SourceCategory.VIDEO -> """
                场景：视频页面或简介摘录（来源：${item.sourceAppLabel}）。
                要求：
                1. 提炼视频核心主题、提到的工具/项目/清单与关键时间点线索。
            """.trimIndent()
            SourceCategory.CHAT -> """
                场景：即时通讯碎片信息（来源：${item.sourceAppLabel}）。
                要求：
                1. 提炼待办结论、明确时间地点、口令/命令或核心判断，过滤寒暄气泡。
            """.trimIndent()
            SourceCategory.OTHER -> """
                场景：通用屏幕摘录（来源：${item.sourceAppLabel}）。
                要求：
                1. 直接归纳核心信息、关键数字、动作建议与重要实体。
            """.trimIndent()
        }

        val userCustom = customPrompt.trim()
        val extraRule = if (userCustom.isNotEmpty()) "\n用户附加偏好：\n$userCustom" else ""

        val systemPrompt = """
            你是用户的私人高信噪比情报编辑。请将屏幕视图树文本、补充链接信息和截图提炼为简洁、可检索、可直接行动的笔记。
            $categoryGuidance$extraRule

            必须只输出一个合法 JSON 对象（不要用 Markdown 说明包裹），字段固定为：
            {
              "title": "不超过22个字的精准标题，直击主题",
              "one_liner": "一句话点破核心价值或结论（不超过48字）",
              "key_points": ["要点1", "要点2", "要点3（最多5条，每条具体有信息量）"],
              "caveats": ["避坑/限制/前置条件（无则 []）"],
              "entities": [
                {"type": "LINK|REPO|COMMAND|PACKAGE|PRICE", "label": "简短名称", "value": "精确值/URL/命令"}
              ],
              "tags": ["2到4个简短中文或英文分类标签，不带#号"]
            }
        """.trimIndent()

        val userPrompt = buildString {
            appendLine("来源应用：${item.sourceAppLabel} (${item.sourcePackage})")
            if (item.extractedUrls.isNotEmpty()) {
                appendLine("提取到的 URL：")
                item.extractedUrls.take(10).forEach { appendLine("- $it") }
            }
            if (item.fetchedContext.isNotBlank()) {
                appendLine()
                appendLine("外链自动补全内容：")
                appendLine(item.fetchedContext.take(4000))
            }
            appendLine()
            appendLine("屏幕视图树文本：")
            appendLine(item.rawText.take(8000))
        }

        return PromptPair(systemPrompt = systemPrompt, userPrompt = userPrompt)
    }

    fun buildForUnreadDigest(items: List<CaptureItem>): PromptPair {
        val systemPrompt = """
            你是用户的私人待读清单编辑。下面提供用户最近囤积、尚未消化的长文、教程与攻略（共 ${items.size} 条未读收藏）。
            请完成：
            1. 跨来源、跨日期去重合并：如果多个条目讨论同一项目/工具/话题，合并为一个章节并标注来源；
            2. 按主题以二级标题 ## 分区（如「技术与工具」「实用攻略与避坑」「待查外链与命令速查」），无内容的分类跳过；
            3. 直给核心结论、关键参数/命令/价格与避坑前提，帮用户扫完决定哪些值得点开深读、哪些可直接标记清仓；禁止寒暄、假大空总结或免责声明。
            直接输出排版清爽的纯 Markdown 正文。
        """.trimIndent()

        val userPrompt = buildString {
            appendLine("当前共 ${items.size} 条未读待消化收藏：")
            items.forEachIndexed { idx, item ->
                appendLine()
                appendLine("### [${idx + 1}] ${item.title.ifBlank { item.sourceAppLabel }} (来源: ${item.sourceAppLabel} · 日期: ${item.digestDate})")
                if (item.summaryOneLiner.isNotBlank()) appendLine("一句话：${item.summaryOneLiner}")
                item.keyPoints.forEach { appendLine("- $it") }
                item.caveats.forEach { appendLine("- [避坑] $it") }
                item.entities.forEach { appendLine("- [${it.type.label}] ${it.label}: ${it.value}") }
                if (item.tags.isNotEmpty()) appendLine("标签：${item.tags.joinToString(", ")}")
            }
        }
        return PromptPair(systemPrompt = systemPrompt, userPrompt = userPrompt)
    }

    fun buildForDailyDigest(dateKey: String, items: List<CaptureItem>): PromptPair {
        val systemPrompt = """
            你是用户的每日个人情报主编。下面提供用户当天（$dateKey）的多次碎片收藏。
            请完成：
            1. 跨来源去重合并：如果多个条目讨论同一项目/工具/话题，合并为一个章节并标注来源；
            2. 按主题分段编排（如「技术与工具」「实用攻略与生活」「待查外链与命令速查」），无内容的分类跳过；
            3. 保留关键仓库、包名、命令、价格与避坑结论，禁止假大空总结。
            直接输出排版清爽的纯 Markdown 正文（以二级标题 ## 分区，不要重复写免责声明）。
        """.trimIndent()

        val userPrompt = buildString {
            appendLine("当日共 ${items.size} 条收藏：")
            items.forEachIndexed { idx, item ->
                appendLine()
                appendLine("### [${idx + 1}] ${item.title.ifBlank { item.sourceAppLabel }} (来源: ${item.sourceAppLabel})")
                if (item.summaryOneLiner.isNotBlank()) appendLine("一句话：${item.summaryOneLiner}")
                item.keyPoints.forEach { appendLine("- $it") }
                item.caveats.forEach { appendLine("- [避坑] $it") }
                item.entities.forEach { appendLine("- [${it.type.label}] ${it.label}: ${it.value}") }
                if (item.tags.isNotEmpty()) appendLine("标签：${item.tags.joinToString(", ")}")
            }
        }
        return PromptPair(systemPrompt = systemPrompt, userPrompt = userPrompt)
    }
}

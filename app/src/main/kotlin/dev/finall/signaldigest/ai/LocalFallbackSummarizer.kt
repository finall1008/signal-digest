package dev.finall.signaldigest.ai

import dev.finall.signaldigest.capture.ViewTreeExtractor
import dev.finall.signaldigest.model.CaptureEntity
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.EntityType

/**
 * Deterministic zero-config local summarizer used when no external AI API key is configured.
 * Extracts clean title, key points, commands, packages, GitHub repos, and caveats locally.
 */
object LocalFallbackSummarizer {

    private val urlInLineRegex = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val commandPrefixRegex = Regex(
        """^(?:adb|git|pip3?|python3?|npm|pnpm|yarn|cargo|su|sh|bash|curl|brew|docker|./gradlew|gradlew)\b.*""",
    )
    private val packageRegex = Regex("""\b(?:com|org|io|dev|top|cn|me|tv|uz)\.[a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+){1,4}\b""")
    private val priceRegex = Regex("""(?:¥|￥|\$|RMB\s*)\d+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?\s*(?:元|块)""")
    private val caveatKeywords = listOf("注意", "避坑", "不支持", "需", "前提", "失败", "限制", "警告", "报错", "权限")

    fun summarize(item: CaptureItem): AiSummaryResult {
        val lines = item.rawText
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("--- 补抓") }
            .distinct()

        val combined = buildString {
            append(item.rawText)
            if (item.fetchedContext.isNotBlank()) {
                append('\n')
                append(item.fetchedContext)
            }
        }
        val (urls, repos) = ViewTreeExtractor.extractUrlsAndRepos(combined)

        val cleanedTextLines = lines
            .map { it.replace(urlInLineRegex, " ").replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }

        val title = cleanedTextLines.firstOrNull { it.length >= 4 }
            ?.take(26)
            ?: repos.firstOrNull()
            ?: "${item.sourceAppLabel} 摘录"

        val remainingLines = cleanedTextLines.dropWhile { it.take(26) == title || it == title }
        val keyPoints = remainingLines
            .filter { it.length >= 2 }
            .take(4)
            .map { it.take(90) }
            .ifEmpty {
                if (item.screenshotPaths.isNotEmpty()) {
                    listOf("已截取 ${item.screenshotPaths.size} 帧原始画面，可在详情页查看完整文字与截图。")
                } else {
                    emptyList()
                }
            }

        val caveats = lines
            .filter { line -> caveatKeywords.any { kw -> line.contains(kw) } }
            .take(3)
            .map { it.take(80) }

        val entities = mutableListOf<CaptureEntity>()
        repos.take(3).forEach { slug ->
            entities.add(CaptureEntity(EntityType.REPO, slug, "https://github.com/$slug"))
        }
        urls.filterNot { u -> repos.any { u.equals("https://github.com/$it", ignoreCase = true) } }
            .take(4)
            .forEach { u ->
                entities.add(CaptureEntity(EntityType.LINK, u.removePrefix("https://").removePrefix("http://").take(28), u))
            }

        lines.filter { commandPrefixRegex.matches(it) }.take(3).forEach { cmd ->
            entities.add(CaptureEntity(EntityType.COMMAND, "命令", cmd.take(120)))
        }

        packageRegex.findAll(combined)
            .map { it.value }
            .filterNot { it == item.sourcePackage || it.endsWith(".com") || it.endsWith(".cn") }
            .distinct()
            .take(3)
            .forEach { pkg ->
                entities.add(CaptureEntity(EntityType.PACKAGE, "包名", pkg))
            }

        priceRegex.findAll(combined)
            .map { it.value.trim() }
            .distinct()
            .take(2)
            .forEach { p ->
                entities.add(CaptureEntity(EntityType.PRICE, "价格", p))
            }

        val oneLiner = when {
            item.fetchedContext.isNotBlank() -> {
                item.fetchedContext.lines().firstOrNull { it.startsWith("简介：") }
                    ?.removePrefix("简介：")?.take(48)
                    ?: keyPoints.firstOrNull()?.take(48).orEmpty()
            }
            cleanedTextLines.firstOrNull()?.let { it.length > 26 } == true -> {
                cleanedTextLines.first().take(52)
            }
            else -> keyPoints.firstOrNull()?.take(48).orEmpty()
        }

        val tags = buildList {
            add(item.sourceAppLabel)
            add(item.sourceCategory.displayName)
            if (repos.isNotEmpty()) add("GitHub")
            if (entities.any { it.type == EntityType.COMMAND }) add("CLI")
        }.distinct().take(4)

        return AiSummaryResult(
            title = title,
            oneLiner = oneLiner,
            keyPoints = keyPoints,
            caveats = caveats,
            entities = entities.distinctBy { it.value },
            tags = tags,
        )
    }

    fun buildLocalUnreadDigest(items: List<CaptureItem>): String {
        if (items.isEmpty()) return "# 待读未消化合辑\n\n当前暂无未读收藏。"
        val grouped = items.groupBy { it.sourceCategory }
        return buildString {
            appendLine("# 待读未消化合辑")
            appendLine()
            appendLine("> 当前共 **${items.size}** 条未读积压（本地即时汇总；点右上角刷新可调用大模型跨源去重编排，已读条目已自动排除）。")
            grouped.forEach { (category, list) ->
                appendLine()
                appendLine("## ${category.displayName} (${list.size})")
                list.forEach { item ->
                    val heading = item.title.ifBlank { item.sourceAppLabel }
                    appendLine()
                    appendLine("### $heading · `${item.sourceAppLabel}` · ${item.digestDate}")
                    if (item.summaryOneLiner.isNotBlank()) {
                        appendLine("- **结论**：${item.summaryOneLiner}")
                    }
                    item.keyPoints.take(3).forEach { kp ->
                        appendLine("- $kp")
                    }
                    item.caveats.take(2).forEach { cv ->
                        appendLine("- **避坑**：$cv")
                    }
                    item.entities.take(3).forEach { ent ->
                        appendLine("- [${ent.type.label}] `${ent.value}`")
                    }
                }
            }
        }.trim()
    }

    fun buildLocalDailyDigest(dateKey: String, items: List<CaptureItem>): String {
        if (items.isEmpty()) return "# $dateKey 个人情报简报\n\n当日暂无收藏条目。"
        val grouped = items.groupBy { it.sourceCategory }
        return buildString {
            appendLine("# $dateKey 个人情报简报")
            appendLine()
            appendLine("> 共收录 **${items.size}** 条碎片信息（本地规则汇总；填写 API Key 后可开启跨源大模型去重编排）。")
            grouped.forEach { (category, list) ->
                appendLine()
                appendLine("## ${category.displayName} (${list.size})")
                list.forEach { item ->
                    val heading = item.title.ifBlank { item.sourceAppLabel }
                    appendLine()
                    appendLine("### $heading · `${item.sourceAppLabel}`")
                    if (item.summaryOneLiner.isNotBlank()) {
                        appendLine("- **结论**：${item.summaryOneLiner}")
                    }
                    item.keyPoints.take(3).forEach { kp ->
                        appendLine("- $kp")
                    }
                    item.caveats.take(2).forEach { cv ->
                        appendLine("- **避坑**：$cv")
                    }
                    item.entities.take(3).forEach { ent ->
                        appendLine("- [${ent.type.label}] `${ent.value}`")
                    }
                }
            }
        }.trim()
    }
}

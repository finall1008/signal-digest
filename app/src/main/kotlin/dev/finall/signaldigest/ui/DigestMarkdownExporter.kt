package dev.finall.signaldigest.ui

import dev.finall.signaldigest.model.CaptureItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formats single captures or full daily digests into clean, portable Markdown.
 */
object DigestMarkdownExporter {

    fun formatSingle(item: CaptureItem): String = buildString {
        val timeText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            .format(Date(item.createdAt))
        appendLine("# ${item.title.ifBlank { item.sourceAppLabel }}")
        appendLine()
        appendLine("- 来源：`${item.sourceAppLabel}` (${item.sourceCategory.displayName})")
        appendLine("- 时间：$timeText")
        if (item.tags.isNotEmpty()) {
            appendLine("- 标签：${item.tags.joinToString(" ") { "#$it" }}")
        }
        if (item.summaryOneLiner.isNotBlank()) {
            appendLine()
            appendLine("> ${item.summaryOneLiner}")
        }
        if (item.keyPoints.isNotEmpty()) {
            appendLine()
            appendLine("## 核心要点")
            item.keyPoints.forEach { appendLine("- $it") }
        }
        if (item.caveats.isNotEmpty()) {
            appendLine()
            appendLine("## 避坑与限制")
            item.caveats.forEach { appendLine("- $it") }
        }
        if (item.entities.isNotEmpty()) {
            appendLine()
            appendLine("## 关键链接与命令")
            item.entities.forEach { appendLine("- **${it.type.label}** (${it.label}): `${it.value}`") }
        }
        if (item.fetchedContext.isNotBlank()) {
            appendLine()
            appendLine("## 外链补充信息")
            appendLine(item.fetchedContext)
        }
        if (item.rawText.isNotBlank()) {
            appendLine()
            appendLine("## 原始屏幕摘录")
            appendLine("```text")
            appendLine(item.rawText)
            appendLine("```")
        }
    }.trim()
}

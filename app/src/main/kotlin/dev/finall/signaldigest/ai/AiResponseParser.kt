package dev.finall.signaldigest.ai

import dev.finall.signaldigest.model.CaptureEntity
import dev.finall.signaldigest.model.EntityType
import org.json.JSONArray
import org.json.JSONObject

data class AiSummaryResult(
    val title: String,
    val oneLiner: String,
    val keyPoints: List<String>,
    val caveats: List<String>,
    val entities: List<CaptureEntity>,
    val tags: List<String>,
)

/**
 * Tolerant JSON parser for LLM responses, handling fenced code blocks and partial fields.
 */
object AiResponseParser {

    fun parseSummary(rawOutput: String): AiSummaryResult {
        val jsonPayload = extractJsonObject(rawOutput)
        val obj = JSONObject(jsonPayload)

        val title = obj.optString("title", "").trim()
        val oneLiner = obj.optString("one_liner", "").trim()
        val keyPoints = readStringArray(obj.optJSONArray("key_points")).take(6)
        val caveats = readStringArray(obj.optJSONArray("caveats")).take(5)
        val tags = readStringArray(obj.optJSONArray("tags"))
            .map { it.removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(5)

        val entities = mutableListOf<CaptureEntity>()
        val entityArray = obj.optJSONArray("entities")
        if (entityArray != null) {
            for (i in 0 until entityArray.length()) {
                val e = entityArray.optJSONObject(i) ?: continue
                val rawType = e.optString("type", "LINK").trim().uppercase()
                val type = runCatching { EntityType.valueOf(rawType) }.getOrDefault(EntityType.LINK)
                val label = e.optString("label", "").trim()
                val value = e.optString("value", "").trim()
                if (value.isNotEmpty()) {
                    entities.add(
                        CaptureEntity(
                            type = type,
                            label = label.ifEmpty { type.label },
                            value = value,
                        ),
                    )
                }
            }
        }

        return AiSummaryResult(
            title = title.ifBlank { oneLiner.take(22) },
            oneLiner = oneLiner,
            keyPoints = keyPoints,
            caveats = caveats,
            entities = entities.distinctBy { it.value },
            tags = tags,
        )
    }

    internal fun extractJsonObject(raw: String): String {
        var text = raw.trim()
        val fenceRegex = Regex("""```(?:json)?\s*(\{.*\})\s*```""", RegexOption.DOT_MATCHES_ALL)
        val fenced = fenceRegex.find(text)
        if (fenced != null) {
            text = fenced.groupValues[1].trim()
        } else {
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start >= 0 && end > start) {
                text = text.substring(start, end + 1)
            }
        }
        return text
    }

    private fun readStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty() && s != "null") {
                list.add(s)
            }
        }
        return list
    }
}

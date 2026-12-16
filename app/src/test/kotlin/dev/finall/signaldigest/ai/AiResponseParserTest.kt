package dev.finall.signaldigest.ai

import dev.finall.signaldigest.model.EntityType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiResponseParserTest {

    @Test
    fun `parses fenced markdown json response tolerantly`() {
        val raw = """
            ```json
            {
              "title": "Android 17 无障碍截屏新方案",
              "one_liner": "使用 takeScreenshot 替代 MediaProjection，免除系统录制弹窗。",
              "key_points": [
                "无需用户每次确认录屏权限",
                "结合 TYPE_ACCESSIBILITY_OVERLAY 实现零权限悬浮胶囊"
              ],
              "caveats": ["截屏间隔必须大于 1 秒"],
              "entities": [
                {"type": "COMMAND", "label": "调试", "value": "adb shell dumpsys accessibility"},
                {"type": "UNKNOWN_TYPE", "label": "文档", "value": "https://developer.android.com"}
              ],
              "tags": ["#Android17", "无障碍", "无障碍"]
            }
            ```
        """.trimIndent()

        val parsed = AiResponseParser.parseSummary(raw)

        assertEquals("Android 17 无障碍截屏新方案", parsed.title)
        assertEquals(2, parsed.keyPoints.size)
        assertEquals(listOf("截屏间隔必须大于 1 秒"), parsed.caveats)
        assertEquals(2, parsed.entities.size)
        assertEquals(EntityType.COMMAND, parsed.entities[0].type)
        assertEquals(EntityType.LINK, parsed.entities[1].type)
        assertEquals(listOf("Android17", "无障碍"), parsed.tags)
        assertTrue(parsed.oneLiner.contains("takeScreenshot"))
    }
}

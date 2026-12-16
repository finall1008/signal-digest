package dev.finall.signaldigest.capture

import dev.finall.signaldigest.model.SourceCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewTreeExtractorTest {

    @Test
    fun `extracts sorted deduplicated text without status bar or UI noise`() {
        val nodes = listOf(
            NodeSnapshot(text = "17:45", contentDescription = null, top = 20, left = 30),
            NodeSnapshot(text = "95%", contentDescription = null, top = 25, left = 950),
            NodeSnapshot(text = "分享", contentDescription = null, top = 2200, left = 800),
            NodeSnapshot(text = "这是第二行内容 https://github.com/octocat/Hello-World", contentDescription = null, top = 400, left = 20),
            NodeSnapshot(text = "第一行标题：HyperOS 性能调优", contentDescription = null, top = 220, left = 20),
            NodeSnapshot(text = "第一行标题：HyperOS 性能调优", contentDescription = null, top = 222, left = 22),
            NodeSnapshot(text = "不可见隐藏节点", contentDescription = null, top = 500, left = 20, visibleToUser = false),
        )

        val result = ViewTreeExtractor.extract(nodes)
        val lines = result.text.lines()

        assertEquals(2, lines.size)
        assertEquals("第一行标题：HyperOS 性能调优", lines[0])
        assertTrue(lines[1].contains("Hello-World"))
        assertFalse(result.text.contains("17:45"))
        assertFalse(result.text.contains("不可见隐藏节点"))
        assertEquals(listOf("octocat/Hello-World"), result.githubRepos)
        assertTrue(result.urls.contains("https://github.com/octocat/Hello-World"))
    }

    @Test
    fun `maps known geek and social packages to expected categories`() {
        val xMeta = ViewTreeExtractor.resolveSource("com.twitter.android")
        assertEquals("X", xMeta.appLabel)
        assertEquals(SourceCategory.TECH, xMeta.category)

        val xhsMeta = ViewTreeExtractor.resolveSource("com.xingin.xhs")
        assertEquals("小红书", xhsMeta.appLabel)
        assertEquals(SourceCategory.SOCIAL_GUIDE, xhsMeta.category)

        val zhihuMeta = ViewTreeExtractor.resolveSource("com.github.zly2006.zhplus")
        assertEquals("知乎+", zhihuMeta.appLabel)
        assertEquals(SourceCategory.LONG_READ, zhihuMeta.category)
    }
}

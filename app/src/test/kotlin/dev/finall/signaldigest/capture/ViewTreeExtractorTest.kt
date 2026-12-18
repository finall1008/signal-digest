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

    @Test
    fun `retains offscreen vertical article nodes while dropping adjacent horizontal tabs and icon noise`() {
        val nodes = listOf(
            NodeSnapshot(
                text = null,
                contentDescription = "搜索正文",
                className = "android.widget.ImageButton",
                top = 120,
                left = 860,
                right = 940,
                bottom = 200,
                isClickable = true,
            ),
            NodeSnapshot(
                text = null,
                contentDescription = "更多选项",
                className = "android.widget.ImageView",
                top = 120,
                left = 960,
                right = 1040,
                bottom = 200,
                isClickable = true,
            ),
            NodeSnapshot(
                text = null,
                contentDescription = "作者头像",
                className = "android.widget.ImageView",
                top = 240,
                left = 40,
                right = 120,
                bottom = 320,
            ),
            NodeSnapshot(
                text = "第一段可见正文：讨论无障碍抓取架构的通用取舍。",
                contentDescription = null,
                className = "android.widget.TextView",
                top = 420,
                left = 40,
                right = 1040,
                bottom = 520,
                visibleToUser = true,
                inScrollableContainer = true,
            ),
            NodeSnapshot(
                text = "第二段屏外长文：位于 WebView 视口下方，但已挂载在无障碍树中应完整保留。",
                contentDescription = null,
                className = "android.widget.TextView",
                top = 2680,
                left = 40,
                right = 1040,
                bottom = 2860,
                visibleToUser = false,
                inScrollableContainer = true,
            ),
            NodeSnapshot(
                text = "相邻 ViewPager 页签的正文不应混入当前文章",
                contentDescription = null,
                className = "android.widget.TextView",
                top = 420,
                left = 1120,
                right = 2120,
                bottom = 560,
                visibleToUser = false,
                inScrollableContainer = true,
            ),
            NodeSnapshot(
                text = null,
                contentDescription = "某些自绘卡片会把完整正文放在无障碍描述里，带标点且足够长应当保留。",
                className = "android.view.View",
                top = 900,
                left = 40,
                right = 1040,
                bottom = 1080,
                visibleToUser = true,
                isClickable = true,
            ),
        )

        val result = ViewTreeExtractor.extract(nodes, screenWidth = 1080)

        assertFalse(result.text.contains("搜索正文"))
        assertFalse(result.text.contains("更多选项"))
        assertFalse(result.text.contains("作者头像"))
        assertFalse(result.text.contains("相邻 ViewPager 页签"))
        assertTrue(result.text.contains("第一段可见正文"))
        assertTrue(result.text.contains("第二段屏外长文"))
        assertTrue(result.text.contains("某些自绘卡片会把完整正文放在无障碍描述里"))
    }

    @Test
    fun `extracts bare domain URL from browser address bar node`() {
        val nodes = listOf(
            NodeSnapshot(
                text = "blog.example.com/posts/android-accessibility-guide",
                contentDescription = null,
                className = "android.widget.EditText",
                top = 130,
                left = 120,
                right = 900,
                bottom = 210,
                viewIdResourceName = "com.android.chrome:id/url_bar",
            ),
            NodeSnapshot(
                text = "Android 无障碍正文抓取指南",
                contentDescription = null,
                top = 340,
                left = 40,
                right = 1000,
                bottom = 420,
            ),
        )

        val result = ViewTreeExtractor.extract(nodes, screenWidth = 1080)
        assertTrue(result.urls.contains("https://blog.example.com/posts/android-accessibility-guide"))
    }
}

package dev.finall.signaldigest.ai

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkEnricherTest {

    @Test
    fun `extracts readable article body from general HTML URL`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val html = """
                <!DOCTYPE html>
                <html>
                <head>
                  <title>通用正文抽取测试页</title>
                  <style>.nav { color: red; }</style>
                </head>
                <body>
                  <header><nav>首页 归档 关于</nav></header>
                  <article>
                    <h1>为什么通用抓取比逐平台适配更持久</h1>
                    <p>在移动端信息采集场景里，给每个内容平台单独逆向接口和维护签名算法成本极高，一旦对方改版就会大面积失效。</p>
                    <p>相比之下，先通过无障碍视图树保留滚动容器中的屏外文本，再对标准开放网页执行通用 HTML 正文抽取，可以在零平台特判的前提下覆盖绝大多数深度阅读场景 &amp; 保持长期稳定。</p>
                  </article>
                  <footer>Copyright 2026</footer>
                  <script>console.log("ignore me")</script>
                </body>
                </html>
            """.trimIndent()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/html; charset=utf-8")
                    .setBody(html),
            )

            val url = server.url("/post/general-capture").toString()
            val enricher = LinkEnricher()
            val enriched = enricher.enrich("阅读文章 $url", listOf(url))

            assertTrue(enriched.contains("网页正文补全：通用正文抽取测试页"))
            assertTrue(enriched.contains("为什么通用抓取比逐平台适配更持久"))
            assertTrue(enriched.contains("零平台特判的前提下覆盖绝大多数深度阅读场景 & 保持长期稳定"))
            assertFalse(enriched.contains("console.log"))
            assertFalse(enriched.contains("首页 归档 关于"))
            assertFalse(enriched.contains("Copyright 2026"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `silently drops anti-bot or login wall pages`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val blockedHtml = """
                <html>
                <head><title>安全验证 - 请先登录</title></head>
                <body>
                  <main>
                    <p>系统检测到当前网络环境异常，为了保障您的账号安全，请完成人机验证后继续浏览完整回答内容，或前往客户端登录后查看详情页面。若多次失败请稍后重试，给您带来的不便敬请谅解。</p>
                  </main>
                </body>
                </html>
            """.trimIndent()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/html; charset=utf-8")
                    .setBody(blockedHtml),
            )

            val url = server.url("/question/blocked").toString()
            val enricher = LinkEnricher()
            val enriched = enricher.enrich(url, listOf(url))

            assertEquals("", enriched)
        } finally {
            server.shutdown()
        }
    }
}

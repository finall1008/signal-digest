package dev.finall.signaldigest.ai

import dev.finall.signaldigest.model.AiProvider
import dev.finall.signaldigest.model.AppSettings
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.SourceCategory
import java.io.File
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiClientTest {

    @Test
    fun `sends multimodal openai compatible request and parses structured result`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val responseJson = """
                {
                  "choices": [
                    {
                      "message": {
                        "content": "{\"title\":\"测试标题\",\"one_liner\":\"核心结论\",\"key_points\":[\"第一点\"],\"caveats\":[],\"entities\":[],\"tags\":[\"技术\"]}"
                      }
                    }
                  ]
                }
            """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(responseJson))

            val tempImg = File.createTempFile("shot", ".jpg").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4))
                deleteOnExit()
            }

            val client = AiClient()
            val item = CaptureItem(
                id = "1",
                createdAt = 1000L,
                updatedAt = 1000L,
                digestDate = "2026-12-16",
                sourcePackage = "com.twitter.android",
                sourceAppLabel = "X",
                sourceCategory = SourceCategory.TECH,
                rawText = "Testing SignalDigest multimodal call",
                screenshotPaths = listOf(tempImg.absolutePath),
            )
            val settings = AppSettings(
                apiProvider = AiProvider.OPENAI_COMPAT,
                baseUrl = server.url("/v1").toString(),
                apiKey = "sk-test-key",
                model = "gpt-4o-mini",
                attachScreenshot = true,
            )

            val result = client.summarizeCapture(item, settings)
            assertEquals("测试标题", result.title)
            assertEquals(listOf("第一点"), result.keyPoints)

            val recorded = server.takeRequest()
            assertEquals("/v1/chat/completions", recorded.path)
            assertEquals("Bearer sk-test-key", recorded.getHeader("Authorization"))
            val bodyJson = JSONObject(recorded.body.readUtf8())
            assertEquals("gpt-4o-mini", bodyJson.getString("model"))
            val userMsg = bodyJson.getJSONArray("messages").getJSONObject(1)
            val contentArray = userMsg.getJSONArray("content")
            assertEquals(2, contentArray.length())
            assertEquals("image_url", contentArray.getJSONObject(1).getString("type"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `sends gemini generateContent request and parses response`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val geminiReply = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          {
                            "text": "{\"title\":\"Gemini摘录\",\"one_liner\":\"成功调用Gemini格式\",\"key_points\":[\"支持inline_data\"],\"caveats\":[],\"entities\":[],\"tags\":[\"Gemini\"]}"
                          }
                        ]
                      }
                    }
                  ]
                }
            """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(geminiReply))

            val client = AiClient()
            val item = CaptureItem(
                id = "2",
                createdAt = 1000L,
                updatedAt = 1000L,
                digestDate = "2026-12-16",
                sourcePackage = "com.xingin.xhs",
                sourceAppLabel = "小红书",
                sourceCategory = SourceCategory.SOCIAL_GUIDE,
                rawText = "测试攻略文本",
            )
            val settings = AppSettings(
                apiProvider = AiProvider.GEMINI,
                baseUrl = server.url("").toString().trimEnd('/'),
                apiKey = "AIza-test",
                model = "gemini-2.5-flash",
                attachScreenshot = false,
            )

            val result = client.summarizeCapture(item, settings)
            assertEquals("Gemini摘录", result.title)
            assertTrue(result.tags.contains("Gemini"))

            val recorded = server.takeRequest()
            assertEquals("/v1beta/models/gemini-2.5-flash:generateContent?key=AIza-test", recorded.path)
            assertNull(recorded.getHeader("x-opencode-session"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `attaches x-opencode-session header automatically for OPENCODE provider`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[{"message":{"content":"OK"}}]}"""))
            val client = AiClient()
            val settings = AppSettings(
                apiProvider = AiProvider.OPENCODE,
                baseUrl = server.url("/zen/go/v1").toString(),
                apiKey = "oc-key",
                model = "kimi-k2.5",
            )

            val res = client.testConnection(settings)
            assertEquals("OK", res)

            val recorded = server.takeRequest()
            assertEquals("/zen/go/v1/chat/completions", recorded.path)
            val sessionHeader = recorded.getHeader("x-opencode-session").orEmpty()
            assertTrue(
                "Expected ses_<64 hex> session header, got $sessionHeader",
                Regex("^ses_[0-9a-f]{64}$").matches(sessionHeader),
            )
            assertEquals("opencode", recorded.getHeader("x-opencode-client"))
            assertEquals("opencode/1.2.0", recorded.getHeader("User-Agent"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `attaches x-opencode-session when baseUrl contains opencode or custom session is set`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val reply = """{"choices":[{"message":{"content":"OK"}}]}"""
            server.enqueue(MockResponse().setResponseCode(200).setBody(reply))
            server.enqueue(MockResponse().setResponseCode(200).setBody(reply))
            server.enqueue(MockResponse().setResponseCode(200).setBody(reply))

            val client = AiClient()

            // 1. URL containing opencode triggers auto-generated header even under OPENAI_COMPAT
            client.testConnection(
                AppSettings(
                    apiProvider = AiProvider.OPENAI_COMPAT,
                    baseUrl = server.url("/opencode/v1").toString(),
                    apiKey = "k1",
                    model = "m1",
                ),
            )
            val req1 = server.takeRequest()
            assertTrue(Regex("^ses_[0-9a-f]{64}$").matches(req1.getHeader("x-opencode-session").orEmpty()))

            // 2. Custom opencodeSessionId is passed through verbatim
            client.testConnection(
                AppSettings(
                    apiProvider = AiProvider.OPENAI_COMPAT,
                    baseUrl = server.url("/v1").toString(),
                    apiKey = "k2",
                    model = "m2",
                    opencodeSessionId = "ses_custom_123",
                ),
            )
            val req2 = server.takeRequest()
            assertEquals("ses_custom_123", req2.getHeader("x-opencode-session"))

            // 3. Regular OpenAI-compatible URL with blank custom session sends no opencode header
            client.testConnection(
                AppSettings(
                    apiProvider = AiProvider.OPENAI_COMPAT,
                    baseUrl = server.url("/v1").toString(),
                    apiKey = "k3",
                    model = "m3",
                ),
            )
            val req3 = server.takeRequest()
            assertNull(req3.getHeader("x-opencode-session"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `retries without response_format when endpoint rejects json_object with HTTP 400`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(400)
                    .setBody("""{"error":"response_format json_object is not supported"}"""),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"choices":[{"message":{"content":"{\"title\":\"降级成功\",\"one_liner\":\"去掉response_format后成功\",\"key_points\":[\"兼容模型\"],\"caveats\":[],\"entities\":[],\"tags\":[\"OpenCode\"]}"}}]}""",
                    ),
            )

            val client = AiClient()
            val item = CaptureItem(
                id = "cap-opencode",
                createdAt = 1000L,
                updatedAt = 1000L,
                digestDate = "2026-12-16",
                sourcePackage = "com.xingin.xhs",
                sourceAppLabel = "小红书",
                sourceCategory = SourceCategory.SOCIAL_GUIDE,
                rawText = "OpenCode fallback test",
            )
            val settings = AppSettings(
                apiProvider = AiProvider.OPENCODE,
                baseUrl = server.url("/zen/go/v1").toString(),
                apiKey = "oc-key",
                model = "kimi-k2.5",
                attachScreenshot = false,
            )

            val result = client.summarizeCapture(item, settings)
            assertEquals("降级成功", result.title)
            assertEquals(2, server.requestCount)

            val firstReq = server.takeRequest()
            val firstBody = JSONObject(firstReq.body.readUtf8())
            assertTrue(firstBody.has("response_format"))

            val secondReq = server.takeRequest()
            val secondBody = JSONObject(secondReq.body.readUtf8())
            assertTrue(!secondBody.has("response_format"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `generates unread digest with opencode session header and unread items payload`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"choices":[{"message":{"content":"## 待读汇总\n- 已合并两条未读"}}]}"""),
            )

            val client = AiClient()
            val unreadItems = listOf(
                CaptureItem(
                    id = "u-1",
                    createdAt = 1000L,
                    updatedAt = 1000L,
                    digestDate = "2026-12-15",
                    sourcePackage = "com.github.zly2006.zhplus",
                    sourceAppLabel = "知乎+",
                    sourceCategory = SourceCategory.LONG_READ,
                    rawText = "Long technical essay",
                    title = "分布式缓存一致性长文",
                    summaryOneLiner = "比较 Lease 与 Canal 方案取舍",
                ),
                CaptureItem(
                    id = "u-2",
                    createdAt = 2000L,
                    updatedAt = 2000L,
                    digestDate = "2026-12-16",
                    sourcePackage = "com.twitter.android",
                    sourceAppLabel = "X",
                    sourceCategory = SourceCategory.TECH,
                    rawText = "OpenCode cache tips",
                    title = "OpenCode Session 缓存实践",
                    summaryOneLiner = "固定 x-opencode-session 复用前缀缓存",
                ),
            )
            val settings = AppSettings(
                apiProvider = AiProvider.OPENCODE,
                baseUrl = server.url("/zen/go/v1").toString(),
                apiKey = "oc-key",
                model = "kimi-k2.5",
            )

            val md = client.generateUnreadDigest(unreadItems, settings)
            assertTrue(md.contains("待读汇总"))

            val req = server.takeRequest()
            assertTrue(Regex("^ses_[0-9a-f]{64}$").matches(req.getHeader("x-opencode-session").orEmpty()))
            val bodyStr = req.body.readUtf8()
            assertTrue(bodyStr.contains("分布式缓存一致性长文"))
            assertTrue(bodyStr.contains("2026-12-15"))
            assertTrue(bodyStr.contains("OpenCode Session 缓存实践"))
            assertTrue(bodyStr.contains("2026-12-16"))
        } finally {
            server.shutdown()
        }
    }
}

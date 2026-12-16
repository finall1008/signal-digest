package dev.finall.signaldigest.ai

import dev.finall.signaldigest.model.AiProvider
import dev.finall.signaldigest.model.AppSettings
import dev.finall.signaldigest.model.CaptureItem
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Multimodal HTTP client supporting OpenAI-compatible (/chat/completions) and Google Gemini endpoints.
 */
class AiClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build(),
) {

    suspend fun summarizeCapture(
        item: CaptureItem,
        settings: AppSettings,
    ): AiSummaryResult = withContext(Dispatchers.IO) {
        val prompts = SourcePromptRouter.buildForCapture(item, settings.customPrompt)
        val imageFiles = if (settings.attachScreenshot) {
            item.screenshotPaths.take(3).map { File(it) }.filter { it.isFile && it.length() > 0L }
        } else {
            emptyList()
        }
        val rawText = callModel(
            settings = settings,
            systemPrompt = prompts.systemPrompt,
            userPrompt = prompts.userPrompt,
            imageFiles = imageFiles,
            expectJson = true,
            sessionSeed = "capture:${item.digestDate}:${item.id}",
        )
        AiResponseParser.parseSummary(rawText)
    }

    suspend fun generateUnreadDigest(
        items: List<CaptureItem>,
        settings: AppSettings,
    ): String = withContext(Dispatchers.IO) {
        val prompts = SourcePromptRouter.buildForUnreadDigest(items)
        val idsSeed = items.map { it.id }.sorted().joinToString(",")
        callModel(
            settings = settings,
            systemPrompt = prompts.systemPrompt,
            userPrompt = prompts.userPrompt,
            imageFiles = emptyList(),
            expectJson = false,
            sessionSeed = "unread:$idsSeed",
        ).trim()
    }

    suspend fun generateDailyDigest(
        dateKey: String,
        items: List<CaptureItem>,
        settings: AppSettings,
    ): String = withContext(Dispatchers.IO) {
        val prompts = SourcePromptRouter.buildForDailyDigest(dateKey, items)
        callModel(
            settings = settings,
            systemPrompt = prompts.systemPrompt,
            userPrompt = prompts.userPrompt,
            imageFiles = emptyList(),
            expectJson = false,
            sessionSeed = "digest:$dateKey:${items.size}",
        ).trim()
    }

    suspend fun testConnection(settings: AppSettings): String = withContext(Dispatchers.IO) {
        if (settings.apiKey.isBlank()) {
            error("请先填写 API Key")
        }
        val reply = callModel(
            settings = settings,
            systemPrompt = "You are a connectivity probe.",
            userPrompt = "Reply with OK.",
            imageFiles = emptyList(),
            expectJson = false,
            sessionSeed = "probe:${UUID.randomUUID()}",
        )
        reply.trim().take(80).ifBlank { "OK" }
    }

    private fun callModel(
        settings: AppSettings,
        systemPrompt: String,
        userPrompt: String,
        imageFiles: List<File>,
        expectJson: Boolean,
        sessionSeed: String,
    ): String {
        val apiKey = settings.apiKey.trim()
        require(apiKey.isNotEmpty()) { "API Key 不能为空" }

        return when (settings.apiProvider) {
            AiProvider.OPENAI_COMPAT,
            AiProvider.OPENCODE,
            -> callOpenAiCompat(settings, systemPrompt, userPrompt, imageFiles, expectJson, sessionSeed)
            AiProvider.GEMINI -> callGemini(settings, systemPrompt, userPrompt, imageFiles, expectJson, sessionSeed)
        }
    }

    private fun callOpenAiCompat(
        settings: AppSettings,
        systemPrompt: String,
        userPrompt: String,
        imageFiles: List<File>,
        expectJson: Boolean,
        sessionSeed: String,
    ): String {
        val endpoint = buildOpenAiEndpoint(settings.baseUrl, settings.apiProvider)
        val userContent: Any = if (imageFiles.isEmpty()) {
            userPrompt
        } else {
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", userPrompt))
                for (img in imageFiles) {
                    val b64 = Base64.getEncoder().encodeToString(img.readBytes())
                    put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")),
                    )
                }
            }
        }

        val payload = buildOpenAiPayload(
            model = settings.model.trim(),
            systemPrompt = systemPrompt,
            userContent = userContent,
            includeJsonFormat = expectJson,
        )

        val request = buildOpenAiRequest(endpoint, settings, payload, sessionSeed)
        http.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                // Retry once without response_format if an OpenCode/proxy model rejects json_object
                if (expectJson && resp.code == 400 && isResponseFormatRejected(body)) {
                    val fallbackPayload = buildOpenAiPayload(
                        model = settings.model.trim(),
                        systemPrompt = systemPrompt,
                        userContent = userContent,
                        includeJsonFormat = false,
                    )
                    val retryReq = buildOpenAiRequest(endpoint, settings, fallbackPayload, sessionSeed)
                    http.newCall(retryReq).execute().use { retryResp ->
                        val retryBody = retryResp.body?.string().orEmpty()
                        if (!retryResp.isSuccessful) {
                            throw IllegalStateException("HTTP ${retryResp.code}: ${retryBody.take(240)}")
                        }
                        return parseOpenAiChoiceContent(retryBody)
                    }
                }
                throw IllegalStateException("HTTP ${resp.code}: ${body.take(240)}")
            }
            return parseOpenAiChoiceContent(body)
        }
    }

    private fun buildOpenAiPayload(
        model: String,
        systemPrompt: String,
        userContent: Any,
        includeJsonFormat: Boolean,
    ): JSONObject {
        return JSONObject().apply {
            put("model", model)
            put("temperature", 0.2)
            put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userContent)),
            )
            if (includeJsonFormat) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }
    }

    private fun buildOpenAiRequest(
        endpoint: String,
        settings: AppSettings,
        payload: JSONObject,
        sessionSeed: String,
    ): Request {
        val builder = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer ${settings.apiKey.trim()}")
            .header("Content-Type", "application/json")
        applyOpencodeHeaders(builder, settings, sessionSeed)
        return builder
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private fun parseOpenAiChoiceContent(body: String): String {
        val root = JSONObject(body)
        val choices = root.optJSONArray("choices")
            ?: throw IllegalStateException("响应缺少 choices 字段")
        if (choices.length() == 0) {
            throw IllegalStateException("模型未返回任何内容")
        }
        return choices.getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
    }

    private fun isResponseFormatRejected(body: String): Boolean {
        return body.contains("response_format", ignoreCase = true) ||
            body.contains("json_object", ignoreCase = true)
    }

    private fun callGemini(
        settings: AppSettings,
        systemPrompt: String,
        userPrompt: String,
        imageFiles: List<File>,
        expectJson: Boolean,
        sessionSeed: String,
    ): String {
        val base = settings.baseUrl.trim().trimEnd('/').ifBlank { "https://generativelanguage.googleapis.com" }
        val model = settings.model.trim().removePrefix("models/")
        val endpoint = "$base/v1beta/models/$model:generateContent?key=${settings.apiKey.trim()}"

        val parts = JSONArray().apply {
            put(JSONObject().put("text", userPrompt))
            for (img in imageFiles) {
                val b64 = Base64.getEncoder().encodeToString(img.readBytes())
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", b64),
                    ),
                )
            }
        }

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))),
            )
            put(
                "contents",
                JSONArray().put(JSONObject().put("role", "user").put("parts", parts)),
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.2)
                    if (expectJson) {
                        put("responseMimeType", "application/json")
                    }
                },
            )
        }

        val builder = Request.Builder()
            .url(endpoint)
            .header("Content-Type", "application/json")
        applyOpencodeHeaders(builder, settings, sessionSeed)
        val request = builder
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        http.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: ${body.take(240)}")
            }
            val root = JSONObject(body)
            val candidates = root.optJSONArray("candidates")
                ?: throw IllegalStateException("Gemini 响应缺少 candidates")
            if (candidates.length() == 0) {
                throw IllegalStateException("Gemini 未返回候选结果")
            }
            val respParts = candidates.getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
            val textBuilder = StringBuilder()
            for (i in 0 until respParts.length()) {
                val t = respParts.optJSONObject(i)?.optString("text", "").orEmpty()
                if (t.isNotEmpty()) textBuilder.append(t)
            }
            return textBuilder.toString()
        }
    }

    internal fun shouldAttachOpencodeHeaders(settings: AppSettings): Boolean {
        return settings.apiProvider == AiProvider.OPENCODE ||
            settings.baseUrl.contains("opencode", ignoreCase = true) ||
            settings.opencodeSessionId.isNotBlank()
    }

    internal fun resolveOpencodeSession(settings: AppSettings, sessionSeed: String): String {
        val custom = settings.opencodeSessionId.trim()
        if (custom.isNotEmpty()) return custom
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("signaldigest:$sessionSeed".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "ses_$hex"
    }

    private fun applyOpencodeHeaders(
        builder: Request.Builder,
        settings: AppSettings,
        sessionSeed: String,
    ) {
        if (!shouldAttachOpencodeHeaders(settings)) return
        builder
            .header("x-opencode-session", resolveOpencodeSession(settings, sessionSeed))
            .header("x-opencode-client", OPENCODE_CLIENT)
            .header("User-Agent", OPENCODE_USER_AGENT)
    }

    internal fun buildOpenAiEndpoint(
        rawBaseUrl: String,
        provider: AiProvider = AiProvider.OPENAI_COMPAT,
    ): String {
        val defaultBase = if (provider == AiProvider.OPENCODE) {
            "https://opencode.ai/zen/go/v1"
        } else {
            "https://api.openai.com/v1"
        }
        val cleaned = rawBaseUrl.trim().trimEnd('/').ifBlank { defaultBase }
        return if (cleaned.endsWith("/chat/completions")) {
            cleaned
        } else {
            "$cleaned/chat/completions"
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        internal const val OPENCODE_CLIENT = "opencode"
        internal const val OPENCODE_USER_AGENT = "opencode/1.2.0"
    }
}

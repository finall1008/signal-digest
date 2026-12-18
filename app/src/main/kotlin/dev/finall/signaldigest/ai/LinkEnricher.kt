package dev.finall.signaldigest.ai

import dev.finall.signaldigest.capture.ViewTreeExtractor
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Enriches captures by fetching GitHub repository READMEs and readable article text
 * from general web URLs, silently falling back when a site blocks direct fetching.
 */
class LinkEnricher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
    private val githubApiBase: String = "https://api.github.com",
    private val githubRawBase: String = "https://raw.githubusercontent.com",
) {

    suspend fun enrich(rawText: String, urls: List<String>): String = withContext(Dispatchers.IO) {
        val combined = buildString {
            append(rawText)
            if (urls.isNotEmpty()) {
                append('\n')
                append(urls.joinToString("\n"))
            }
        }
        val (allUrls, repos) = ViewTreeExtractor.extractUrlsAndRepos(combined)
        val sections = mutableListOf<String>()

        for (repo in repos.take(2)) {
            val snippet = fetchGithubRepo(repo)
            if (snippet.isNotBlank()) {
                sections.add(snippet)
            }
        }

        val repoUrls = repos.map { "https://github.com/$it".lowercase() }.toSet()
        val articleUrls = allUrls
            .filterNot { url ->
                val normalized = url.trimEnd('/').lowercase()
                repoUrls.contains(normalized) || isNonArticleAssetUrl(normalized)
            }
            .take(2)

        for (url in articleUrls) {
            val article = fetchWebArticle(url)
            if (article.isNotBlank()) {
                sections.add(article)
            }
        }

        sections.joinToString("\n\n")
    }

    private fun fetchGithubRepo(slug: String): String {
        val metaReq = Request.Builder()
            .url("${githubApiBase.trimEnd('/')}/repos/$slug")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "SignalDigest-Android")
            .build()

        val metaBuilder = StringBuilder()
        var defaultBranch = "main"

        runCatching {
            client.newCall(metaReq).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@runCatching
                val json = JSONObject(body)
                val fullName = json.optString("full_name", slug)
                val desc = json.optString("description", "")
                val stars = json.optInt("stargazers_count", 0)
                val lang = json.optString("language", "")
                defaultBranch = json.optString("default_branch", "main").ifBlank { "main" }
                metaBuilder.appendLine("GitHub 仓库：$fullName (★$stars${if (lang.isNotBlank()) " · $lang" else ""})")
                if (desc.isNotBlank() && desc != "null") {
                    metaBuilder.appendLine("简介：$desc")
                }
            }
        }

        val readmeText = fetchReadme(slug, defaultBranch)
        if (readmeText.isNotBlank()) {
            metaBuilder.appendLine("README 节选：")
            metaBuilder.append(readmeText.take(2200))
        }
        return metaBuilder.toString().trim()
    }

    private fun fetchReadme(slug: String, branch: String): String {
        val candidates = listOf(
            "${githubRawBase.trimEnd('/')}/$slug/$branch/README.md",
            "${githubRawBase.trimEnd('/')}/$slug/$branch/readme.md",
        )
        for (url in candidates) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "SignalDigest-Android")
                .build()
            val text = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
                }
            }.getOrDefault("")
            if (text.isNotBlank()) {
                return text.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "").trim()
            }
        }
        return ""
    }

    private fun fetchWebArticle(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .build()

        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val isPlainText = contentType.contains("text/plain")
                val isHtml = contentType.isEmpty() ||
                    contentType.contains("text/html") ||
                    contentType.contains("application/xhtml")
                if (!isHtml && !isPlainText) return@use ""

                val charset = resp.body?.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
                val raw = readCappedString(resp.body?.byteStream() ?: return@use "", charset)
                if (raw.isBlank()) return@use ""

                if (isPlainText) {
                    val cleaned = cleanPlainLines(raw).take(MAX_ARTICLE_CHARS)
                    if (cleaned.length < MIN_ARTICLE_CHARS) "" else "网页正文补全：\n链接：$url\n$cleaned"
                } else {
                    extractReadableArticle(raw, url)
                }
            }
        }.getOrDefault("")
    }

    internal fun extractReadableArticle(html: String, url: String): String {
        val title = extractTitle(html)
        val withoutNoise = stripNonContentBlocks(html)

        val candidates = buildList {
            ARTICLE_TAG_REGEX.find(withoutNoise)?.groupValues?.getOrNull(1)?.let { add(it) }
            MAIN_TAG_REGEX.find(withoutNoise)?.groupValues?.getOrNull(1)?.let { add(it) }
            BODY_TAG_REGEX.find(withoutNoise)?.groupValues?.getOrNull(1)?.let { add(it) }
            add(withoutNoise)
        }

        val extractedBody = candidates
            .asSequence()
            .map { htmlFragmentToText(it) }
            .firstOrNull { it.length >= MIN_ARTICLE_CHARS }
            .orEmpty()

        if (extractedBody.length < MIN_ARTICLE_CHARS) return ""
        if (isBlockedOrLoginWall(extractedBody, title)) return ""

        val clipped = extractedBody.take(MAX_ARTICLE_CHARS)
        return buildString {
            append("网页正文补全")
            if (title.isNotBlank()) append("：$title")
            appendLine()
            appendLine("链接：$url")
            append(clipped)
        }.trim()
    }

    private fun extractTitle(html: String): String {
        val ogTitle = OG_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: OG_TITLE_ALT_REGEX.find(html)?.groupValues?.getOrNull(1)
        val tagTitle = TITLE_TAG_REGEX.find(html)?.groupValues?.getOrNull(1)
        return decodeHtmlEntities((ogTitle ?: tagTitle).orEmpty())
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(100)
    }

    private fun stripNonContentBlocks(html: String): String {
        var cleaned = HTML_COMMENT_REGEX.replace(html, " ")
        for (regex in NON_CONTENT_BLOCK_REGEXES) {
            cleaned = regex.replace(cleaned, " ")
        }
        return cleaned
    }

    private fun htmlFragmentToText(fragment: String): String {
        var text = BLOCK_BREAK_REGEX.replace(fragment, "\n")
        text = HTML_TAG_REGEX.replace(text, " ")
        text = decodeHtmlEntities(text)
        return cleanPlainLines(text)
    }

    private fun cleanPlainLines(text: String): String {
        val out = mutableListOf<String>()
        var lastLine = ""
        for (rawLine in text.replace('\u00A0', ' ').lines()) {
            val line = rawLine.trim().replace(Regex("[ \\t\\r]+"), " ")
            if (line.length < 2) continue
            if (line == lastLine) continue
            out.add(line)
            lastLine = line
        }
        return out.joinToString("\n")
    }

    private fun isBlockedOrLoginWall(body: String, title: String): Boolean {
        if (body.length >= 600) return false
        val probe = "$title\n$body"
        return BLOCK_WALL_MARKERS.any { marker -> probe.contains(marker, ignoreCase = true) }
    }

    private fun isNonArticleAssetUrl(normalizedUrl: String): Boolean {
        val pathPart = normalizedUrl.substringBefore('?').substringBefore('#')
        return NON_ARTICLE_EXTENSIONS.any { pathPart.endsWith(it) }
    }

    private fun readCappedString(input: java.io.InputStream, charset: Charset): String {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (total < MAX_DOWNLOAD_BYTES) {
            val toRead = minOf(buffer.size, MAX_DOWNLOAD_BYTES - total)
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray().toString(charset)
    }

    private fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        val named = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
        return NUMERIC_ENTITY_REGEX.replace(named) { m ->
            val raw = m.groupValues[1]
            val codePoint = if (raw.startsWith("x", ignoreCase = true)) {
                raw.substring(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull(10)
            }
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else {
                m.value
            }
        }
    }

    companion object {
        private const val MAX_DOWNLOAD_BYTES = 1_500_000
        private const val MIN_ARTICLE_CHARS = 120
        private const val MAX_ARTICLE_CHARS = 10_000
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val HTML_COMMENT_REGEX = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
        private val NON_CONTENT_BLOCK_REGEXES = listOf(
            "script",
            "style",
            "noscript",
            "svg",
            "template",
            "iframe",
            "nav",
            "header",
            "footer",
            "aside",
            "form",
            "button",
        ).map { tag ->
            Regex("<$tag\\b[^>]*>.*?</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        }

        private val ARTICLE_TAG_REGEX = Regex(
            "<article\\b[^>]*>(.*?)</article>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val MAIN_TAG_REGEX = Regex(
            "<main\\b[^>]*>(.*?)</main>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val BODY_TAG_REGEX = Regex(
            "<body\\b[^>]*>(.*?)</body>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val TITLE_TAG_REGEX = Regex(
            "<title\\b[^>]*>(.*?)</title>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val OG_TITLE_REGEX = Regex(
            """<meta\b[^>]*property=["']og:title["'][^>]*content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        private val OG_TITLE_ALT_REGEX = Regex(
            """<meta\b[^>]*content=["']([^"']+)["'][^>]*property=["']og:title["']""",
            RegexOption.IGNORE_CASE,
        )
        private val BLOCK_BREAK_REGEX = Regex(
            """</(?:p|div|section|article|h[1-6]|li|blockquote|pre|tr|dd|dt)>|<br\s*/?>""",
            RegexOption.IGNORE_CASE,
        )
        private val HTML_TAG_REGEX = Regex("<[^>]+>", RegexOption.DOT_MATCHES_ALL)
        private val NUMERIC_ENTITY_REGEX = Regex("&#(x[0-9a-fA-F]+|\\d+);")

        private val NON_ARTICLE_EXTENSIONS = listOf(
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico",
            ".mp4", ".mov", ".webm", ".mp3", ".wav", ".m4a",
            ".pdf", ".zip", ".tar", ".gz", ".rar", ".7z", ".apk",
            ".css", ".js", ".json", ".xml",
        )

        private val BLOCK_WALL_MARKERS = listOf(
            "安全验证",
            "人机验证",
            "请先登录",
            "访问受限",
            "环境异常",
            "验证后继续",
            "Just a moment",
            "Checking your browser",
            "Access Denied",
            "Enable JavaScript",
            "403 Forbidden",
            "Attention Required",
        )
    }
}

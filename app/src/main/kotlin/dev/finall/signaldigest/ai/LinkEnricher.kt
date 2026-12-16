package dev.finall.signaldigest.ai

import dev.finall.signaldigest.capture.ViewTreeExtractor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Enriches captures containing public GitHub repository URLs by fetching repo metadata and README excerpt.
 */
class LinkEnricher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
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
        val (_, repos) = ViewTreeExtractor.extractUrlsAndRepos(combined)
        if (repos.isEmpty()) return@withContext ""

        val sections = mutableListOf<String>()
        for (repo in repos.take(2)) {
            val snippet = fetchGithubRepo(repo)
            if (snippet.isNotBlank()) {
                sections.add(snippet)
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
}

package dev.finall.signaldigest.capture

import dev.finall.signaldigest.model.SourceCategory

data class NodeSnapshot(
    val text: String?,
    val contentDescription: String?,
    val className: String? = null,
    val top: Int = 0,
    val left: Int = 0,
    val visibleToUser: Boolean = true,
)

data class ExtractedScreenContent(
    val text: String,
    val urls: List<String>,
    val githubRepos: List<String>,
)

data class SourceAppMetadata(
    val packageName: String,
    val appLabel: String,
    val category: SourceCategory,
)

/**
 * Pure Kotlin extractor for Accessibility view-tree snapshots, URLs, and source app routing.
 */
object ViewTreeExtractor {

    private const val MAX_TEXT_CHARS = 12_000

    private val urlRegex = Regex("""https?://[^\s<>"'\]\)}，。；！？、]+""", RegexOption.IGNORE_CASE)
    private val githubPathRegex = Regex(
        """(?:https?://)?github\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val clockRegex = Regex("""^\d{1,2}:\d{2}$""")
    private val batteryRegex = Regex("""^\d{1,3}%$""")
    private val speedRegex = Regex("""^\d+(?:\.\d+)?\s*(?:KB/s|MB/s|B/s|K/s|M/s)$""", RegexOption.IGNORE_CASE)
    private val pureDividerRegex = Regex("""^[·•|\-_=*~—…\s]+$""")

    private val exactNoiseLabels = setOf(
        "返回",
        "关闭",
        "分享",
        "收藏",
        "点赞",
        "评论",
        "转发",
        "更多",
        "关注",
        "已关注",
        "首页",
        "发现",
        "消息",
        "我",
        "搜索",
        "Back",
        "Close",
        "Share",
        "More",
        "5G",
        "4G",
        "Wi-Fi",
        "HD",
    )

    private val knownSources = mapOf(
        "com.twitter.android" to Pair("X", SourceCategory.TECH),
        "com.coolapk.market" to Pair("酷安", SourceCategory.TECH),
        "uz.unnarsx.cherrygram" to Pair("Cherrygram", SourceCategory.TECH),
        "org.telegram.messenger" to Pair("Telegram", SourceCategory.TECH),
        "com.github.android" to Pair("GitHub", SourceCategory.TECH),
        "com.xingin.xhs" to Pair("小红书", SourceCategory.SOCIAL_GUIDE),
        "com.sankuai.meituan" to Pair("美团", SourceCategory.SOCIAL_GUIDE),
        "com.dianping.v1" to Pair("大众点评", SourceCategory.SOCIAL_GUIDE),
        "com.taobao.taobao" to Pair("淘宝", SourceCategory.SOCIAL_GUIDE),
        "com.taobao.idlefish" to Pair("闲鱼", SourceCategory.SOCIAL_GUIDE),
        "com.github.zly2006.zhplus" to Pair("知乎+", SourceCategory.LONG_READ),
        "com.zhihu.android" to Pair("知乎", SourceCategory.LONG_READ),
        "com.microsoft.emmx" to Pair("Edge", SourceCategory.LONG_READ),
        "com.android.chrome" to Pair("Chrome", SourceCategory.LONG_READ),
        "org.readera" to Pair("ReadEra", SourceCategory.LONG_READ),
        "com.aritxonly.bdfun" to Pair("BDFun", SourceCategory.VIDEO),
        "tv.danmaku.bili" to Pair("哔哩哔哩", SourceCategory.VIDEO),
        "com.bilibili.app.in" to Pair("Bilibili", SourceCategory.VIDEO),
        "com.google.android.youtube" to Pair("YouTube", SourceCategory.VIDEO),
        "com.tencent.mm" to Pair("微信", SourceCategory.CHAT),
        "com.tencent.wework" to Pair("企业微信", SourceCategory.CHAT),
        "com.tencent.mobileqq" to Pair("QQ", SourceCategory.CHAT),
        "com.android.settings" to Pair("系统设置", SourceCategory.TECH),
    )

    fun resolveSource(packageName: String?, resolvedLabel: String? = null): SourceAppMetadata {
        val pkg = packageName.orEmpty().trim()
        val known = knownSources[pkg]
        if (known != null) {
            return SourceAppMetadata(
                packageName = pkg,
                appLabel = resolvedLabel?.takeIf { it.isNotBlank() } ?: known.first,
                category = known.second,
            )
        }
        val fallbackLabel = resolvedLabel?.takeIf { it.isNotBlank() }
            ?: pkg.substringAfterLast('.').ifBlank { "屏幕摘录" }
        val inferredCategory = when {
            pkg.contains("browser") || pkg.contains("reader") -> SourceCategory.LONG_READ
            pkg.contains("chat") || pkg.contains("mail") -> SourceCategory.CHAT
            else -> SourceCategory.OTHER
        }
        return SourceAppMetadata(
            packageName = pkg.ifBlank { "unknown" },
            appLabel = fallbackLabel,
            category = inferredCategory,
        )
    }

    fun extract(nodes: List<NodeSnapshot>): ExtractedScreenContent {
        val sorted = nodes.filter { it.visibleToUser }
            .sortedWith(compareBy<NodeSnapshot> { it.top / 24 }.thenBy { it.left })

        val seenLines = LinkedHashSet<String>()
        val builder = StringBuilder()

        for (node in sorted) {
            val candidates = listOfNotNull(node.text, node.contentDescription)
            for (raw in candidates) {
                val lines = raw.replace('\u00A0', ' ').lines()
                for (line in lines) {
                    val cleaned = line.trim().replace(Regex("\\s+"), " ")
                    if (isNoiseLine(cleaned, node)) continue
                    if (seenLines.add(cleaned)) {
                        if (builder.isNotEmpty()) builder.append('\n')
                        builder.append(cleaned)
                        if (builder.length >= MAX_TEXT_CHARS) {
                            val truncated = builder.substring(0, MAX_TEXT_CHARS)
                            return finalizeExtraction(truncated)
                        }
                    }
                }
            }
        }
        return finalizeExtraction(builder.toString())
    }

    fun extractUrlsAndRepos(text: String): Pair<List<String>, List<String>> {
        val urls = LinkedHashSet<String>()
        val repos = LinkedHashSet<String>()

        for (match in urlRegex.findAll(text)) {
            val cleaned = match.value.trimEnd('.', ',', ';', ')', ']', '>', '"', '\'')
            if (cleaned.length > 10) {
                urls.add(cleaned)
            }
        }

        for (match in githubPathRegex.findAll(text)) {
            val slug = match.groupValues[1]
                .trimEnd('/', '.', ',', ')', ']', '>')
                .removeSuffix(".git")
            val parts = slug.split('/')
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                val repoUrl = "https://github.com/${parts[0]}/${parts[1]}"
                repos.add("${parts[0]}/${parts[1]}")
                urls.add(repoUrl)
            }
        }

        return urls.toList() to repos.toList()
    }

    private fun finalizeExtraction(text: String): ExtractedScreenContent {
        val (urls, repos) = extractUrlsAndRepos(text)
        return ExtractedScreenContent(
            text = text,
            urls = urls,
            githubRepos = repos,
        )
    }

    private fun isNoiseLine(line: String, node: NodeSnapshot): Boolean {
        if (line.isEmpty()) return true
        if (pureDividerRegex.matches(line)) return true
        if (exactNoiseLabels.contains(line)) return true
        if (node.top in 0..110) {
            if (clockRegex.matches(line) || batteryRegex.matches(line) || speedRegex.matches(line)) {
                return true
            }
        }
        // Single punctuation or single decorative icon glyphs
        if (line.length == 1 && !line[0].isLetterOrDigit()) return true
        return false
    }
}

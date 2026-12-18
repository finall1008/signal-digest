package dev.finall.signaldigest.capture

import dev.finall.signaldigest.model.SourceCategory

data class NodeSnapshot(
    val text: String?,
    val contentDescription: String?,
    val className: String? = null,
    val top: Int = 0,
    val left: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val visibleToUser: Boolean = true,
    val isClickable: Boolean = false,
    val inScrollableContainer: Boolean = false,
    val viewIdResourceName: String? = null,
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

    private const val MAX_TEXT_CHARS = 24_000

    private val urlRegex = Regex("""https?://[^\s<>"'\]\)}，。；！？、]+""", RegexOption.IGNORE_CASE)
    private val bareDomainUrlRegex = Regex(
        """^(?:[a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}(?::\d{2,5})?(?:/[^\s<>"'\]\)}，。；！？、]*)?$""",
    )
    private val githubPathRegex = Regex(
        """(?:https?://)?github\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val clockRegex = Regex("""^\d{1,2}:\d{2}$""")
    private val batteryRegex = Regex("""^\d{1,3}%$""")
    private val speedRegex = Regex("""^\d+(?:\.\d+)?\s*(?:KB/s|MB/s|B/s|K/s|M/s)$""", RegexOption.IGNORE_CASE)
    private val pureDividerRegex = Regex("""^[·•|\-_=*~—…\s]+$""")
    private val sentencePunctuationRegex = Regex("""[。！？!?；;：:，,]""")

    private val nonTextControlClasses = listOf(
        "ImageView",
        "ImageButton",
        "Button",
        "CheckBox",
        "Switch",
        "ToggleButton",
        "SeekBar",
        "ProgressBar",
    )

    private val addressBarIdHints = listOf(
        "url_bar",
        "location_bar",
        "address_bar",
        "omnibox",
        "url_field",
        "mozac_browser_toolbar_url_view",
    )

    private val exactNoiseLabels = setOf(
        "返回",
        "返回上一页",
        "关闭",
        "分享",
        "收藏",
        "点赞",
        "评论",
        "转发",
        "更多",
        "更多选项",
        "搜索正文",
        "作者头像",
        "头像",
        "回到顶部",
        "展开",
        "收起",
        "关注",
        "已关注",
        "首页",
        "发现",
        "消息",
        "我",
        "搜索",
        "Back",
        "Navigate up",
        "Close",
        "Share",
        "More",
        "More options",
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

    fun extract(nodes: List<NodeSnapshot>, screenWidth: Int = 0): ExtractedScreenContent {
        val eligible = nodes.filter { isNodeEligible(it, screenWidth) }
        val sorted = eligible.sortedWith(
            compareBy<NodeSnapshot> { nodeSortRow(it) }.thenBy { it.left },
        )

        val seenLines = LinkedHashSet<String>()
        val extraUrls = LinkedHashSet<String>()
        val builder = StringBuilder()

        for (node in sorted) {
            extractAddressBarUrl(node)?.let { extraUrls.add(it) }
            val candidates = extractCandidateStrings(node)
            for (raw in candidates) {
                val lines = raw.replace('\u00A0', ' ').lines()
                for (line in lines) {
                    val cleaned = line.trim().replace(Regex("\\s+"), " ")
                    if (isNoiseLine(cleaned, node)) continue
                    if (!node.visibleToUser && cleaned.length < 8 && !urlRegex.containsMatchIn(cleaned)) {
                        continue
                    }
                    if (seenLines.add(cleaned)) {
                        if (builder.isNotEmpty()) builder.append('\n')
                        builder.append(cleaned)
                        if (builder.length >= MAX_TEXT_CHARS) {
                            val truncated = builder.substring(0, MAX_TEXT_CHARS)
                            return finalizeExtraction(truncated, extraUrls)
                        }
                    }
                }
            }
        }
        return finalizeExtraction(builder.toString(), extraUrls)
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

    private fun finalizeExtraction(
        text: String,
        extraUrls: Collection<String> = emptyList(),
    ): ExtractedScreenContent {
        val combinedForUrls = if (extraUrls.isEmpty()) {
            text
        } else {
            "$text\n${extraUrls.joinToString("\n")}"
        }
        val (urls, repos) = extractUrlsAndRepos(combinedForUrls)
        return ExtractedScreenContent(
            text = text,
            urls = urls,
            githubRepos = repos,
        )
    }

    private fun isNodeEligible(node: NodeSnapshot, screenWidth: Int): Boolean {
        val hasBounds = node.right > node.left || node.bottom > node.top
        if (screenWidth > 0 && node.right > node.left) {
            // Exclude off-screen horizontal pages (e.g. adjacent ViewPager tabs / drawers)
            if (node.right <= 0 || node.left >= screenWidth) return false
        }
        if (node.visibleToUser) return true
        // Retain off-screen vertical content inside scrollable/WebView containers
        if (!node.inScrollableContainer) return false
        val primaryText = node.text?.trim().orEmpty()
        val fallbackDesc = node.contentDescription?.trim().orEmpty()
        val longest = maxOf(primaryText.length, fallbackDesc.length)
        if (!hasBounds && longest < 12) return false
        return longest >= 8 || urlRegex.containsMatchIn(primaryText) || urlRegex.containsMatchIn(fallbackDesc)
    }

    private fun nodeSortRow(node: NodeSnapshot): Int {
        val unpositionedOffscreen = !node.visibleToUser &&
            node.top == 0 && node.bottom == 0 && node.left == 0 && node.right == 0
        return if (unpositionedOffscreen) Int.MAX_VALUE / 2 else node.top / 24
    }

    private fun extractCandidateStrings(node: NodeSnapshot): List<String> {
        val text = node.text?.trim().orEmpty()
        val desc = node.contentDescription?.trim().orEmpty()
        if (text.isNotEmpty()) {
            val includeDescForUrl = desc.isNotEmpty() &&
                desc != text &&
                urlRegex.containsMatchIn(desc) &&
                !urlRegex.containsMatchIn(text)
            return if (includeDescForUrl) listOf(text, desc) else listOf(text)
        }
        if (desc.isEmpty()) return emptyList()
        if (isControlDescriptionNoise(desc, node)) return emptyList()
        return listOf(desc)
    }

    private fun isControlDescriptionNoise(desc: String, node: NodeSnapshot): Boolean {
        if (urlRegex.containsMatchIn(desc)) return false
        val cls = node.className.orEmpty()
        val isNonTextControl = nonTextControlClasses.any { cls.endsWith(".$it") || cls == it }
        if (isNonTextControl && desc.length <= 14 && !sentencePunctuationRegex.containsMatchIn(desc)) {
            return true
        }
        if (node.isClickable && desc.length <= 10 && !sentencePunctuationRegex.containsMatchIn(desc)) {
            return true
        }
        return false
    }

    private fun extractAddressBarUrl(node: NodeSnapshot): String? {
        val viewId = node.viewIdResourceName?.lowercase().orEmpty()
        if (viewId.isEmpty() || addressBarIdHints.none { viewId.contains(it) }) return null
        val raw = (node.text ?: node.contentDescription)?.trim().orEmpty()
        if (raw.isEmpty() || raw.contains(' ')) return null
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return raw
        }
        if (bareDomainUrlRegex.matches(raw)) {
            return "https://$raw"
        }
        return null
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

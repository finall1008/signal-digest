package dev.finall.signaldigest.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Clean 24dp Lucide-style linear & solid icons matching HyperOS / Spindle visual language.
 */
object DigestIcons {
    private fun line(name: String, vararg paths: String, width: Float = 1.9f): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach {
                addPath(
                    PathParser().parsePathString(it).toNodes(),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun solid(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach {
                addPath(PathParser().parsePathString(it).toNodes(), fill = SolidColor(Color.Black))
            }
        }.build()

    val Feed = line(
        "feed",
        "M4 6h16",
        "M4 12h16",
        "M4 18h10",
    )

    val Digest = line(
        "digest",
        "M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H20v20H6.5a2.5 2.5 0 0 1 0-5H20",
        "M8 7h8",
        "M8 11h6",
    )

    val Star = line(
        "star",
        "M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z",
    )

    val StarFilled = solid(
        "star_filled",
        "M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z",
    )

    val Search = line(
        "search",
        "M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16z",
        "M21 21l-4.3-4.3",
    )

    val Settings = line(
        "settings",
        "M12.2 2h-.4a2 2 0 0 0-2 2v.2a2 2 0 0 1-1 1.7l-.4.3a2 2 0 0 1-2 0l-.2-.1a2 2 0 0 0-2.7.7l-.2.4a2 2 0 0 0 .7 2.7l.2.1a2 2 0 0 1 1 1.7v.5a2 2 0 0 1-1 1.7l-.2.1a2 2 0 0 0-.7 2.7l.2.4a2 2 0 0 0 2.7.7l.2-.1a2 2 0 0 1 2 0l.4.3a2 2 0 0 1 1 1.7v.2a2 2 0 0 0 2 2h.4a2 2 0 0 0 2-2v-.2a2 2 0 0 1 1-1.7l.4-.3a2 2 0 0 1 2 0l.2.1a2 2 0 0 0 2.7-.7l.2-.4a2 2 0 0 0-.7-2.7l-.2-.1a2 2 0 0 1-1-1.7v-.5a2 2 0 0 1 1-1.7l.2-.1a2 2 0 0 0 .7-2.7l-.2-.4a2 2 0 0 0-2.7-.7l-.2.1a2 2 0 0 1-2 0l-.4-.3a2 2 0 0 1-1-1.7V4a2 2 0 0 0-2-2z",
        "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z",
    )

    val Copy = line(
        "copy",
        "M9 9h11a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V11a2 2 0 0 1 2-2z",
        "M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1",
    )

    val Refresh = line(
        "refresh",
        "M3 12a9 9 0 0 1 9-9 9.8 9.8 0 0 1 6.7 2.7L21 8",
        "M21 3v5h-5",
        "M21 12a9 9 0 0 1-9 9 9.8 9.8 0 0 1-6.7-2.7L3 16",
        "M8 16H3v5",
    )

    val ExternalLink = line(
        "external",
        "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6",
        "M15 3h6v6",
        "M10 14L21 3",
    )

    val Sparkles = line(
        "sparkles",
        "M9.9 2.7l1.5 3.5 3.5 1.5-3.5 1.5-1.5 3.5-1.5-3.5L4.9 7.7l3.5-1.5z",
        "M18 13l.9 2.1L21 16l-2.1.9L18 19l-.9-2.1L15 16l2.1-.9z",
        "M5 17h6",
        "M5 21h10",
    )

    val Bolt = line(
        "bolt",
        "M13 2L3 14h9l-1 8 10-12h-9l1-8z",
    )

    val ChevronRight = line(
        "chev_right",
        "M9 18l6-6-6-6",
    )

    val Delete = line(
        "delete",
        "M3 6h18",
        "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6",
        "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2",
    )

    val Check = line(
        "check",
        "M20 6L9 17l-5-5",
        width = 2.2f,
    )

    val Terminal = line(
        "terminal",
        "M4 17l6-6-6-6",
        "M12 19h8",
    )
}

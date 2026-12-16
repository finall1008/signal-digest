package dev.finall.signaldigest.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.teak.common.chrome.TeakContinuousCornerShape
import dev.finall.signaldigest.model.CaptureEntity
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.CaptureStatus
import dev.finall.signaldigest.model.EntityType
import dev.finall.signaldigest.ui.DigestAccent
import dev.finall.signaldigest.ui.DigestIcons
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

val DigestCardShape: Shape = TeakContinuousCornerShape(22.dp)
val DigestThumbShape: Shape = TeakContinuousCornerShape(12.dp)
val DigestPillShape: Shape = TeakContinuousCornerShape(10.dp)

@Composable
fun Glyph(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Image(
        painter = rememberVectorPainter(icon),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.97f): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressed else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 550f),
        label = "card_press",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun SectionHeaderLabel(
    text: String,
    trailing: String? = null,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onBackgroundVariant,
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

/**
 * HyperOS-native continuous-corner reading card with clean hierarchy, restrained metadata,
 * optional thumbnail on the right, and quick-copy entity pills.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DigestCard(
    item: CaptureItem,
    onClick: () -> Unit,
    onCopyEntity: (CaptureEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val borderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    val interaction = remember { MutableInteractionSource() }

    val timeText = remember(item.createdAt) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.createdAt))
    }
    val thumbPath = item.screenshotPaths.firstOrNull()
    val thumbBitmap = remember(thumbPath) {
        if (thumbPath.isNullOrBlank()) null
        else File(thumbPath).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(thumbPath)?.asImageBitmap() }
    }

    val displayTitle = remember(item.title, item.rawText, item.sourceAppLabel) {
        item.title.ifBlank {
            item.rawText.lines().firstOrNull { it.isNotBlank() }?.take(28) ?: item.sourceAppLabel
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .pressScale(interaction)
            .clip(DigestCardShape)
            .background(colors.surfaceContainer)
            .border(0.5.dp, borderColor, DigestCardShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Restrained top meta line
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!item.isRead) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                    )
                }
                Text(
                    text = "${item.sourceAppLabel} · $timeText",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackgroundVariant,
                )
                if (item.screenshotPaths.size > 1) {
                    Text(
                        text = "· ${item.screenshotPaths.size} 屏",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (item.status != CaptureStatus.DONE) {
                    val statusLabel = when (item.status) {
                        CaptureStatus.COLLECTING -> "补抓中"
                        CaptureStatus.PENDING -> "排队中"
                        CaptureStatus.PROCESSING -> "提炼中"
                        CaptureStatus.FAILED -> "本地兜底"
                        CaptureStatus.DONE -> ""
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.surfaceVariant)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = statusLabel,
                            fontSize = 11.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
                if (item.isStarred) {
                    Glyph(
                        icon = DigestIcons.StarFilled,
                        tint = Color(0xFFF59E0B),
                        size = 14.dp,
                    )
                }
            }
        }

        // 2. Main content + optional right-side continuous-corner thumbnail
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = displayTitle,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    lineHeight = 22.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (item.summaryOneLiner.isNotBlank()) {
                    Text(
                        text = item.summaryOneLiner,
                        fontSize = 13.5.sp,
                        color = colors.onSurfaceSecondary,
                        lineHeight = 19.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (item.keyPoints.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        item.keyPoints.take(2).forEach { kp ->
                            Text(
                                text = "· $kp",
                                fontSize = 13.sp,
                                color = colors.onSurfaceVariantSummary,
                                lineHeight = 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (thumbBitmap != null) {
                Image(
                    bitmap = thumbBitmap,
                    contentDescription = "屏幕截图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(68.dp)
                        .height(92.dp)
                        .clip(DigestThumbShape)
                        .border(0.5.dp, borderColor, DigestThumbShape),
                )
            }
        }

        // 3. Caveat strip (only when present, subdued amber tint)
        if (item.caveats.isNotEmpty()) {
            Text(
                text = "注意 · ${item.caveats.first()}",
                fontSize = 12.sp,
                color = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 4. Quick-copy entity chips (max 2)
        if (item.entities.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item.entities.take(2).forEach { ent ->
                    EntityPill(entity = ent, onClick = { onCopyEntity(ent) })
                }
            }
        }
    }
}

@Composable
fun EntityPill(
    entity: CaptureEntity,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val icon = when (entity.type) {
        EntityType.COMMAND -> DigestIcons.Terminal
        EntityType.REPO, EntityType.LINK -> DigestIcons.ExternalLink
        else -> DigestIcons.Copy
    }
    Row(
        modifier = Modifier
            .clip(DigestPillShape)
            .background(colors.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Glyph(icon = icon, tint = colors.onSurfaceVariantSummary, size = 12.dp)
        Text(
            text = "${entity.type.label} · ${entity.label}",
            fontSize = 11.5.sp,
            fontFamily = if (entity.type == EntityType.COMMAND) FontFamily.Monospace else FontFamily.Default,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun EmptyPlaceholder(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(DigestCardShape)
            .background(colors.surfaceContainer)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(icon = icon, tint = colors.primary, size = 22.dp)
        }
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
        )
        Text(
            text = subtitle,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = colors.onBackgroundVariant,
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(DigestAccent)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                )
            }
        }
    }
}

/**
 * Clean native block-level Markdown renderer for DigestScreen (headings, quotes, bullets, bold, inline code).
 */
@Composable
fun MarkdownDocument(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val codeBg = if (isDark) Color(0xFF2B2D31) else Color(0xFFF1F3F5)
    val quoteBg = if (isDark) Color(0xFF1A2332) else Color(0xFFF0F5FF)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val lines = remember(markdown) { markdown.lines() }
        for (rawLine in lines) {
            val line = rawLine.trimEnd()
            if (line.isBlank()) {
                Spacer(Modifier.height(2.dp))
                continue
            }
            when {
                line.startsWith("# ") -> {
                    Text(
                        text = inlineMarkdown(line.removePrefix("# "), codeBg),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        lineHeight = 26.sp,
                    )
                }
                line.startsWith("## ") -> {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = inlineMarkdown(line.removePrefix("## "), codeBg),
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        lineHeight = 22.sp,
                    )
                }
                line.startsWith("### ") -> {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = inlineMarkdown(line.removePrefix("### "), codeBg),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        lineHeight = 21.sp,
                    )
                }
                line.startsWith("> ") -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(TeakContinuousCornerShape(10.dp))
                            .background(quoteBg)
                            .height(IntrinsicSize.Min)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(colors.primary),
                        )
                        Text(
                            text = inlineMarkdown(line.removePrefix("> "), codeBg),
                            fontSize = 13.5.sp,
                            color = colors.onSurfaceSecondary,
                            lineHeight = 20.sp,
                        )
                    }
                }
                line.startsWith("- ") || line.startsWith("* ") -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "•",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                        )
                        Text(
                            text = inlineMarkdown(line.drop(2), codeBg),
                            fontSize = 14.sp,
                            color = colors.onSurface,
                            lineHeight = 21.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                else -> {
                    Text(
                        text = inlineMarkdown(line, codeBg),
                        fontSize = 14.sp,
                        color = colors.onSurface,
                        lineHeight = 21.sp,
                    )
                }
            }
        }
    }
}

private fun inlineMarkdown(input: String, codeBg: Color) = buildAnnotatedString {
    var idx = 0
    while (idx < input.length) {
        when {
            input.startsWith("**", idx) -> {
                val end = input.indexOf("**", idx + 2)
                if (end > idx + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(input.substring(idx + 2, end))
                    }
                    idx = end + 2
                } else {
                    append("**")
                    idx += 2
                }
            }
            input[idx] == '`' -> {
                val end = input.indexOf('`', idx + 1)
                if (end > idx + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBg,
                            fontSize = 12.5.sp,
                        ),
                    ) {
                        append(" ${input.substring(idx + 1, end)} ")
                    }
                    idx = end + 1
                } else {
                    append('`')
                    idx += 1
                }
            }
            else -> {
                append(input[idx])
                idx += 1
            }
        }
    }
}

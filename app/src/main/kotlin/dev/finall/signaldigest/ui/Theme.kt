package dev.finall.signaldigest.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.aritxonly.teak.common.theme.TeakTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDark
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLight

val DigestAccent = Color(0xFF1F6FEB)
private val DigestAccentDark = Color(0xFF4C8DFF)

private fun digestLightColors() = miuixLight(
    primary = DigestAccent,
    onPrimary = Color.White,
    primaryVariant = DigestAccent,
    onPrimaryVariant = Color(0xFF103B82),
    secondaryVariant = DigestAccent,
    onSecondaryVariant = Color.White,
    background = Color(0xFFF3F3F3),
    onBackground = Color(0xFF191919),
    onBackgroundVariant = Color(0xFF6F6F6F),
    surface = Color(0xFFF3F3F3),
    onSurface = Color(0xFF191919),
    surfaceVariant = Color(0xFFECECEC),
    onSurfaceSecondary = Color(0xFF191919).copy(alpha = 0.8f),
    onSurfaceVariantSummary = Color(0xFF6F6F6F),
    disabledOnSurface = Color(0xFF6F6F6F).copy(alpha = 0.5f),
    surfaceContainer = Color(0xFFFFFFFF),
    onSurfaceContainer = Color(0xFF191919),
    onSurfaceContainerVariant = Color(0xFF6F6F6F),
    surfaceContainerHigh = Color(0xFFE8E8E8),
    onSurfaceContainerHigh = Color(0xFF191919),
    surfaceContainerHighest = Color(0xFFE2E2E2),
    onSurfaceContainerHighest = Color(0xFF191919),
    outline = Color(0xFFD9D9D9),
    dividerLine = Color(0xFFE5E5E5),
)

private fun digestDarkColors() = miuixDark(
    primary = DigestAccentDark,
    onPrimary = Color.White,
    primaryVariant = DigestAccent,
    onPrimaryVariant = Color(0xFFD6E6FF),
    secondaryVariant = DigestAccent,
    onSecondaryVariant = Color.White,
    background = Color(0xFF000000),
    onBackground = Color(0xFFF2F2F2),
    onBackgroundVariant = Color(0xFFA6A6A6),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceSecondary = Color(0xFFF2F2F2).copy(alpha = 0.82f),
    onSurfaceVariantSummary = Color(0xFFA6A6A6),
    disabledOnSurface = Color(0xFFA6A6A6).copy(alpha = 0.5f),
    surfaceContainer = Color(0xFF1C1C1E),
    onSurfaceContainer = Color(0xFFF2F2F2),
    onSurfaceContainerVariant = Color(0xFFA6A6A6),
    surfaceContainerHigh = Color(0xFF242426),
    onSurfaceContainerHigh = Color(0xFFF2F2F2),
    surfaceContainerHighest = Color(0xFF2D2D30),
    onSurfaceContainerHighest = Color(0xFFF2F2F2),
    outline = Color(0xFF404044),
    dividerLine = Color(0xFF343438),
)

@Composable
fun SignalDigestTheme(
    content: @Composable () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val miuix = if (dark) digestDarkColors() else digestLightColors()
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val material = base.copy(
        primary = miuix.primary,
        background = miuix.background,
        onBackground = miuix.onBackground,
        surface = miuix.surface,
        onSurface = miuix.onSurface,
        surfaceVariant = miuix.surfaceVariant,
        onSurfaceVariant = miuix.onBackgroundVariant,
        surfaceContainer = miuix.surfaceContainer,
        surfaceContainerHigh = miuix.surfaceContainerHigh,
        surfaceContainerHighest = miuix.surfaceContainerHighest,
        outline = miuix.outline,
        outlineVariant = miuix.dividerLine,
    )

    TeakTheme(
        dark = dark,
        lightColors = digestLightColors(),
        darkColors = digestDarkColors(),
        materialColors = material,
        blurEnabled = true,
        refractionEnabled = true,
    ) {
        SyncSystemBars(darkTheme = dark)
        content()
    }
}

@Composable
private fun SyncSystemBars(darkTheme: Boolean) {
    val lightIcons = !darkTheme
    val view = LocalView.current
    DisposableEffect(view, lightIcons) {
        view.context.findHostActivity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = lightIcons
                isAppearanceLightNavigationBars = lightIcons
            }
        }
        onDispose { }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

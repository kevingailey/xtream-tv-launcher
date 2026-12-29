package com.xtreamtv.launcher.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.xtreamtv.launcher.data.model.AppTintColor

data class TintPalette(
    val accent: Color,
    val onAccent: Color,
    val backdropGlow: Color
) {
    companion object {
        fun from(tint: AppTintColor): TintPalette = TintPalette(
            accent = Color(tint.accentArgb),
            onAccent = Color(tint.onAccentArgb),
            backdropGlow = Color(tint.backdropGlowArgb)
        )
    }
}

val LocalTintPalette = compositionLocalOf { TintPalette.from(AppTintColor.MAGENTA) }

object TvColors {
    val Background = Color(0xFF0A0A0C)
    val Surface = Color(0xFF141418)
    val SurfaceElevated = Color(0xFF1C1C22)
    val CardBorder = Color(0xFF282832)
    val RailBackground = Color(0xFF0D0D10)
    val Hairline = Color(0x14FFFFFF)
    val HairlineStrong = Color(0x26FFFFFF)

    val FocusRing = Color(0xFFF5F5F7)
    val LiveRed = Color(0xFFEF4444)
    val CatchUpBlue = Color(0xFF38BDF8)
    val WarningAmber = Color(0xFFFBBF24)
    val ErrorRed = Color(0xFFF87171)

    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFA8A8B3)
    val TextMuted = Color(0xFF6B6B76)

    val Accent: Color
        @Composable @ReadOnlyComposable get() = LocalTintPalette.current.accent

    val OnAccent: Color
        @Composable @ReadOnlyComposable get() = LocalTintPalette.current.onAccent

    val BackdropGlow: Color
        @Composable @ReadOnlyComposable get() = LocalTintPalette.current.backdropGlow

    val HuluGreen: Color
        @Composable @ReadOnlyComposable get() = Accent

    val FocusAccent: Color
        @Composable @ReadOnlyComposable get() = Accent

    val LiveGreen: Color
        @Composable @ReadOnlyComposable get() = Accent
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun XtreamTvLauncherTheme(
    tintColor: AppTintColor = AppTintColor.MAGENTA,
    content: @Composable () -> Unit
) {
    val palette = TintPalette.from(tintColor)
    val scheme = darkColorScheme(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        secondary = TvColors.CatchUpBlue,
        onSecondary = TvColors.Background,
        background = TvColors.Background,
        onBackground = TvColors.TextPrimary,
        surface = TvColors.Surface,
        onSurface = TvColors.TextPrimary,
        surfaceVariant = TvColors.SurfaceElevated,
        onSurfaceVariant = TvColors.TextSecondary,
        error = TvColors.ErrorRed,
        onError = TvColors.Background
    )

    CompositionLocalProvider(LocalTintPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}

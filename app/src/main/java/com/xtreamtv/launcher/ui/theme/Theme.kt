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
    val Background = Color(0xFF0B0C0F)
    val Surface = Color(0xFF13161C)
    val SurfaceElevated = Color(0xFF1C2029)
    val CardBorder = Color(0xFF262C38)
    val RailBackground = Color(0xFF090A0D)

    val FocusRing = Color(0xFFFFFFFF)
    val CatchUpBlue = Color(0xFF38BDF8)
    val WarningAmber = Color(0xFFFBBF24)
    val ErrorRed = Color(0xFFF87171)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFB8C2D1)
    val TextMuted = Color(0xFF7B8596)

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

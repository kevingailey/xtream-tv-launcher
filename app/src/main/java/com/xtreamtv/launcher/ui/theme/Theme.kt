package com.xtreamtv.launcher.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object TvColors {
    val Background = Color(0xFF0B0C0F)
    val Surface = Color(0xFF13161C)
    val SurfaceElevated = Color(0xFF1C2029)
    val CardBorder = Color(0xFF262C38)
    val RailBackground = Color(0xFF090A0D)

    val HuluGreen = Color(0xFF1CE783)
    val FocusRing = Color(0xFFFFFFFF)
    val FocusAccent = HuluGreen
    val LiveGreen = HuluGreen
    val CatchUpBlue = Color(0xFF38BDF8)
    val WarningAmber = Color(0xFFFBBF24)
    val ErrorRed = Color(0xFFF87171)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFB8C2D1)
    val TextMuted = Color(0xFF7B8596)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun XtreamTvLauncherTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = TvColors.HuluGreen,
        onPrimary = TvColors.Background,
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

    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}

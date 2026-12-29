package com.xtreamtv.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.xtreamtv.launcher.ui.theme.TvColors

@Composable
fun TvSlimProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    fillColor: Color = TvColors.Accent,
    trackColor: Color = Color.White.copy(alpha = 0.16f),
    cornerRadiusDp: Float = 2f
) {
    val clamped = progress.coerceIn(0f, 1f)
    Spacer(
        modifier = modifier.drawBehind {
            val r = cornerRadiusDp.dp.toPx()
            val cr = CornerRadius(r, r)
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = cr
            )
            if (clamped > 0f) {
                drawRoundRect(
                    color = fillColor,
                    size = Size(size.width * clamped, size.height),
                    cornerRadius = cr
                )
            }
        }
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvLivePill(
    label: String = "LIVE",
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(TvColors.LiveRed.copy(alpha = 0.16f))
            .border(1.dp, TvColors.LiveRed.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(TvColors.LiveRed)
        )
        Text(
            text = label,
            color = Color(0xFFFF8A8A),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp
        )
    }
}

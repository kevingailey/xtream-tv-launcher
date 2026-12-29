package com.xtreamtv.launcher.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsFootball
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalContentColor as TvLocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleStatus
import com.xtreamtv.launcher.data.model.HomeNavSection
import com.xtreamtv.launcher.data.model.SidebarBrandIcon
import com.xtreamtv.launcher.ui.theme.TvColors

fun SidebarBrandIcon.toImageVector(): ImageVector? = when (this) {
    SidebarBrandIcon.LETTER -> null
    SidebarBrandIcon.LIVE_TV -> Icons.Rounded.LiveTv
    SidebarBrandIcon.TV -> Icons.Rounded.Tv
    SidebarBrandIcon.MOVIE -> Icons.Rounded.Movie
    SidebarBrandIcon.THEATERS -> Icons.Rounded.Theaters
    SidebarBrandIcon.PLAY -> Icons.Rounded.PlayArrow
    SidebarBrandIcon.BOLT -> Icons.Rounded.Bolt
    SidebarBrandIcon.STAR -> Icons.Rounded.Star
    SidebarBrandIcon.FAVORITE -> Icons.Rounded.Favorite
    SidebarBrandIcon.ROCKET -> Icons.Rounded.RocketLaunch
    SidebarBrandIcon.FLIGHT -> Icons.Rounded.Flight
    SidebarBrandIcon.HOME -> Icons.Rounded.Home
    SidebarBrandIcon.SPORTS -> Icons.Rounded.SportsFootball
    SidebarBrandIcon.SATELLITE -> Icons.Rounded.SatelliteAlt
    SidebarBrandIcon.DIAMOND -> Icons.Rounded.Diamond
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HuluNavRail(
    activeSection: HomeNavSection,
    tailscaleStatus: EmbeddedTailscaleStatus,
    isWifiConnected: Boolean,
    brandName: String = "xtream",
    brandIcon: SidebarBrandIcon = SidebarBrandIcon.LETTER,
    onSelectSection: (HomeNavSection) -> Unit,
    hasActiveReminders: Boolean = false,
    onOpenCurator: () -> Unit = {},
    onOpenAssistant: () -> Unit = {},
    onOpenWifi: () -> Unit,
    onOpenTailscale: () -> Unit,
    onOpenCustomizeRows: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var hasFocusWithin by remember { mutableStateOf(false) }
    val railWidth by animateDpAsState(
        targetValue = if (hasFocusWithin) 186.dp else 72.dp,
        animationSpec = tween(durationMillis = 160),
        label = "HuluNavRailWidth"
    )
    val hairlineColor = TvColors.Hairline

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = if (hasFocusWithin) Alignment.Start else Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxHeight()
            .width(railWidth)
            .background(TvColors.RailBackground)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawLine(
                    color = hairlineColor,
                    start = Offset(size.width - stroke / 2f, 0f),
                    end = Offset(size.width - stroke / 2f, size.height),
                    strokeWidth = stroke
                )
            }
            .onFocusChanged { state -> hasFocusWithin = state.hasFocus }
            .padding(vertical = 14.dp, horizontal = 10.dp)
    ) {
        // Brand badge
        Column(
            horizontalAlignment = if (hasFocusWithin) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val displayName = brandName.trim().ifBlank { "xtream" }
            val brandVector = brandIcon.toImageVector()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (hasFocusWithin) Arrangement.Start else Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (hasFocusWithin) 8.dp else 0.dp, vertical = 6.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.16f),
                                    Color.Transparent
                                )
                            )
                        )
                        .background(TvColors.Accent)
                ) {
                    if (brandVector != null) {
                        Icon(
                            imageVector = brandVector,
                            contentDescription = displayName,
                            tint = TvColors.OnAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Text(
                            text = displayName.first().uppercaseChar().toString(),
                            color = TvColors.OnAccent,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
                if (hasFocusWithin) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = displayName,
                        color = TvColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            NavRailItem(
                icon = Icons.Rounded.Home,
                label = "Home",
                selected = activeSection == HomeNavSection.HOME,
                expanded = hasFocusWithin,
                onClick = { onSelectSection(HomeNavSection.HOME) }
            )
            NavRailItem(
                icon = Icons.Rounded.LiveTv,
                label = "Live TV",
                selected = activeSection == HomeNavSection.LIVE_TV,
                expanded = hasFocusWithin,
                onClick = { onSelectSection(HomeNavSection.LIVE_TV) }
            )
            NavRailItem(
                icon = Icons.Rounded.Movie,
                label = "Movies",
                selected = activeSection == HomeNavSection.MOVIES,
                expanded = hasFocusWithin,
                onClick = { onSelectSection(HomeNavSection.MOVIES) }
            )
            NavRailItem(
                icon = Icons.Rounded.Tv,
                label = "TV Shows",
                selected = activeSection == HomeNavSection.SERIES,
                expanded = hasFocusWithin,
                onClick = { onSelectSection(HomeNavSection.SERIES) }
            )
            NavRailItem(
                icon = Icons.Rounded.Search,
                label = "Search",
                selected = activeSection == HomeNavSection.SEARCH,
                expanded = hasFocusWithin,
                onClick = { onSelectSection(HomeNavSection.SEARCH) }
            )
            NavRailItem(
                icon = Icons.Rounded.Apps,
                label = "Apps",
                selected = activeSection == HomeNavSection.APPS,
                expanded = hasFocusWithin,
                onClick = { onSelectSection(HomeNavSection.APPS) }
            )
            NavRailItem(
                icon = Icons.Rounded.AutoAwesome,
                label = "For You",
                selected = false,
                expanded = hasFocusWithin,
                onClick = onOpenCurator
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (hasFocusWithin) 8.dp else 10.dp, vertical = 6.dp)
                    .height(1.dp)
                    .background(TvColors.Hairline)
            )
            NavRailItem(
                icon = Icons.Rounded.Mic,
                label = "Assistant",
                selected = false,
                expanded = hasFocusWithin,
                statusDotColor = if (hasActiveReminders) TvColors.HuluGreen else null,
                onClick = onOpenAssistant
            )
            NavRailItem(
                icon = if (isWifiConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                label = "Wi-Fi",
                selected = false,
                expanded = hasFocusWithin,
                statusDotColor = if (isWifiConnected) TvColors.Accent else TvColors.ErrorRed,
                onClick = onOpenWifi
            )
            val dotColor = when (tailscaleStatus) {
                EmbeddedTailscaleStatus.RUNNING -> TvColors.HuluGreen
                EmbeddedTailscaleStatus.STARTING,
                EmbeddedTailscaleStatus.NEEDS_LOGIN -> TvColors.WarningAmber
                EmbeddedTailscaleStatus.ERROR -> TvColors.ErrorRed
                EmbeddedTailscaleStatus.STOPPED -> null
            }
            NavRailItem(
                icon = Icons.Rounded.VpnLock,
                label = "Tailscale",
                selected = false,
                expanded = hasFocusWithin,
                statusDotColor = dotColor,
                onClick = onOpenTailscale
            )
            NavRailItem(
                icon = Icons.Rounded.Tune,
                label = "Rows",
                selected = false,
                expanded = hasFocusWithin,
                onClick = onOpenCustomizeRows
            )
            NavRailItem(
                icon = Icons.Rounded.Settings,
                label = "Settings",
                selected = false,
                expanded = hasFocusWithin,
                onClick = onOpenSettings
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NavRailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    expanded: Boolean,
    statusDotColor: Color? = null,
    onClick: () -> Unit
) {
    var isItemFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent,
            contentColor = if (selected) TvColors.TextPrimary else TvColors.TextSecondary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .onFocusChanged { isItemFocused = it.isFocused }
    ) {
        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth()) {
            if (selected && !isItemFocused) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(3.dp)
                        .height(16.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(TvColors.Accent)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
                modifier = Modifier
                    .align(if (expanded) Alignment.CenterStart else Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = if (expanded) 12.dp else 0.dp)
            ) {
                Box {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = TvLocalContentColor.current,
                        modifier = Modifier.size(19.dp)
                    )
                    if (statusDotColor != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                                .border(1.5.dp, if (isItemFocused) TvColors.FocusRing else TvColors.RailBackground, CircleShape)
                        )
                    }
                }
                if (expanded) {
                    Spacer(Modifier.width(11.dp))
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

package com.xtreamtv.launcher.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.focus.onFocusChanged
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
    onOpenAssistant: () -> Unit = {},
    onOpenWifi: () -> Unit,
    onOpenTailscale: () -> Unit,
    onOpenCustomizeRows: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var hasFocusWithin by remember { mutableStateOf(false) }
    val railWidth by animateDpAsState(
        targetValue = if (hasFocusWithin) 186.dp else 74.dp,
        animationSpec = tween(durationMillis = 160),
        label = "HuluNavRailWidth"
    )

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = if (hasFocusWithin) Alignment.Start else Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxHeight()
            .width(railWidth)
            .background(TvColors.RailBackground.copy(alpha = 0.96f))
            .onFocusChanged { state -> hasFocusWithin = state.hasFocus }
            .padding(vertical = 14.dp, horizontal = 10.dp)
    ) {
        // Brand badge
        Column(
            horizontalAlignment = if (hasFocusWithin) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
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
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TvColors.HuluGreen)
                ) {
                    if (brandVector != null) {
                        Icon(
                            imageVector = brandVector,
                            contentDescription = displayName,
                            tint = TvColors.OnAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text(
                            text = displayName.first().uppercaseChar().toString(),
                            color = TvColors.OnAccent,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
                if (hasFocusWithin) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = displayName,
                        color = TvColors.HuluGreen,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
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
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) TvColors.HuluGreen.copy(alpha = 0.16f) else Color.Transparent,
            contentColor = if (selected) TvColors.HuluGreen else TvColors.TextSecondary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (expanded) 12.dp else 0.dp)
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = TvLocalContentColor.current,
                    modifier = Modifier.size(21.dp)
                )
                if (statusDotColor != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                }
            }
            if (expanded) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

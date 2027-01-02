package com.xtreamtv.launcher.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.apps.AppArtwork
import com.xtreamtv.launcher.data.harness.LiveSportsGame
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.HomeNavSection
import com.xtreamtv.launcher.data.model.HomeRowKind
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.StreamFormat
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.WatchHistoryItem
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder
import com.xtreamtv.launcher.ui.ConnectionState
import com.xtreamtv.launcher.ui.LauncherUiState
import com.xtreamtv.launcher.ui.components.ContinueWatchingCard
import com.xtreamtv.launcher.ui.components.HeroBackdropLayer
import com.xtreamtv.launcher.ui.components.HeroMetadataOverlay
import com.xtreamtv.launcher.ui.components.HuluNavRail
import com.xtreamtv.launcher.ui.components.LiveChannelCard
import com.xtreamtv.launcher.ui.components.MoviePosterCard
import com.xtreamtv.launcher.ui.components.SeriesPosterCard
import com.xtreamtv.launcher.ui.components.SportsScoreTicker
import com.xtreamtv.launcher.ui.components.TvAppCard
import com.xtreamtv.launcher.ui.theme.TvColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LauncherHomeScreen(
    state: LauncherUiState,
    loadAppArtwork: (String) -> AppArtwork,
    onSelectSection: (HomeNavSection) -> Unit,
    onSelectLiveCategory: (String) -> Unit,
    onSelectVodCategory: (String) -> Unit,
    onSelectSeriesCategory: (String) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onChannelFocused: (LiveChannel) -> Unit,
    onChannelClick: (LiveChannel, List<LiveChannel>) -> Unit,
    onRestartShow: (LiveChannel) -> Unit,
    onOpenCatchUp: (LiveChannel) -> Unit,
    onPlayCatchUpProgram: (LiveChannel, EpgProgram) -> Unit,
    onHydrateGuideChannels: (List<LiveChannel>) -> Unit,
    onShowBanner: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onMovieFocused: (VodMovie) -> Unit,
    onMovieClick: (VodMovie) -> Unit,
    onPlayMovie: (VodMovie) -> Unit,
    onSeriesFocused: (VodSeries) -> Unit,
    onSeriesClick: (VodSeries) -> Unit,
    onHistoryFocused: (WatchHistoryItem) -> Unit,
    onHistoryClick: (WatchHistoryItem) -> Unit,
    onAppFocused: (TvAppInfo) -> Unit,
    onAppClick: (TvAppInfo) -> Unit,
    onOpenCurator: () -> Unit = {},
    onOpenAssistant: () -> Unit = {},
    onOpenWifi: () -> Unit,
    onOpenTailscale: () -> Unit,
    onOpenCustomizeRows: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnableDemoMode: () -> Unit,
    onCancelAutoTune: () -> Unit = {},
    onSportsGameClick: (LiveSportsGame) -> Unit = {},
    onDismissBanner: () -> Unit
) {
    val rowsListState = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var initialFocusRequested by remember { mutableStateOf(false) }
    var isLiveVideoPlaying by remember { mutableStateOf(false) }
    var liveTvUseGridView by remember { mutableStateOf(false) }

    val noOverlayOpen = state.detailsOverlay == null &&
        state.catchUpOverlay == null &&
        state.fullscreenPlayback == null &&
        !state.isSettingsOpen &&
        !state.isCustomizeRowsOpen &&
        !state.isTailscaleOverlayOpen &&
        !state.isWifiOverlayOpen &&
        !state.isAssistantOverlayOpen &&
        !state.isCuratorOverlayOpen &&
        state.captivePortalUrl == null

    LaunchedEffect(state.liveChannels.isNotEmpty()) {
        if (!initialFocusRequested && state.liveChannels.isNotEmpty() && noOverlayOpen) {
            initialFocusRequested = true
            delay(150L)
            runCatching { firstFocus.requestFocus() }
        }
    }

    BackHandler(enabled = noOverlayOpen) {
        if (state.pendingAutoTuneChannel != null) {
            onCancelAutoTune()
        } else if (state.activeSection != HomeNavSection.HOME) {
            onSelectSection(HomeNavSection.HOME)
        } else {
            scope.launch {
                rowsListState.animateScrollToItem(0)
                runCatching { firstFocus.requestFocus() }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background)
    ) {
        HuluNavRail(
            activeSection = state.activeSection,
            tailscaleStatus = state.embeddedTailscaleState.status,
            isWifiConnected = state.wifiState.status.isConnected,
            brandName = state.settings.sidebarName,
            brandIcon = state.settings.sidebarIcon,
            onSelectSection = onSelectSection,
            hasActiveReminders = state.showReminders.isNotEmpty(),
            onOpenCurator = onOpenCurator,
            onOpenAssistant = onOpenAssistant,
            onOpenWifi = onOpenWifi,
            onOpenTailscale = onOpenTailscale,
            onOpenCustomizeRows = onOpenCustomizeRows,
            onOpenSettings = onOpenSettings
        )

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when (state.activeSection) {
                HomeNavSection.HOME -> {
                    val previewUrl = remember(
                        state.activePreviewChannel,
                        state.activeBaseUrl,
                        state.resolvedAccountsById,
                        state.settings.username,
                        state.settings.password,
                        state.settings.streamFormat,
                        state.settings.demoMode
                    ) {
                        state.activePreviewChannel?.let { ch ->
                            val creds = state.resolveCredentialsFor(ch.accountId)
                            if (!state.settings.demoMode &&
                                creds.baseUrl.isNotBlank() &&
                                creds.username.isNotBlank() &&
                                creds.password.isNotBlank()
                            ) {
                                XtreamUrlBuilder.liveUrl(
                                    creds.baseUrl,
                                    creds.username,
                                    creds.password,
                                    ch.providerStreamId,
                                    state.settings.streamFormat
                                )
                            } else {
                                when (state.settings.streamFormat) {
                                    StreamFormat.HLS -> ch.streamUrlHls.ifBlank { ch.streamUrlTs }
                                    StreamFormat.MPEG_TS -> ch.streamUrlTs.ifBlank { ch.streamUrlHls }
                                }.takeIf { it.isNotBlank() }
                            }
                        }
                    }
                    HeroBackdropLayer(
                        focusedTarget = state.focusedTarget,
                        previewUrl = previewUrl,
                        streamFormat = state.settings.streamFormat,
                        mutePreview = state.settings.mutePreview,
                        onLivePreviewStateChanged = { isLiveVideoPlaying = it },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    Column(modifier = Modifier.fillMaxSize()) {
                        HeroMetadataOverlay(
                            focusedTarget = state.focusedTarget,
                            favoriteChannelIds = state.settings.favoriteChannelIds,
                            isLiveVideoPlaying = isLiveVideoPlaying,
                            mutePreview = state.settings.mutePreview,
                            connectionState = state.connectionState,
                            onWatchLive = { ch -> onChannelClick(ch, state.liveChannels) },
                            onRestartShow = onRestartShow,
                            onOpenCatchUp = onOpenCatchUp,
                            onToggleFavorite = onToggleFavorite,
                            onPlayMovie = onPlayMovie,
                            onOpenMovieDetails = onMovieClick,
                            onOpenSeriesDetails = onSeriesClick,
                            onConfigureServerClick = onOpenSettings,
                            onEnableDemoMode = onEnableDemoMode,
                            epgByStreamId = state.epgByStreamId
                        )

                        val visibleRows = remember(state.allRows) { state.visibleHomeRows }
                        val firstRowId = visibleRows.firstOrNull()?.id

                        if (state.sportsGames.any { it.state == "in" || it.state == "pre" }) {
                            SportsScoreTicker(
                                games = state.sportsGames,
                                onGameClick = onSportsGameClick,
                                contentPadding = PaddingValues(horizontal = 28.dp),
                                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                            )
                        }

                        LazyColumn(
                            state = rowsListState,
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 6.dp, bottom = 32.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(items = visibleRows, key = { it.id }) { row ->
                                Column(modifier = Modifier.focusGroup()) {
                                    Text(
                                        text = row.title,
                                        color = TvColors.TextPrimary.copy(alpha = 0.92f),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-0.2).sp
                                    )
                                    Spacer(Modifier.height(8.dp))

                                    when (row.kind) {
                                        HomeRowKind.CONTINUE_WATCHING -> {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                                items(state.continueWatching, key = { it.key }) { item ->
                                                    ContinueWatchingCard(
                                                        item = item,
                                                        onFocused = { onHistoryFocused(item) },
                                                        onClick = { onHistoryClick(item) }
                                                    )
                                                }
                                            }
                                        }

                                        HomeRowKind.FAVORITES -> {
                                            val favs = state.favoriteChannels
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                                items(favs, key = { "fav_${it.streamId}" }) { ch ->
                                                    LiveChannelCard(
                                                        channel = ch,
                                                        isFavorite = true,
                                                        onFocused = { onChannelFocused(ch) },
                                                        onClick = { onChannelClick(ch, favs) },
                                                        epg = state.epgByStreamId[ch.streamId]
                                                    )
                                                }
                                            }
                                        }

                                        HomeRowKind.LIVE_CATEGORY -> {
                                            val channels = state.channelsByCategoryId[row.categoryId].orEmpty()
                                            val isPrimary = row.id == firstRowId
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                                items(channels, key = { "${row.id}_${it.streamId}" }) { ch ->
                                                    val isFirst = isPrimary && ch == channels.firstOrNull()
                                                    LiveChannelCard(
                                                        channel = ch,
                                                        isFavorite = ch.streamId in state.settings.favoriteChannelIds,
                                                        onFocused = { onChannelFocused(ch) },
                                                        onClick = { onChannelClick(ch, channels) },
                                                        modifier = if (isFirst) Modifier.focusRequester(firstFocus) else Modifier,
                                                        epg = state.epgByStreamId[ch.streamId]
                                                    )
                                                }
                                            }
                                        }

                                        HomeRowKind.NEWLY_ADDED_MOVIES -> {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                                items(state.vodMovies.take(20), key = { "mov_${it.streamId}" }) { movie ->
                                                    MoviePosterCard(
                                                        movie = movie,
                                                        onFocused = { onMovieFocused(movie) },
                                                        onClick = { onMovieClick(movie) }
                                                    )
                                                }
                                            }
                                        }

                                        HomeRowKind.NEWLY_ADDED_SERIES -> {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                                items(state.vodSeries.take(20), key = { "ser_${it.seriesId}" }) { series ->
                                                    SeriesPosterCard(
                                                        series = series,
                                                        onFocused = { onSeriesFocused(series) },
                                                        onClick = { onSeriesClick(series) }
                                                    )
                                                }
                                            }
                                        }

                                        HomeRowKind.APPS -> {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                                items(state.installedApps.take(15), key = { it.packageName }) { app ->
                                                    TvAppCard(
                                                        app = app,
                                                        loadArtwork = loadAppArtwork,
                                                        onFocused = { onAppFocused(app) },
                                                        onClick = { onAppClick(app) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HomeNavSection.LIVE_TV -> {
                    val liveChannels = remember(
                        state.selectedLiveCategoryId,
                        state.liveChannels,
                        state.channelsByCategoryId,
                        state.settings.favoriteChannelIds,
                        state.sportsByChannelId
                    ) { state.filteredLiveChannels }
                    if (liveTvUseGridView) {
                        LiveTvBrowserPane(
                            channels = liveChannels,
                            categories = state.liveCategories,
                            selectedCategoryId = state.selectedLiveCategoryId,
                            favoriteIds = state.settings.favoriteChannelIds,
                            epgByStreamId = state.epgByStreamId,
                            onSelectCategory = onSelectLiveCategory,
                            onChannelFocused = onChannelFocused,
                            onChannelClick = { ch -> onChannelClick(ch, liveChannels) },
                            onOpenCatchUp = onOpenCatchUp,
                            onSwitchToGuideView = { liveTvUseGridView = false }
                        )
                    } else {
                        LiveTvGuidePane(
                            channels = liveChannels,
                            categories = state.liveCategories,
                            selectedCategoryId = state.selectedLiveCategoryId,
                            favoriteIds = state.settings.favoriteChannelIds,
                            onSelectCategory = onSelectLiveCategory,
                            onChannelFocused = onChannelFocused,
                            onWatchLive = { ch -> onChannelClick(ch, liveChannels) },
                            onRestartShow = onRestartShow,
                            onOpenCatchUp = onOpenCatchUp,
                            onPlayCatchUpProgram = onPlayCatchUpProgram,
                            onToggleFavorite = onToggleFavorite,
                            onHydrateGuideChannels = onHydrateGuideChannels,
                            onShowBanner = onShowBanner,
                            onSwitchToGridView = { liveTvUseGridView = true },
                            sportsGames = state.sportsGames,
                            sportsByChannelId = state.sportsByChannelId,
                            epgByStreamId = state.epgByStreamId,
                            onSportsGameClick = onSportsGameClick
                        )
                    }
                }

                HomeNavSection.MOVIES -> {
                    val movies = remember(state.selectedVodCategoryId, state.vodMovies) {
                        state.filteredVodMovies
                    }
                    MoviesBrowserPane(
                        movies = movies,
                        categories = state.vodCategories,
                        selectedCategoryId = state.selectedVodCategoryId,
                        onSelectCategory = onSelectVodCategory,
                        onMovieFocused = onMovieFocused,
                        onMovieClick = onMovieClick
                    )
                }

                HomeNavSection.SERIES -> {
                    val seriesList = remember(state.selectedSeriesCategoryId, state.vodSeries) {
                        state.filteredVodSeries
                    }
                    SeriesBrowserPane(
                        seriesList = seriesList,
                        categories = state.seriesCategories,
                        selectedCategoryId = state.selectedSeriesCategoryId,
                        onSelectCategory = onSelectSeriesCategory,
                        onSeriesFocused = onSeriesFocused,
                        onSeriesClick = onSeriesClick
                    )
                }

                HomeNavSection.SEARCH -> {
                    SearchBrowserPane(
                        query = state.searchQuery,
                        channels = state.liveChannels,
                        movies = state.vodMovies,
                        seriesList = state.vodSeries,
                        favoriteIds = state.settings.favoriteChannelIds,
                        epgByStreamId = state.epgByStreamId,
                        onQueryChanged = onSearchQueryChanged,
                        onChannelFocused = onChannelFocused,
                        onChannelClick = { ch -> onChannelClick(ch, state.liveChannels) },
                        onMovieFocused = onMovieFocused,
                        onMovieClick = onMovieClick,
                        onSeriesFocused = onSeriesFocused,
                        onSeriesClick = onSeriesClick
                    )
                }

                HomeNavSection.APPS -> {
                    AppsBrowserPane(
                        apps = state.installedApps,
                        loadArtwork = loadAppArtwork,
                        onAppFocused = onAppFocused,
                        onAppClick = onAppClick
                    )
                }
            }

            // Quiet top-right clock + connection status pill
            TopRightClock(
                connectionState = state.connectionState,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp, end = 28.dp)
            )

            state.pendingAutoTuneChannel?.let { ch ->
                Surface(
                    onClick = onCancelAutoTune,
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = TvColors.Accent.copy(alpha = 0.94f),
                        contentColor = TvColors.OnAccent,
                        focusedContainerColor = TvColors.FocusRing,
                        focusedContentColor = TvColors.Background
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 22.dp)
                ) {
                    Text(
                        text = "Booting to ${ch.name} in ${state.pendingAutoTuneSecondsLeft}s…  ·  Press Back or OK to Cancel",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }
            }

            if (state.pendingAutoTuneChannel == null && !state.statusBannerMessage.isNullOrBlank()) {
                Surface(
                    onClick = onDismissBanner,
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = TvColors.SurfaceElevated.copy(alpha = 0.96f),
                        contentColor = TvColors.TextPrimary,
                        focusedContainerColor = TvColors.HuluGreen,
                        focusedContentColor = TvColors.OnAccent
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, TvColors.HuluGreen.copy(alpha = 0.4f))),
                        focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 22.dp)
                ) {
                    Text(
                        text = "${state.statusBannerMessage}  ·  Dismiss",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveTvBrowserPane(
    channels: List<LiveChannel>,
    categories: List<MediaCategory>,
    selectedCategoryId: String,
    favoriteIds: Set<String>,
    epgByStreamId: Map<String, ChannelEpgData> = emptyMap(),
    onSelectCategory: (String) -> Unit,
    onChannelFocused: (LiveChannel) -> Unit,
    onChannelClick: (LiveChannel) -> Unit,
    onOpenCatchUp: (LiveChannel) -> Unit,
    onSwitchToGuideView: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, top = 22.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Live TV", color = TvColors.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            CategoryFilterPill("Switch to Guide", selected = false, onClick = onSwitchToGuideView)
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                CategoryFilterPill("All Channels", selectedCategoryId == "all") { onSelectCategory("all") }
            }
            item {
                CategoryFilterPill("↺ Catch-Up TV", selectedCategoryId == "catchup") { onSelectCategory("catchup") }
            }
            item {
                CategoryFilterPill("★ Favorites", selectedCategoryId == "favorites") { onSelectCategory("favorites") }
            }
            items(categories, key = { it.id }) { cat ->
                CategoryFilterPill(cat.name, selectedCategoryId == cat.id) { onSelectCategory(cat.id) }
            }
        }
        Spacer(Modifier.height(16.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 214.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(channels, key = { it.streamId }) { ch ->
                LiveChannelCard(
                    channel = ch,
                    isFavorite = ch.streamId in favoriteIds,
                    onFocused = { onChannelFocused(ch) },
                    onClick = { onChannelClick(ch) },
                    epg = epgByStreamId[ch.streamId]
                )
            }
        }
    }
}

@Composable
private fun MoviesBrowserPane(
    movies: List<VodMovie>,
    categories: List<MediaCategory>,
    selectedCategoryId: String,
    onSelectCategory: (String) -> Unit,
    onMovieFocused: (VodMovie) -> Unit,
    onMovieClick: (VodMovie) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, top = 22.dp)
    ) {
        Text("Movies", color = TvColors.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { CategoryFilterPill("All Movies", selectedCategoryId == "all") { onSelectCategory("all") } }
            items(categories, key = { it.id }) { cat ->
                CategoryFilterPill(cat.name, selectedCategoryId == cat.id) { onSelectCategory(cat.id) }
            }
        }
        Spacer(Modifier.height(16.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 142.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(movies, key = { it.streamId }) { movie ->
                MoviePosterCard(movie = movie, onFocused = { onMovieFocused(movie) }, onClick = { onMovieClick(movie) })
            }
        }
    }
}

@Composable
private fun SeriesBrowserPane(
    seriesList: List<VodSeries>,
    categories: List<MediaCategory>,
    selectedCategoryId: String,
    onSelectCategory: (String) -> Unit,
    onSeriesFocused: (VodSeries) -> Unit,
    onSeriesClick: (VodSeries) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, top = 22.dp)
    ) {
        Text("TV Shows", color = TvColors.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { CategoryFilterPill("All Series", selectedCategoryId == "all") { onSelectCategory("all") } }
            items(categories, key = { it.id }) { cat ->
                CategoryFilterPill(cat.name, selectedCategoryId == cat.id) { onSelectCategory(cat.id) }
            }
        }
        Spacer(Modifier.height(16.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 142.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(seriesList, key = { it.seriesId }) { s ->
                SeriesPosterCard(series = s, onFocused = { onSeriesFocused(s) }, onClick = { onSeriesClick(s) })
            }
        }
    }
}

@Composable
private fun SearchBrowserPane(
    query: String,
    channels: List<LiveChannel>,
    movies: List<VodMovie>,
    seriesList: List<VodSeries>,
    favoriteIds: Set<String>,
    epgByStreamId: Map<String, ChannelEpgData> = emptyMap(),
    onQueryChanged: (String) -> Unit,
    onChannelFocused: (LiveChannel) -> Unit,
    onChannelClick: (LiveChannel) -> Unit,
    onMovieFocused: (VodMovie) -> Unit,
    onMovieClick: (VodMovie) -> Unit,
    onSeriesFocused: (VodSeries) -> Unit,
    onSeriesClick: (VodSeries) -> Unit
) {
    val searchResults by produceState(
        initialValue = Triple(channels.take(12), movies.take(12), seriesList.take(12)),
        key1 = query,
        key2 = channels,
        key3 = movies
    ) {
        val q = query.trim().lowercase()
        if (q.isNotEmpty()) delay(180L)
        value = withContext(Dispatchers.Default) {
            if (q.isEmpty()) {
                Triple(channels.take(12), movies.take(12), seriesList.take(12))
            } else {
                val ch = channels.filter {
                    it.name.lowercase().contains(q) ||
                        (it.resolvedCurrentProgram(epgByStreamId)?.title?.lowercase()?.contains(q) == true)
                }.take(20)
                val mov = movies.filter { it.name.lowercase().contains(q) }.take(20)
                val ser = seriesList.filter { it.name.lowercase().contains(q) }.take(20)
                Triple(ch, mov, ser)
            }
        }
    }
    val matchingChannels = searchResults.first
    val matchingMovies = searchResults.second
    val matchingSeries = searchResults.third

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, top = 22.dp)
    ) {
        Text("Search", color = TvColors.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChanged,
            singleLine = true,
            label = { Text("Search live channels, shows, movies, or series...", color = TvColors.TextMuted) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TvColors.TextPrimary,
                unfocusedTextColor = TvColors.TextPrimary,
                focusedBorderColor = TvColors.HuluGreen,
                unfocusedBorderColor = TvColors.CardBorder,
                cursorColor = TvColors.HuluGreen
            ),
            modifier = Modifier.fillMaxWidth(0.7f)
        )
        Spacer(Modifier.height(16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (matchingChannels.isNotEmpty()) {
                item {
                    Text("Live Channels", color = TvColors.TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(matchingChannels, key = { "sc_${it.streamId}" }) { ch ->
                            LiveChannelCard(ch, ch.streamId in favoriteIds, { onChannelFocused(ch) }, { onChannelClick(ch) }, epg = epgByStreamId[ch.streamId])
                        }
                    }
                }
            }
            if (matchingMovies.isNotEmpty()) {
                item {
                    Text("Movies", color = TvColors.TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(matchingMovies, key = { "sm_${it.streamId}" }) { m ->
                            MoviePosterCard(m, { onMovieFocused(m) }, { onMovieClick(m) })
                        }
                    }
                }
            }
            if (matchingSeries.isNotEmpty()) {
                item {
                    Text("TV Shows", color = TvColors.TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(matchingSeries, key = { "ss_${it.seriesId}" }) { s ->
                            SeriesPosterCard(s, { onSeriesFocused(s) }, { onSeriesClick(s) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsBrowserPane(
    apps: List<TvAppInfo>,
    loadArtwork: (String) -> AppArtwork,
    onAppFocused: (TvAppInfo) -> Unit,
    onAppClick: (TvAppInfo) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, top = 22.dp)
    ) {
        Text("Installed Apps", color = TvColors.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(16.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 176.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(apps, key = { it.packageName }) { app ->
                TvAppCard(app, loadArtwork, { onAppFocused(app) }, { onAppClick(app) })
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CategoryFilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) TvColors.Accent.copy(alpha = 0.16f) else TvColors.Surface,
            contentColor = if (selected) TvColors.Accent else TvColors.TextSecondary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(
                    1.dp,
                    if (selected) TvColors.Accent.copy(alpha = 0.45f) else TvColors.Hairline
                )
            ),
            focusedBorder = Border(BorderStroke(1.5.dp, TvColors.FocusRing))
        )
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopRightClock(connectionState: ConnectionState, modifier: Modifier = Modifier) {
    var clockPair by remember { mutableStateOf(formatCurrentDateAndTime()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockPair = formatCurrentDateAndTime()
            delay(30_000L)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
    ) {
        val statusLabel = when (connectionState) {
            is ConnectionState.Demo -> "DEMO"
            is ConnectionState.Loading -> "LOADING..."
            is ConnectionState.Error -> "OFFLINE"
            else -> null
        }
        if (statusLabel != null) {
            Text(
                text = statusLabel,
                color = if (connectionState is ConnectionState.Error) TvColors.ErrorRed else TvColors.WarningAmber,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
        }
        Text(
            text = clockPair.first,
            color = TvColors.TextMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = clockPair.second,
            color = TvColors.TextPrimary.copy(alpha = 0.90f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

private fun formatCurrentDateAndTime(): Pair<String, String> {
    val now = Date()
    val date = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now)
    val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
    return date to time
}

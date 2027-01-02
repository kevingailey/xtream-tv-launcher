package com.xtreamtv.launcher.ui

import androidx.compose.runtime.Immutable
import com.xtreamtv.launcher.data.assistant.AssistantUiState
import com.xtreamtv.launcher.data.assistant.ShowReminder
import com.xtreamtv.launcher.data.harness.CatchMeUpResult
import com.xtreamtv.launcher.data.harness.ChannelSportsBadge
import com.xtreamtv.launcher.data.harness.CrunchTimeAlert
import com.xtreamtv.launcher.data.harness.CuratorResult
import com.xtreamtv.launcher.data.harness.GameStatsSummary
import com.xtreamtv.launcher.data.harness.LiveSportsChannelEntry
import com.xtreamtv.launcher.data.harness.LiveSportsGame
import com.xtreamtv.launcher.data.harness.XRayContextResult
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.ConnectionTestResult
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleState
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.HomeNavSection
import com.xtreamtv.launcher.data.model.HomeRowConfig
import com.xtreamtv.launcher.data.model.HomeRowKind
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.ResolvedXtreamAccount
import com.xtreamtv.launcher.data.model.SeriesDetails
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.WatchHistoryItem
import com.xtreamtv.launcher.data.model.XtreamAccount
import com.xtreamtv.launcher.data.model.XtreamAccountInfo
import com.xtreamtv.launcher.data.network.ConnectionDiagnosticsReport
import com.xtreamtv.launcher.data.network.WifiUiState
import com.xtreamtv.launcher.data.root.SystemHealthSnapshot
import com.xtreamtv.launcher.data.update.OtaUpdateState
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder

data class ResolvedAccountCreds(
    val baseUrl: String,
    val username: String,
    val password: String,
    val serverTimezone: String,
    val rawServerUrl: String
)

sealed interface ConnectionState {
    data object Unconfigured : ConnectionState
    data object Loading : ConnectionState
    data class Connected(val accountInfo: XtreamAccountInfo? = null) : ConnectionState
    data object Demo : ConnectionState
    data class Error(val message: String) : ConnectionState
}

sealed interface FocusedTarget {
    data object None : FocusedTarget
    data class Channel(val channel: LiveChannel) : FocusedTarget
    data class Movie(val movie: VodMovie) : FocusedTarget
    data class Series(val series: VodSeries) : FocusedTarget
    data class History(val item: WatchHistoryItem) : FocusedTarget
    data class App(val app: TvAppInfo) : FocusedTarget
}

sealed interface ActiveDetailsOverlay {
    data class Movie(val movie: VodMovie, val isLoading: Boolean = false) : ActiveDetailsOverlay
    data class Series(val series: VodSeries, val details: SeriesDetails? = null, val isLoading: Boolean = false) : ActiveDetailsOverlay
}

data class CatchUpOverlayState(
    val channel: LiveChannel,
    val isLoading: Boolean = false
)

@Immutable
data class LauncherUiState(
    val settings: LauncherSettings = LauncherSettings(),
    val activeSection: HomeNavSection = HomeNavSection.HOME,
    val connectionState: ConnectionState = ConnectionState.Unconfigured,
    val activeBaseUrl: String = "",
    val accountInfo: XtreamAccountInfo? = null,
    val xtreamAccounts: List<XtreamAccount> = emptyList(),
    val resolvedAccountsById: Map<String, ResolvedXtreamAccount> = emptyMap(),
    val liveCategories: List<MediaCategory> = emptyList(),
    val liveChannels: List<LiveChannel> = emptyList(),
    val channelsByCategoryId: Map<String, List<LiveChannel>> = emptyMap(),
    val epgByStreamId: Map<String, ChannelEpgData> = emptyMap(),
    val vodCategories: List<MediaCategory> = emptyList(),
    val vodMovies: List<VodMovie> = emptyList(),
    val seriesCategories: List<MediaCategory> = emptyList(),
    val vodSeries: List<VodSeries> = emptyList(),
    val watchHistory: List<WatchHistoryItem> = emptyList(),
    val continueWatching: List<WatchHistoryItem> = emptyList(),
    val installedApps: List<TvAppInfo> = emptyList(),
    val selectedLiveCategoryId: String = "all",
    val selectedVodCategoryId: String = "all",
    val selectedSeriesCategoryId: String = "all",
    val searchQuery: String = "",
    val allRows: List<HomeRowConfig> = emptyList(),
    val focusedTarget: FocusedTarget = FocusedTarget.None,
    val activePreviewChannel: LiveChannel? = null,
    val fullscreenPlayback: FullscreenPlaybackTarget? = null,
    val aiCcEnabled: Boolean = false,
    val nativeCcEnabled: Boolean = false,
    val inCommercialBreak: Boolean = false,
    val commercialSpanCount: Int = 0,
    val skipCommercialNonce: Int = 0,
    val tvMutedForRemoteListen: Boolean = false,
    val bounceChannelAId: String = "",
    val bounceChannelAName: String = "",
    val bounceChannelBId: String = "",
    val bounceChannelBName: String = "",
    val bounceAutoFlipEnabled: Boolean = false,
    val detailsOverlay: ActiveDetailsOverlay? = null,
    val catchUpOverlay: CatchUpOverlayState? = null,
    val isSettingsOpen: Boolean = false,
    val isCustomizeRowsOpen: Boolean = false,
    val isTailscaleOverlayOpen: Boolean = false,
    val isWifiOverlayOpen: Boolean = false,
    val isAssistantOverlayOpen: Boolean = false,
    val assistantState: AssistantUiState = AssistantUiState(),
    val showReminders: List<ShowReminder> = emptyList(),
    val activeReminderAlert: ShowReminder? = null,
    val wifiState: WifiUiState = WifiUiState(),
    val lastWatchedChannelId: String = "",
    val pendingAutoTuneChannel: LiveChannel? = null,
    val pendingAutoTuneSecondsLeft: Int = 0,
    val captivePortalUrl: String? = null,
    val diagnosticsReport: ConnectionDiagnosticsReport? = null,
    val isRunningDiagnostics: Boolean = false,
    val systemHealth: SystemHealthSnapshot = SystemHealthSnapshot(),
    val sportsGames: List<LiveSportsGame> = emptyList(),
    val sportsByChannelId: Map<String, ChannelSportsBadge> = emptyMap(),
    val sportsUpdatedAtMs: Long = 0L,
    val activeGameStats: GameStatsSummary? = null,
    val isLoadingGameStats: Boolean = false,
    val activeCrunchTimeAlert: CrunchTimeAlert? = null,
    val liveSportsSwitcherEntries: List<LiveSportsChannelEntry> = emptyList(),
    val hasPreviousChannel: Boolean = false,
    val activeSmartRecap: CatchMeUpResult? = null,
    val isLoadingSmartRecap: Boolean = false,
    val isCuratorOverlayOpen: Boolean = false,
    val curatorResult: CuratorResult? = null,
    val isLoadingCurator: Boolean = false,
    val curatorMood: String = "",
    val pendingSeekPositionMs: Long = -1L,
    val pendingSeekLabel: String? = null,
    val pendingSeekNonce: Int = 0,
    val pendingPlayWhenReady: Boolean? = null,
    val pendingPlayWhenReadyNonce: Int = 0,
    val openSmartRecapNonce: Int = 0,
    val preferredAudioLanguage: String = "",
    val preferredSubtitleLanguage: String = "",
    val trackPrefNonce: Int = 0,
    val watchAutomationCount: Int = 0,
    val webhookCount: Int = 0,
    val pinnedScoreGameIds: List<String> = emptyList(),
    val pinnedScoreGames: List<LiveSportsGame> = emptyList(),
    val embeddedTailscaleState: EmbeddedTailscaleState = EmbeddedTailscaleState(),
    val webSettingsUrl: String = "",
    val isRefreshing: Boolean = false,
    val connectionTestResult: ConnectionTestResult? = null,
    val statusBannerMessage: String? = null,
    val otaUpdateState: OtaUpdateState = OtaUpdateState.Idle("1.0.0"),
    val feedbackTotalCount: Int = 0,
    val feedbackRatedCount: Int = 0
) {
    val visibleHomeRows: List<HomeRowConfig> by lazy(LazyThreadSafetyMode.NONE) {
        allRows.filter { row ->
            if (row.isHidden) return@filter false
            when (row.kind) {
                HomeRowKind.CONTINUE_WATCHING,
                HomeRowKind.FAVORITES,
                HomeRowKind.LIVE_CATEGORY,
                HomeRowKind.NEWLY_ADDED_MOVIES,
                HomeRowKind.NEWLY_ADDED_SERIES -> row.itemCount > 0
                HomeRowKind.APPS -> true
            }
        }
    }

    val favoriteChannels: List<LiveChannel> by lazy(LazyThreadSafetyMode.NONE) {
        liveChannels.filter { it.streamId in settings.favoriteChannelIds }
    }

    val filteredLiveChannels: List<LiveChannel> by lazy(LazyThreadSafetyMode.NONE) {
        when (selectedLiveCategoryId) {
            "all" -> liveChannels
            "sports" -> liveChannels.filter { it.streamId in sportsByChannelId }
            "favorites" -> favoriteChannels
            "catchup" -> liveChannels.filter { it.hasCatchUp }
            else -> channelsByCategoryId[selectedLiveCategoryId].orEmpty()
        }
    }

    val filteredVodMovies: List<VodMovie> by lazy(LazyThreadSafetyMode.NONE) {
        if (selectedVodCategoryId == "all") vodMovies
        else vodMovies.filter { it.categoryId == selectedVodCategoryId }
    }

    val filteredVodSeries: List<VodSeries> by lazy(LazyThreadSafetyMode.NONE) {
        if (selectedSeriesCategoryId == "all") vodSeries
        else vodSeries.filter { it.categoryId == selectedSeriesCategoryId }
    }

    val hasMultipleEnabledAccounts: Boolean
        get() = xtreamAccounts.count { it.enabled && it.hasCredentials } > 1

    fun resolveCredentialsFor(accountId: String): ResolvedAccountCreds {
        if (accountId.isNotBlank()) {
            resolvedAccountsById[accountId]?.let { resolved ->
                if (resolved.account.hasCredentials) {
                    val base = resolved.baseUrl.ifBlank {
                        XtreamUrlBuilder.normalizeServerUrl(resolved.account.serverUrl)
                    }
                    return ResolvedAccountCreds(
                        baseUrl = base,
                        username = resolved.account.username,
                        password = resolved.account.password,
                        serverTimezone = resolved.accountInfo?.serverTimezone ?: "UTC",
                        rawServerUrl = resolved.account.serverUrl
                    )
                }
            }
            xtreamAccounts.firstOrNull { it.id == accountId && it.hasCredentials }?.let { acct ->
                return ResolvedAccountCreds(
                    baseUrl = XtreamUrlBuilder.normalizeServerUrl(acct.serverUrl),
                    username = acct.username,
                    password = acct.password,
                    serverTimezone = "UTC",
                    rawServerUrl = acct.serverUrl
                )
            }
        }
        return ResolvedAccountCreds(
            baseUrl = activeBaseUrl,
            username = settings.username,
            password = settings.password,
            serverTimezone = accountInfo?.serverTimezone ?: "UTC",
            rawServerUrl = settings.serverUrl
        )
    }
}

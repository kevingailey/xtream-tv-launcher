package com.xtreamtv.launcher.data.model

import androidx.compose.runtime.Immutable
import com.xtreamtv.launcher.data.assistant.LocalLlmPreset
import com.xtreamtv.launcher.data.root.RemapButtonAction
import com.xtreamtv.launcher.data.root.SwappinessProfile
import kotlinx.serialization.Serializable
import java.net.URI
import kotlin.math.ceil

@Immutable
@Serializable
data class XtreamAccount(
    val id: String,
    val label: String = "",
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val enabled: Boolean = true,
    val isPrimary: Boolean = false
) {
    val hasCredentials: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    val displayLabel: String
        get() = label.trim().ifBlank {
            val norm = com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder.normalizeServerUrl(serverUrl)
            val host = runCatching { URI(norm).host.orEmpty() }.getOrDefault("").ifBlank { norm }
            when {
                username.isNotBlank() && host.isNotBlank() -> "$username@$host"
                username.isNotBlank() -> username
                host.isNotBlank() -> host
                else -> id
            }
        }
}

@Immutable
data class ResolvedXtreamAccount(
    val account: XtreamAccount,
    val baseUrl: String = "",
    val accountInfo: XtreamAccountInfo? = null,
    val status: String = "Idle",
    val liveCount: Int = 0,
    val vodCount: Int = 0,
    val seriesCount: Int = 0
)

data class XtreamAccountInfo(
    val username: String = "",
    val status: String = "",
    val expDateEpochSec: Long? = null,
    val activeConnections: Int = 0,
    val maxConnections: Int = 1,
    val serverTimezone: String = "UTC",
    val serverTimeOffsetSec: Long = 0L
)

@Immutable
data class EpgProgram(
    val id: String,
    val title: String,
    val description: String = "",
    val startTimeMs: Long,
    val endTimeMs: Long,
    val startRaw: String? = null,
    val hasArchive: Boolean = false
) {
    val durationMinutes: Int
        get() = ((endTimeMs - startTimeMs).coerceAtLeast(60_000L) / 60_000L).toInt().coerceAtLeast(1)

    fun isLiveAt(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (startTimeMs <= 0L || endTimeMs <= startTimeMs) return false
        return nowMs in startTimeMs until endTimeMs
    }

    fun progressFraction(nowMs: Long = System.currentTimeMillis()): Float {
        if (startTimeMs <= 0L || endTimeMs <= startTimeMs) return 0f
        val elapsed = (nowMs - startTimeMs).toFloat()
        val total = (endTimeMs - startTimeMs).toFloat()
        return (elapsed / total).coerceIn(0f, 1f)
    }

    fun elapsedMinutes(nowMs: Long = System.currentTimeMillis()): Int {
        if (startTimeMs <= 0L) return 0
        return ((nowMs - startTimeMs).coerceAtLeast(0L) / 60_000L).toInt()
    }

    fun remainingMinutes(nowMs: Long = System.currentTimeMillis()): Int {
        if (endTimeMs <= 0L) return 0
        val remainingMs = (endTimeMs - nowMs).coerceAtLeast(0L)
        return ((remainingMs + 59_999L) / 60_000L).toInt()
    }
}

@Immutable
data class LiveChannel(
    val streamId: String,
    val number: String,
    val name: String,
    val logoUrl: String? = null,
    val categoryId: String = "",
    val epgChannelId: String? = null,
    val hasCatchUp: Boolean = false,
    val catchUpDays: Int = 0,
    val streamUrlHls: String = "",
    val streamUrlTs: String = "",
    val currentProgram: EpgProgram? = null,
    val nextProgram: EpgProgram? = null,
    val catchUpPrograms: List<EpgProgram> = emptyList(),
    val guidePrograms: List<EpgProgram> = emptyList(),
    val accountId: String = "",
    val accountLabel: String = "",
    val rawStreamId: String = ""
) {
    val providerStreamId: String
        get() = rawStreamId.ifBlank { streamId.substringAfter("::", streamId) }

    fun resolvedCurrentProgram(epgMap: Map<String, ChannelEpgData>): EpgProgram? =
        epgMap[streamId]?.currentProgram ?: currentProgram

    fun resolvedNextProgram(epgMap: Map<String, ChannelEpgData>): EpgProgram? =
        epgMap[streamId]?.nextProgram ?: nextProgram

    fun resolvedGuidePrograms(epgMap: Map<String, ChannelEpgData>): List<EpgProgram> =
        epgMap[streamId]?.allPrograms?.takeIf { it.isNotEmpty() } ?: guidePrograms

    fun resolvedCatchUpPrograms(epgMap: Map<String, ChannelEpgData>): List<EpgProgram> =
        epgMap[streamId]?.catchUpPrograms?.takeIf { it.isNotEmpty() } ?: catchUpPrograms

    fun withEpg(epg: ChannelEpgData?): LiveChannel {
        if (epg == null) return this
        return copy(
            currentProgram = epg.currentProgram,
            nextProgram = epg.nextProgram,
            catchUpPrograms = epg.catchUpPrograms,
            guidePrograms = epg.allPrograms,
            hasCatchUp = hasCatchUp || epg.catchUpPrograms.any { it.hasArchive }
        )
    }
}

enum class MediaCategoryKind {
    LIVE,
    VOD,
    SERIES
}

@Immutable
data class MediaCategory(
    val id: String,
    val name: String,
    val kind: MediaCategoryKind,
    val accountId: String = "",
    val accountLabel: String = ""
)

@Immutable
data class VodMovie(
    val streamId: String,
    val name: String,
    val categoryId: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val rating: String? = null,
    val addedEpochSec: Long = 0L,
    val containerExtension: String = "mp4",
    val plot: String? = null,
    val genre: String? = null,
    val director: String? = null,
    val cast: String? = null,
    val duration: String? = null,
    val releaseDate: String? = null,
    val accountId: String = "",
    val accountLabel: String = "",
    val rawStreamId: String = ""
) {
    val providerStreamId: String
        get() = rawStreamId.ifBlank { streamId.substringAfter("::", streamId) }
}

@Immutable
data class VodSeries(
    val seriesId: String,
    val name: String,
    val categoryId: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val rating: String? = null,
    val lastModifiedEpochSec: Long = 0L,
    val plot: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val releaseDate: String? = null,
    val accountId: String = "",
    val accountLabel: String = "",
    val rawSeriesId: String = ""
) {
    val providerSeriesId: String
        get() = rawSeriesId.ifBlank { seriesId.substringAfter("::", seriesId) }
}

data class SeriesEpisode(
    val id: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val plot: String? = null,
    val imageUrl: String? = null,
    val durationSec: Long = 0L,
    val containerExtension: String = "mp4",
    val accountId: String = "",
    val rawId: String = ""
) {
    val providerEpisodeId: String
        get() = rawId.ifBlank { id.substringAfter("::", id) }
}

data class SeriesDetails(
    val series: VodSeries,
    val seasons: Map<Int, List<SeriesEpisode>>
)

enum class WatchHistoryKind {
    MOVIE,
    EPISODE,
    CATCHUP
}

@Immutable
data class WatchHistoryItem(
    val key: String,
    val kind: WatchHistoryKind,
    val mediaId: String,
    val seriesId: String? = null,
    val title: String,
    val subtitle: String? = null,
    val imageUrl: String? = null,
    val streamUrl: String,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val watched: Boolean = false
) {
    val progressFraction: Float
        get() {
            if (durationMs <= 0L || positionMs <= 0L) return 0f
            return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        }

    val remainingMinutes: Int?
        get() {
            if (durationMs <= 0L) return null
            val remainingSec = ((durationMs - positionMs).coerceAtLeast(0L)) / 1000.0
            return ceil(remainingSec / 60.0).toInt()
        }
}

sealed interface FullscreenPlaybackTarget {
    data class Live(
        val channel: LiveChannel,
        val channelList: List<LiveChannel>,
        val streamUrl: String,
        val isHls: Boolean
    ) : FullscreenPlaybackTarget

    data class CatchUp(
        val channel: LiveChannel,
        val program: EpgProgram,
        val streamUrl: String,
        val fallbackStreamUrl: String? = null,
        val resumePositionMs: Long = 0L
    ) : FullscreenPlaybackTarget

    data class Movie(
        val movie: VodMovie,
        val streamUrl: String,
        val resumePositionMs: Long = 0L
    ) : FullscreenPlaybackTarget

    data class Episode(
        val series: VodSeries,
        val episode: SeriesEpisode,
        val seasonEpisodes: List<SeriesEpisode>,
        val streamUrl: String,
        val resumePositionMs: Long = 0L
    ) : FullscreenPlaybackTarget

    data class Cast(
        val id: String,
        val title: String,
        val subtitle: String = "Cast Video",
        val streamUrl: String,
        val source: String = "Web Cast",
        val mimeType: String? = null,
        val resumePositionMs: Long = 0L,
        val isLocalFile: Boolean = false
    ) : FullscreenPlaybackTarget
}

enum class HomeNavSection(val label: String) {
    HOME("Home"),
    LIVE_TV("Live TV"),
    MOVIES("Movies"),
    SERIES("TV Shows"),
    SEARCH("Search"),
    APPS("Apps")
}

enum class StreamFormat(val label: String, val extension: String) {
    MPEG_TS("MPEG-TS (Fast Zap)", "ts"),
    HLS("HLS (Adaptive)", "m3u8")
}

enum class BufferProfile(
    val label: String,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val playbackBufferMs: Int,
    val rebufferMs: Int,
    val retryDelayMs: Long,
    val maxAutoRetries: Int
) {
    FAST_ZAP("Fast Zap (Low Latency)", 2_500, 15_000, 1_000, 2_000, 1_500L, 2),
    TRAVEL_HIGH("Travel Mode (High Buffer)", 15_000, 45_000, 3_500, 6_000, 2_500L, 5)
}

enum class AiCaptionModel(
    val label: String,
    val approxSizeMb: Int,
    val dirName: String,
    val sherpaModelType: String
) {
    KROKO_65M("Better (Kroko 65M · ~68 MB)", 68, "kroko_en_65m", "zipformer2"),
    ZIPFORMER_20M("Fast (Zipformer 20M · ~42 MB)", 42, "zipformer_en_20m", "")
}

enum class SmartAudioProfile(val label: String) {
    OFF("Off (Passthrough)"),
    SMART_TV_2_1("Smart 2.1 (5.1 Dialogue Boost)"),
    NIGHT_MODE("Night Mode (Hotel DRC)")
}

enum class CaptionTextColor(val label: String, val argb: Long) {
    WHITE("White", 0xFFFFFFFFL),
    YELLOW("Yellow", 0xFFFACC15L),
    CYAN("Cyan", 0xFF38BDF8L),
    GREEN("Green", 0xFF4ADE80L),
    AMBER("Amber", 0xFFFBBF24L),
    MAGENTA("Magenta", 0xFFF472B6L)
}

enum class CaptionBackgroundStyle(val label: String, val argb: Long, val useTextOutline: Boolean = false) {
    SEMI_BLACK("Dark Glass (78%)", 0xC7000000L),
    SOLID_BLACK("Solid Black", 0xFF000000L),
    LIGHT_BLACK("Subtle (45%)", 0x73000000L),
    NONE_OUTLINE("None (Text Outline)", 0x00000000L, useTextOutline = true),
    NAVY_GLASS("Deep Navy (80%)", 0xCC0B1324L)
}

enum class CaptionPosition(
    val label: String,
    val isTop: Boolean,
    val verticalOffsetDp: Int,
    val nativeBottomPaddingFraction: Float
) {
    BOTTOM("Bottom", isTop = false, verticalOffsetDp = 44, nativeBottomPaddingFraction = 0.06f),
    BOTTOM_HIGH("Bottom Raised (Above Ticker)", isTop = false, verticalOffsetDp = 96, nativeBottomPaddingFraction = 0.16f),
    TOP_LOWER("Upper Third", isTop = true, verticalOffsetDp = 96, nativeBottomPaddingFraction = 0.70f),
    TOP("Top", isTop = true, verticalOffsetDp = 36, nativeBottomPaddingFraction = 0.82f)
}

enum class CaptionTextSize(
    val label: String,
    val spSize: Int,
    val lineHeightSp: Int,
    val nativeFraction: Float
) {
    SMALL("Small", 15, 20, 0.044f),
    MEDIUM("Medium", 18, 24, 0.0533f),
    LARGE("Large", 22, 29, 0.066f),
    EXTRA_LARGE("Extra Large", 26, 34, 0.080f)
}

enum class HomeRowKind {
    CONTINUE_WATCHING,
    FAVORITES,
    LIVE_CATEGORY,
    NEWLY_ADDED_MOVIES,
    NEWLY_ADDED_SERIES,
    APPS
}

@Immutable
data class HomeRowConfig(
    val id: String,
    val title: String,
    val kind: HomeRowKind,
    val categoryId: String? = null,
    val itemCount: Int = 0,
    val isHidden: Boolean = false
)

enum class AppTintColor(
    val label: String,
    val accentArgb: Long,
    val backdropGlowArgb: Long,
    val onAccentArgb: Long
) {
    MAGENTA("Magenta", 0xFFE8389BL, 0xFF2E0F24L, 0xFFFFFFFFL),
    EMERALD("Emerald", 0xFF1CE783L, 0xFF102A22L, 0xFF0B0C0FL),
    ELECTRIC_BLUE("Electric Blue", 0xFF38BDF8L, 0xFF0F2233L, 0xFF0B0C0FL),
    VIOLET("Violet", 0xFFA855F7L, 0xFF211233L, 0xFFFFFFFFL),
    CORAL("Coral", 0xFFFF5C5CL, 0xFF331416L, 0xFFFFFFFFL),
    AMBER("Amber", 0xFFF59E0BL, 0xFF2E200BL, 0xFF0B0C0FL),
    WHITE("White", 0xFFF8FAFCL, 0xFF1B202BL, 0xFF0B0C0FL)
}

enum class SidebarBrandIcon(val label: String) {
    LETTER("Initial Letter"),
    LIVE_TV("Live TV"),
    TV("Television"),
    MOVIE("Movie"),
    THEATERS("Cinema"),
    PLAY("Play"),
    BOLT("Bolt"),
    STAR("Star"),
    FAVORITE("Heart"),
    ROCKET("Rocket"),
    FLIGHT("Travel"),
    HOME("Home"),
    SPORTS("Sports"),
    SATELLITE("Satellite"),
    DIAMOND("Diamond")
}

@Immutable
data class LauncherSettings(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val streamFormat: StreamFormat = StreamFormat.HLS,
    val catchUpFormat: StreamFormat = StreamFormat.MPEG_TS,
    val bufferProfile: BufferProfile = BufferProfile.FAST_ZAP,
    val aiCaptionModel: AiCaptionModel = AiCaptionModel.KROKO_65M,
    val preloadAiCaptionEngine: Boolean = false,
    val aiCcAlwaysListen: Boolean = true,
    val tintColor: AppTintColor = AppTintColor.MAGENTA,
    val sidebarName: String = "xtream",
    val sidebarIcon: SidebarBrandIcon = SidebarBrandIcon.LETTER,
    val previewDwellMs: Long = 700L,
    val mutePreview: Boolean = true,
    val demoMode: Boolean = false,
    val autoStartTailscale: Boolean = true,
    val bootToLastChannel: Boolean = false,
    val travelWifiPriority: List<String> = emptyList(),
    val rowOrder: List<String> = emptyList(),
    val hiddenRowIds: Set<String> = emptySet(),
    val favoriteChannelIds: Set<String> = emptySet(),
    val assistantBaseUrl: String = "https://api.openai.com/v1",
    val assistantApiKey: String = "",
    val assistantChatModel: String = "gpt-4o-mini",
    val assistantSttModel: String = "whisper-1",
    val assistantTtsModel: String = "tts-1",
    val assistantTtsVoice: String = "alloy",
    val assistantLocalModelUrl: String = LocalLlmPreset.LFM2_350M_Q4.url,
    val assistantVisionModel: String = "",
    val privateDnsHost: String = "",
    val swappinessProfile: SwappinessProfile = SwappinessProfile.DEFAULT,
    val buttonRemapEnabled: Boolean = false,
    val remapAlexaAction: RemapButtonAction = RemapButtonAction.VOICE_ASSISTANT,
    val remapLiveTvAction: RemapButtonAction = RemapButtonAction.LIVE_GUIDE,
    val remapApp1Action: RemapButtonAction = RemapButtonAction.NONE,
    val remapApp2Action: RemapButtonAction = RemapButtonAction.NONE,
    val remapApp3Action: RemapButtonAction = RemapButtonAction.NONE,
    val remapApp4Action: RemapButtonAction = RemapButtonAction.NONE,
    val assistantCustomPrompt: String = "",
    val trimAmazonAppsOnBoot: Boolean = false,
    val tailscaleRemoteAdb: Boolean = false,
    val tailscaleExitNode: String = "",
    val crunchTimeAlertsEnabled: Boolean = true,
    val commercialDetectionEnabled: Boolean = true,
    val autoSkipCommercials: Boolean = false,
    val autoMuteCommercials: Boolean = false,
    val otaGithubRepo: String = "kevingailey/xtream-tv-launcher",
    val otaGithubToken: String = "",
    val liveTimeshiftEnabled: Boolean = false,
    val assistantFeedbackLogging: Boolean = true,
    val assistantSmartRouting: Boolean = false,
    val smartAudioProfile: SmartAudioProfile = SmartAudioProfile.SMART_TV_2_1,
    val webSettingsPin: String = "",
    val captionTextColor: CaptionTextColor = CaptionTextColor.WHITE,
    val captionBackgroundStyle: CaptionBackgroundStyle = CaptionBackgroundStyle.SEMI_BLACK,
    val captionPosition: CaptionPosition = CaptionPosition.BOTTOM,
    val captionTextSize: CaptionTextSize = CaptionTextSize.MEDIUM
)

@Immutable
data class TvAppInfo(
    val packageName: String,
    val label: String,
    val isLeanback: Boolean
)

data class ConnectionTestResult(
    val success: Boolean,
    val normalizedUrl: String,
    val accountInfo: XtreamAccountInfo? = null,
    val liveChannelCount: Int = 0,
    val vodMovieCount: Int = 0,
    val seriesCount: Int = 0,
    val message: String
)

data class ChannelEpgData(
    val currentProgram: EpgProgram? = null,
    val nextProgram: EpgProgram? = null,
    val catchUpPrograms: List<EpgProgram> = emptyList(),
    val allPrograms: List<EpgProgram> = emptyList()
)

data class XtreamCatalogPayload(
    val accountInfo: XtreamAccountInfo,
    val liveCategories: List<MediaCategory>,
    val liveChannels: List<LiveChannel>,
    val vodCategories: List<MediaCategory>,
    val vodMovies: List<VodMovie>,
    val seriesCategories: List<MediaCategory>,
    val vodSeries: List<VodSeries>
)

enum class EmbeddedTailscaleStatus(val label: String) {
    STOPPED("Disconnected"),
    STARTING("Connecting"),
    NEEDS_LOGIN("Sign-In Required"),
    RUNNING("Connected"),
    ERROR("Error")
}

data class DiscoveredTailscaleServer(
    val url: String,
    val hostName: String,
    val dnsName: String = "",
    val version: String? = null
)

data class TailscaleExitNode(
    val id: String,
    val hostName: String,
    val dnsName: String = "",
    val ip: String = "",
    val os: String = "",
    val online: Boolean = false,
    val active: Boolean = false
)

data class TailscaleServicePeer(
    val kind: String,
    val name: String,
    val url: String,
    val hostName: String,
    val dnsName: String = "",
    val version: String? = null
)

data class TailscaleTvPeer(
    val id: String,
    val hostName: String,
    val dnsName: String = "",
    val ip: String = "",
    val online: Boolean = false,
    val webUrl: String = ""
)

data class TaildropWaitingFile(
    val name: String,
    val sizeBytes: Long = 0L
)

data class EmbeddedTailscaleState(
    val status: EmbeddedTailscaleStatus = EmbeddedTailscaleStatus.STOPPED,
    val authUrl: String = "",
    val selfIp: String = "",
    val selfDnsName: String = "",
    val tailnetName: String = "",
    val tailnetWebUrl: String = "",
    val forwardProxyAddr: String = "",
    val remoteAdbEnabled: Boolean = false,
    val remoteAdbAddress: String = "",
    val exitNodes: List<TailscaleExitNode> = emptyList(),
    val activeExitNodeId: String = "",
    val discoveredServices: List<TailscaleServicePeer> = emptyList(),
    val tvPeers: List<TailscaleTvPeer> = emptyList(),
    val waitingTaildropFiles: List<TaildropWaitingFile> = emptyList(),
    val isScanningServices: Boolean = false,
    val errorMessage: String? = null,
    val discoveredPeers: List<DiscoveredTailscaleServer> = emptyList(),
    val isScanningPeers: Boolean = false,
    val hasSavedState: Boolean = false
) {
    val isConnected: Boolean
        get() = status == EmbeddedTailscaleStatus.RUNNING
}

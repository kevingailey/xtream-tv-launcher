package com.xtreamtv.launcher.ui.coordinators

import android.app.Application
import android.content.Context
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.web.BounceStatusSnapshot
import com.xtreamtv.launcher.data.web.WebChannelSummary
import com.xtreamtv.launcher.ui.LauncherUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns quick-switch living-room features: Commercial Bounce (2-Game Flip), Speed-Dial logo strip,
 * and direct `123` channel-number tuning.
 */
class ChannelQuickSwitchCoordinator(
    app: Application,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<LauncherUiState>,
    private val onPlayChannel: (LiveChannel) -> Unit,
    private val onCloseTransientOverlays: () -> Unit,
    private val onBanner: (String) -> Unit
) {
    private val speedDialPrefs = app.getSharedPreferences("xtream_speed_dial_prefs", Context.MODE_PRIVATE)
    private var bounceReturnReminderJob: Job? = null

    fun cancelReminders() {
        bounceReturnReminderJob?.cancel()
        bounceReturnReminderJob = null
    }

    fun currentBounceStatus(): BounceStatusSnapshot {
        val st = uiState.value
        val curId = (st.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel?.streamId.orEmpty()
        return BounceStatusSnapshot(
            channelAId = st.bounceChannelAId,
            channelAName = st.bounceChannelAName,
            channelBId = st.bounceChannelBId,
            channelBName = st.bounceChannelBName,
            autoFlipEnabled = st.bounceAutoFlipEnabled,
            activeChannelId = curId,
            inCommercial = st.inCommercialBreak
        )
    }

    fun handleBounceAction(
        action: String,
        channelAId: String?,
        channelBId: String?,
        slot: String?,
        autoFlip: Boolean?
    ): Pair<Boolean, String> {
        return when (action) {
            "set" -> {
                setBouncePair(channelAId, channelBId, autoFlip)
                true to "Updated 2-Game Flip pair"
            }
            "pin" -> pinCurrentAsBounceChannel(slot ?: "auto")
            "flip" -> flipBounceChannel()
            "auto" -> {
                val enabled = autoFlip ?: !uiState.value.bounceAutoFlipEnabled
                uiState.update { it.copy(bounceAutoFlipEnabled = enabled) }
                true to if (enabled) "Auto-flip on ads enabled" else "Auto-flip on ads disabled"
            }
            "clear" -> {
                clearBouncePair()
                true to "Cleared 2-Game Flip pair"
            }
            else -> false to "Unknown bounce action '$action'"
        }
    }

    fun setBouncePair(channelAId: String?, channelBId: String?, autoFlip: Boolean? = null): BounceStatusSnapshot {
        val st = uiState.value
        val curLive = (st.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
        val aId = channelAId?.trim() ?: st.bounceChannelAId.ifBlank { curLive?.streamId.orEmpty() }
        val bId = channelBId?.trim() ?: st.bounceChannelBId
        val aName = if (aId.isBlank()) "" else st.liveChannels.firstOrNull { it.streamId == aId }?.name ?: st.bounceChannelAName
        val bName = if (bId.isBlank()) "" else st.liveChannels.firstOrNull { it.streamId == bId }?.name ?: st.bounceChannelBName
        uiState.update {
            it.copy(
                bounceChannelAId = aId,
                bounceChannelAName = aName,
                bounceChannelBId = bId,
                bounceChannelBName = bName,
                bounceAutoFlipEnabled = autoFlip ?: it.bounceAutoFlipEnabled
            )
        }
        return currentBounceStatus()
    }

    fun pinCurrentAsBounceChannel(slot: String = "auto"): Pair<Boolean, String> {
        val st = uiState.value
        val cur = (st.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
            ?: return false to "Tune a live channel first."
        val mode = slot.trim().lowercase()
        val chosen = when (mode) {
            "a" -> "a"
            "b" -> "b"
            else -> if (st.bounceChannelAId.isBlank() || st.bounceChannelAId == cur.streamId) "a" else "b"
        }
        return if (chosen == "a") {
            uiState.update {
                it.copy(
                    bounceChannelAId = cur.streamId,
                    bounceChannelAName = cur.name,
                    bounceChannelBId = if (it.bounceChannelBId == cur.streamId) "" else it.bounceChannelBId,
                    bounceChannelBName = if (it.bounceChannelBId == cur.streamId) "" else it.bounceChannelBName
                )
            }
            val msg = "Set Flip A: ${cur.name}"
            onBanner(msg)
            true to msg
        } else {
            uiState.update {
                it.copy(
                    bounceChannelBId = cur.streamId,
                    bounceChannelBName = cur.name,
                    bounceChannelAId = if (it.bounceChannelAId == cur.streamId) "" else it.bounceChannelAId,
                    bounceChannelAName = if (it.bounceChannelAId == cur.streamId) "" else it.bounceChannelAName
                )
            }
            val msg = "Set Flip B: ${cur.name}"
            onBanner(msg)
            true to msg
        }
    }

    fun flipBounceChannel(): Pair<Boolean, String> {
        val st = uiState.value
        if (st.bounceChannelAId.isBlank() || st.bounceChannelBId.isBlank()) {
            return false to "Set both Channel A and Channel B first."
        }
        val curId = (st.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel?.streamId.orEmpty()
        val targetId = if (curId == st.bounceChannelAId) st.bounceChannelBId else st.bounceChannelAId
        val targetCh = st.liveChannels.firstOrNull { it.streamId == targetId }
            ?: return false to "Paired channel not found in catalog."
        val flippingFromAInAd = curId == st.bounceChannelAId && st.inCommercialBreak
        scope.launch { onPlayChannel(targetCh) }
        if (flippingFromAInAd) {
            scheduleBounceReturnReminder(st.bounceChannelAName)
        } else {
            cancelReminders()
        }
        val msg = "⇄ Flipped to ${targetCh.name}"
        onBanner(msg)
        return true to msg
    }

    fun clearBouncePair() {
        cancelReminders()
        uiState.update {
            it.copy(
                bounceChannelAId = "",
                bounceChannelAName = "",
                bounceChannelBId = "",
                bounceChannelBName = "",
                bounceAutoFlipEnabled = false
            )
        }
    }

    internal fun scheduleBounceReturnReminder(channelAName: String) {
        bounceReturnReminderJob?.cancel()
        if (channelAName.isBlank()) return
        bounceReturnReminderJob = scope.launch {
            delay(150_000L)
            onBanner("Ad break on $channelAName likely ending — ⇄ Flip back when ready")
        }
    }

    fun getSpeedDialChannels(): List<WebChannelSummary> {
        val st = uiState.value
        if (st.liveChannels.isEmpty()) return emptyList()
        val savedIds = speedDialPrefs.getString("stream_ids", "")
            .orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val byId = st.liveChannels.associateBy { it.streamId }
        val resolved = if (savedIds.isNotEmpty()) {
            savedIds.mapNotNull { byId[it] }
        } else {
            val favs = st.liveChannels.filter { it.streamId in st.settings.favoriteChannelIds }
            (if (favs.isNotEmpty()) favs else st.liveChannels).take(8)
        }
        val catNames = st.liveCategories.associate { it.id to it.name }
        return resolved.take(8).map { ch ->
            val curProg = ch.resolvedCurrentProgram(st.epgByStreamId)
            WebChannelSummary(
                streamId = ch.streamId,
                number = ch.number,
                name = ch.name,
                categoryId = ch.categoryId,
                categoryName = catNames[ch.categoryId].orEmpty(),
                hasCatchUp = ch.hasCatchUp,
                isFavorite = ch.streamId in st.settings.favoriteChannelIds,
                currentProgramTitle = curProg?.title.orEmpty(),
                remainingMinutes = curProg?.remainingMinutes(),
                hasLogo = !ch.logoUrl.isNullOrBlank()
            )
        }
    }

    fun setSpeedDialIds(streamIds: List<String>): List<WebChannelSummary> {
        val validSet = uiState.value.liveChannels.map { it.streamId }.toSet()
        val clean = streamIds.map { it.trim() }
            .filter { it.isNotEmpty() && (validSet.isEmpty() || it in validSet) }
            .distinct()
            .take(8)
        speedDialPrefs.edit().putString("stream_ids", clean.joinToString(",")).apply()
        return getSpeedDialChannels()
    }

    fun tuneLiveChannelByNumber(rawNumber: String): Pair<Boolean, String> {
        val clean = rawNumber.trim()
        if (clean.isEmpty()) return false to "Enter a channel number"
        val numeric = clean.toIntOrNull()
        val channels = uiState.value.liveChannels
        val match = channels.firstOrNull { it.number.trim() == clean }
            ?: (if (numeric != null) channels.firstOrNull { it.number.trim().toIntOrNull() == numeric } else null)
            ?: return false to "No channel #$clean"
        scope.launch {
            onCloseTransientOverlays()
            onPlayChannel(match)
        }
        return true to "Tuned #${match.number} ${match.name}"
    }
}

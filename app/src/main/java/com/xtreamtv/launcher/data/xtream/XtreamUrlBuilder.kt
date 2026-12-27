package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.model.StreamFormat
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64

object XtreamUrlBuilder {

    private val rawStartRegex = Regex("""^(\d{4}-\d{2}-\d{2})[ T](\d{2}):(\d{2})(?::\d{2})?.*$""")
    private val timeshiftFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm")
    private val base64CharsRegex = Regex("""^[A-Za-z0-9+/]+={0,2}$""")

    fun normalizeServerUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    fun apiUrl(
        serverUrl: String,
        username: String,
        password: String,
        action: String? = null,
        extraParams: Map<String, String> = emptyMap()
    ): String {
        val base = normalizeServerUrl(serverUrl)
        val params = buildList {
            add("username=${encodeQuery(username)}")
            add("password=${encodeQuery(password)}")
            if (!action.isNullOrBlank()) {
                add("action=${encodeQuery(action)}")
            }
            extraParams.forEach { (key, value) ->
                add("${encodeQuery(key)}=${encodeQuery(value)}")
            }
        }
        return "$base/player_api.php?${params.joinToString("&")}"
    }

    fun liveUrl(
        serverUrl: String,
        username: String,
        password: String,
        streamId: String,
        format: StreamFormat
    ): String {
        val base = normalizeServerUrl(serverUrl)
        val user = encodePathSegment(username)
        val pass = encodePathSegment(password)
        val id = encodePathSegment(streamId)
        return "$base/live/$user/$pass/$id.${format.extension}"
    }

    fun catchUpUrl(
        serverUrl: String,
        username: String,
        password: String,
        streamId: String,
        startRaw: String?,
        startTimeMs: Long,
        durationMinutes: Int,
        serverTimezone: String? = null,
        extension: String = "ts"
    ): String {
        val base = normalizeServerUrl(serverUrl)
        val user = encodePathSegment(username)
        val pass = encodePathSegment(password)
        val id = encodePathSegment(streamId)
        val ext = extension.trim().trimStart('.').ifBlank { "ts" }
        val clampedDuration = durationMinutes.coerceAtLeast(15)
        val formattedStart = formatCatchUpStart(startRaw, startTimeMs, serverTimezone)
        return "$base/timeshift/$user/$pass/$clampedDuration/$formattedStart/$id.$ext"
    }

    fun formatCatchUpStart(
        startRaw: String?,
        startTimeMs: Long,
        serverTimezone: String? = null
    ): String {
        val raw = startRaw?.trim().orEmpty()
        val match = rawStartRegex.matchEntire(raw)
        if (match != null) {
            return "${match.groupValues[1]}:${match.groupValues[2]}-${match.groupValues[3]}"
        }
        val zone = runCatching {
            if (!serverTimezone.isNullOrBlank()) ZoneId.of(serverTimezone.trim()) else ZoneId.of("UTC")
        }.getOrDefault(ZoneId.of("UTC"))
        return Instant.ofEpochMilli(startTimeMs)
            .atZone(zone)
            .format(timeshiftFormatter)
    }

    fun movieUrl(
        serverUrl: String,
        username: String,
        password: String,
        streamId: String,
        extension: String?
    ): String {
        val base = normalizeServerUrl(serverUrl)
        val user = encodePathSegment(username)
        val pass = encodePathSegment(password)
        val id = encodePathSegment(streamId)
        val ext = extension?.trim()?.trimStart('.')?.ifBlank { "mp4" } ?: "mp4"
        return "$base/movie/$user/$pass/$id.$ext"
    }

    fun seriesEpisodeUrl(
        serverUrl: String,
        username: String,
        password: String,
        episodeId: String,
        extension: String?
    ): String {
        val base = normalizeServerUrl(serverUrl)
        val user = encodePathSegment(username)
        val pass = encodePathSegment(password)
        val id = encodePathSegment(episodeId)
        val ext = extension?.trim()?.trimStart('.')?.ifBlank { "mp4" } ?: "mp4"
        return "$base/series/$user/$pass/$id.$ext"
    }

    fun decodeXtreamText(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        if (trimmed.contains(' ')) return trimmed
        if (trimmed.length < 4 || trimmed.length % 4 != 0 || !base64CharsRegex.matches(trimmed)) {
            return trimmed
        }
        return runCatching {
            val decodedBytes = Base64.getDecoder().decode(trimmed)
            val decoded = String(decodedBytes, StandardCharsets.UTF_8)
            val looksReadable = decoded.isNotBlank() &&
                decoded.none { it == '\uFFFD' || (it.code < 0x20 && it != '\n' && it != '\r' && it != '\t') }
            if (looksReadable) decoded.trim() else trimmed
        }.getOrDefault(trimmed)
    }

    private fun encodeQuery(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun encodePathSegment(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}

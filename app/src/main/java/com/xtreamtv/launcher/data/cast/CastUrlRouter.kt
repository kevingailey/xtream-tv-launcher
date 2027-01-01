package com.xtreamtv.launcher.data.cast

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

sealed interface CastRouteDecision {
    data class PlayInPlayer(
        val url: String,
        val title: String,
        val mimeType: String?
    ) : CastRouteDecision

    data class HandoffToApp(
        val url: String,
        val appName: String,
        val packageCandidates: List<String>
    ) : CastRouteDecision

    data class Rejected(val reason: String) : CastRouteDecision
}

object CastUrlRouter {

    private val unsafeChars = listOf(";", "|", "`", "$(")

    private data class HostRule(
        val appName: String,
        val packages: List<String>,
        val matcher: (host: String, path: String) -> Boolean
    )

    private val hostRules = listOf(
        HostRule(
            appName = "YouTube",
            packages = listOf(
                "com.liskovsoft.smarttubetv.beta",
                "com.google.android.youtube.tv",
                "com.amazon.firetv.youtube"
            )
        ) { host, _ ->
            host == "youtube.com" || host == "youtu.be" || host == "music.youtube.com" ||
                host.endsWith(".youtube.com")
        },
        HostRule(
            appName = "Netflix",
            packages = listOf("com.netflix.ninja")
        ) { host, _ ->
            host == "netflix.com" || host.endsWith(".netflix.com")
        },
        HostRule(
            appName = "Prime Video",
            packages = listOf(
                "com.amazon.firebat",
                "com.amazon.avod",
                "com.amazon.amazonvideo.livingroom"
            )
        ) { host, path ->
            host == "primevideo.com" || host.endsWith(".primevideo.com") ||
                host == "watch.amazon.com" ||
                ((host == "amazon.com" || host.endsWith(".amazon.com")) &&
                    (path.contains("/gp/video") || path.contains("/dp/") || path.contains("/detail")))
        },
        HostRule(
            appName = "Disney+",
            packages = listOf("com.disney.disneyplus")
        ) { host, _ ->
            host == "disneyplus.com" || host.endsWith(".disneyplus.com")
        },
        HostRule(
            appName = "HBO Max",
            packages = listOf("com.wbd.stream", "com.hbo.max", "com.hbo.hbonow")
        ) { host, _ ->
            host == "max.com" || host.endsWith(".max.com") ||
                host == "hbomax.com" || host.endsWith(".hbomax.com")
        },
        HostRule(
            appName = "Hulu",
            packages = listOf("com.hulu.plus")
        ) { host, _ ->
            host == "hulu.com" || host.endsWith(".hulu.com")
        },
        HostRule(
            appName = "Paramount+",
            packages = listOf("com.cbs.ott", "com.cbs.app")
        ) { host, _ ->
            host == "paramountplus.com" || host.endsWith(".paramountplus.com")
        },
        HostRule(
            appName = "ESPN",
            packages = listOf("com.espn.gtv")
        ) { host, path ->
            host == "plus.espn.com" ||
                ((host == "espn.com" || host.endsWith(".espn.com")) && path.contains("/watch"))
        },
        HostRule(
            appName = "Apple TV",
            packages = listOf("com.apple.atve.amazon.appletv")
        ) { host, _ ->
            host == "tv.apple.com"
        },
        HostRule(
            appName = "Plex",
            packages = listOf("com.plexapp.android")
        ) { host, _ ->
            host == "app.plex.tv"
        }
    )

    fun route(
        rawUrl: String,
        titleOverride: String = "",
        forcePlayer: Boolean = false
    ): CastRouteDecision {
        val url = rawUrl.trim()
        if (url.isBlank()) {
            return CastRouteDecision.Rejected("URL is empty")
        }
        if (url.any { it.code < 0x20 || it.code == 0x7F }) {
            return CastRouteDecision.Rejected("URL contains control characters")
        }
        if (unsafeChars.any { url.contains(it) }) {
            return CastRouteDecision.Rejected("URL contains unsupported characters")
        }
        val uri = runCatching { URI(url) }.getOrNull()
            ?: return CastRouteDecision.Rejected("Invalid URL format")
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "http" && scheme != "https") {
            return CastRouteDecision.Rejected("Only http:// and https:// URLs are supported")
        }
        val rawHost = uri.host?.lowercase(Locale.US)?.trim().orEmpty()
        if (rawHost.isBlank()) {
            return CastRouteDecision.Rejected("URL is missing a hostname")
        }
        val normHost = normalizeHost(rawHost)
        val pathLower = uri.rawPath.orEmpty().lowercase(Locale.US)

        if (!forcePlayer) {
            val matched = hostRules.firstOrNull { rule ->
                rule.matcher(rawHost, pathLower) || rule.matcher(normHost, pathLower)
            }
            if (matched != null) {
                return CastRouteDecision.HandoffToApp(
                    url = url,
                    appName = matched.appName,
                    packageCandidates = matched.packages
                )
            }
        }

        val mime = guessMimeType(pathLower)
        val title = titleOverride.trim().ifBlank { deriveTitle(uri, rawHost) }
        return CastRouteDecision.PlayInPlayer(
            url = url,
            title = title,
            mimeType = mime
        )
    }

    fun guessMimeType(rawPathOrUrl: String): String? {
        val clean = rawPathOrUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return when {
            clean.endsWith(".m3u8") -> "application/x-mpegURL"
            clean.endsWith(".mpd") -> "application/dash+xml"
            clean.endsWith(".mp4") || clean.endsWith(".m4v") -> "video/mp4"
            clean.endsWith(".mkv") -> "video/x-matroska"
            clean.endsWith(".webm") -> "video/webm"
            clean.endsWith(".mov") -> "video/quicktime"
            clean.endsWith(".ts") -> "video/mp2t"
            else -> null
        }
    }

    private fun normalizeHost(host: String): String {
        var h = host
        for (prefix in listOf("www.", "m.", "play.", "watch.")) {
            if (h.startsWith(prefix) && h.length > prefix.length) {
                h = h.substring(prefix.length)
                break
            }
        }
        return h
    }

    private fun deriveTitle(uri: URI, host: String): String {
        val lastSeg = uri.rawPath.orEmpty().trimEnd('/').substringAfterLast('/')
        if (lastSeg.isNotBlank() && lastSeg.length <= 80) {
            val decoded = runCatching { URLDecoder.decode(lastSeg, "UTF-8") }.getOrDefault(lastSeg)
            val withoutExt = decoded.substringBeforeLast('.').ifBlank { decoded }
                .replace('_', ' ')
                .replace('-', ' ')
                .trim()
            if (withoutExt.length >= 2) {
                return withoutExt.take(64)
            }
        }
        return "Cast from ${normalizeHost(host)}"
    }
}

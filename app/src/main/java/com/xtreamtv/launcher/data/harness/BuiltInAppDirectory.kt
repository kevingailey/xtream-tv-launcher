package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.model.TvAppInfo
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object BuiltInAppDirectory {

    val SPECS: List<AppDeepLinkSpec> = listOf(
        AppDeepLinkSpec(
            appName = "HBO Max",
            aliases = listOf("max", "hbo", "hbo max", "hbomax"),
            packageCandidates = listOf("com.wbd.stream", "com.hbo.hbonow", "com.hbo.max"),
            defaultUri = "https://play.max.com/",
            contentUriTemplate = "https://play.max.com/video/watch/{id}",
            searchUriTemplate = "https://play.max.com/search?q={query}"
        ),
        AppDeepLinkSpec(
            appName = "Prime Video",
            aliases = listOf("prime", "prime video", "amazon prime", "amazon prime video", "avod"),
            packageCandidates = listOf("com.amazon.firebat", "com.amazon.avod", "com.amazon.amazonvideo.livingroom"),
            defaultUri = "https://watch.amazon.com/",
            contentUriTemplate = "https://watch.amazon.com/detail?gti={id}",
            searchUriTemplate = "https://watch.amazon.com/search?phrase={query}"
        ),
        AppDeepLinkSpec(
            appName = "Paramount+",
            aliases = listOf("paramount", "paramount+", "paramount plus", "cbs"),
            packageCandidates = listOf("com.cbs.ott", "com.cbs.app", "com.cbs.ca"),
            defaultUri = "https://www.paramountplus.com/live-tv/",
            contentUriTemplate = "https://www.paramountplus.com/shows/{id}",
            searchUriTemplate = "https://www.paramountplus.com/search/?q={query}"
        ),
        AppDeepLinkSpec(
            appName = "MLB",
            aliases = listOf("mlb", "mlb.tv", "mlb tv", "baseball"),
            packageCandidates = listOf("com.bamnetworks.mobile.android.gameday.atbat"),
            defaultUri = "mlb://scores",
            contentUriTemplate = "https://www.mlb.com/tv/g{id}",
            searchUriTemplate = "https://www.mlb.com/search?q={query}"
        ),
        AppDeepLinkSpec(
            appName = "Disney+",
            aliases = listOf("disney", "disney+", "disney plus"),
            packageCandidates = listOf("com.disney.disneyplus"),
            defaultUri = "https://www.disneyplus.com/home",
            contentUriTemplate = "https://www.disneyplus.com/video/{id}",
            searchUriTemplate = "https://www.disneyplus.com/search?q={query}"
        ),
        AppDeepLinkSpec(
            appName = "Netflix",
            aliases = listOf("netflix"),
            packageCandidates = listOf("com.netflix.ninja"),
            defaultUri = "https://www.netflix.com/browse",
            contentUriTemplate = "https://www.netflix.com/watch/{id}",
            searchUriTemplate = "https://www.netflix.com/search?q={query}"
        ),
        AppDeepLinkSpec(
            appName = "Channels DVR",
            aliases = listOf("channels", "channels dvr", "getchannels"),
            packageCandidates = listOf(
                "com.getchannels.dvr.app",
                "com.getchannels.dvr.app.beta",
                "com.getchannels.app",
                "com.getchannels.app.beta"
            ),
            defaultUri = "channels://",
            contentUriTemplate = "channels://watch/channel/{channel}"
        ),
        AppDeepLinkSpec(
            appName = "Hulu",
            aliases = listOf("hulu"),
            packageCandidates = listOf("com.hulu.plus"),
            defaultUri = "https://www.hulu.com/",
            contentUriTemplate = "https://www.hulu.com/watch/{id}",
            searchUriTemplate = "https://www.hulu.com/search?q={query}"
        ),
        AppDeepLinkSpec(
            appName = "ESPN",
            aliases = listOf("espn", "sportscenter"),
            packageCandidates = listOf("com.espn.gtv"),
            defaultUri = "sportscenter://x-callback-url/showWatchStream",
            searchUriTemplate = "https://www.espn.com/search/_/q/{query}"
        ),
        AppDeepLinkSpec(
            appName = "Plex",
            aliases = listOf("plex"),
            packageCandidates = listOf("com.plexapp.android"),
            defaultUri = "plex://",
            searchUriTemplate = "plex://search?query={query}"
        ),
        AppDeepLinkSpec(
            appName = "YouTube",
            aliases = listOf("youtube", "yt", "smarttube"),
            packageCandidates = listOf(
                "com.google.android.youtube.tv",
                "com.amazon.firetv.youtube",
                "com.liskovsoft.smarttubetv.beta"
            ),
            defaultUri = "https://www.youtube.com/",
            searchUriTemplate = "https://www.youtube.com/results?search_query={query}"
        )
    )

    private val uriSchemeRegex = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://.+$""")
    private val packageRegex = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$""")
    private val placeholderRegex = Regex("""\{([a-zA-Z0-9_]+)\}""")

    fun defaultShortcuts(): List<DeepLinkShortcut> = listOf(
        DeepLinkShortcut(
            id = "builtin_max_watch",
            name = "HBO Max Watch",
            description = "Open an HBO Max / Max title by ID",
            uriTemplate = "https://play.max.com/video/watch/{id}",
            packageName = "com.wbd.stream",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_prime_search",
            name = "Prime Video Search",
            description = "Search Amazon Prime Video",
            uriTemplate = "https://watch.amazon.com/search?phrase={query}",
            packageName = "com.amazon.firebat",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_paramount_live",
            name = "Paramount+ Live TV",
            description = "Open Paramount+ live TV stream",
            uriTemplate = "https://www.paramountplus.com/live-tv/",
            packageName = "com.cbs.ott",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_mlb_game",
            name = "MLB.tv Game",
            description = "Open an MLB.tv game stream by gamePk ID",
            uriTemplate = "https://www.mlb.com/tv/g{id}",
            packageName = "com.bamnetworks.mobile.android.gameday.atbat",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_disney_video",
            name = "Disney+ Video",
            description = "Open a Disney+ movie or episode by ID",
            uriTemplate = "https://www.disneyplus.com/video/{id}",
            packageName = "com.disney.disneyplus",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_netflix_watch",
            name = "Netflix Watch",
            description = "Play a Netflix title by numeric ID",
            uriTemplate = "https://www.netflix.com/watch/{id}",
            packageName = "com.netflix.ninja",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_netflix_search",
            name = "Netflix Search",
            description = "Search Netflix for a title",
            uriTemplate = "https://www.netflix.com/search?q={query}",
            packageName = "com.netflix.ninja",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_channels_dvr",
            name = "Channels DVR Channel",
            description = "Tune a live channel inside Channels DVR",
            uriTemplate = "channels://watch/channel/{channel}",
            packageName = "com.getchannels.dvr.app",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_hulu_watch",
            name = "Hulu Watch",
            description = "Open a Hulu video by ID",
            uriTemplate = "https://www.hulu.com/watch/{id}",
            packageName = "com.hulu.plus",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_espn_live",
            name = "ESPN Live Stream",
            description = "Jump straight into ESPN live Watch stream",
            uriTemplate = "sportscenter://x-callback-url/showWatchStream",
            packageName = "com.espn.gtv",
            builtIn = true
        ),
        DeepLinkShortcut(
            id = "builtin_plex_home",
            name = "Plex Home",
            description = "Launch Plex TV app via deep link",
            uriTemplate = "plex://",
            packageName = "com.plexapp.android",
            builtIn = true
        )
    )

    fun matchInstalledApp(query: String, installed: List<TvAppInfo>): TvAppInfo? {
        val q = query.trim().lowercase()
        if (q.isBlank() || installed.isEmpty()) return null

        // 1. Exact package name
        installed.firstOrNull { it.packageName.equals(q, ignoreCase = true) }?.let { return it }
        // 2. Exact label
        installed.firstOrNull { it.label.equals(q, ignoreCase = true) }?.let { return it }
        // 3. Built-in alias spec match against installed packages
        val spec = SPECS.firstOrNull { s ->
            s.appName.equals(q, ignoreCase = true) || s.aliases.any { it.equals(q, ignoreCase = true) }
        }
        if (spec != null) {
            for (pkg in spec.packageCandidates) {
                installed.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }?.let { return it }
            }
        }
        // 4. Label prefix / substring match
        installed.firstOrNull { it.label.lowercase().startsWith(q) }?.let { return it }
        installed.firstOrNull { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }?.let { return it }
        return null
    }

    fun resolvePackageForAppName(appQuery: String, installed: List<TvAppInfo>): String? {
        val q = appQuery.trim()
        if (q.isBlank()) return null
        if (isValidPackageName(q)) return q
        matchInstalledApp(q, installed)?.let { return it.packageName }
        val lower = q.lowercase()
        val spec = SPECS.firstOrNull { s ->
            s.appName.equals(lower, ignoreCase = true) || s.aliases.any { it.equals(lower, ignoreCase = true) }
        }
        return spec?.packageCandidates?.firstOrNull()
    }

    fun validateDeepLinkUri(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.any { it.code < 0x20 || it.code == 0x7F }) return null
        if (trimmed.contains(';') || trimmed.contains('|') || trimmed.contains('`') || trimmed.contains("$(")) {
            return null
        }
        if (!uriSchemeRegex.matches(trimmed)) return null
        return trimmed
    }

    fun isValidPackageName(raw: String): Boolean = packageRegex.matches(raw.trim())

    fun renderUriTemplate(template: String, params: Map<String, String>): Result<String> {
        val cleanTemplate = template.trim()
        if (cleanTemplate.isBlank()) {
            return Result.failure(IllegalArgumentException("Shortcut URI template is blank"))
        }
        val singleParam = if (params.size == 1) params.values.firstOrNull() else params["value"] ?: params["param"]
        val queryIndex = cleanTemplate.indexOf('?')
        val missing = mutableListOf<String>()

        val rendered = placeholderRegex.replace(cleanTemplate) { match ->
            val key = match.groupValues[1]
            val rawVal = params[key]
                ?: params.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
                ?: singleParam
            if (rawVal.isNullOrBlank()) {
                missing.add(key)
                match.value
            } else if (queryIndex in 0 until match.range.first) {
                URLEncoder.encode(rawVal.trim(), StandardCharsets.UTF_8.name())
            } else {
                rawVal.trim()
            }
        }

        if (missing.isNotEmpty()) {
            return Result.failure(
                IllegalArgumentException("Missing parameter(s): ${missing.joinToString(", ")}")
            )
        }
        val validated = validateDeepLinkUri(rendered)
            ?: return Result.failure(IllegalArgumentException("Resolved URI is invalid or unsafe: '$rendered'"))
        return Result.success(validated)
    }

    fun resolveAppActionUri(
        appQuery: String,
        contentQuery: String,
        mode: String,
        installed: List<TvAppInfo> = emptyList()
    ): Result<Pair<String, String>> {
        val cleanApp = appQuery.trim()
        if (cleanApp.isBlank()) {
            return Result.failure(IllegalArgumentException("App name is required"))
        }
        val lower = cleanApp.lowercase()
        val spec = SPECS.firstOrNull { s ->
            s.appName.equals(lower, ignoreCase = true) || s.aliases.any { it.equals(lower, ignoreCase = true) }
        }
        val resolvedPkg = resolvePackageForAppName(cleanApp, installed).orEmpty()
        val cleanMode = mode.trim().lowercase().ifBlank {
            if (contentQuery.isNotBlank()) "search" else "open"
        }
        val cleanContent = contentQuery.trim()
        return when (cleanMode) {
            "open" -> Result.success("" to resolvedPkg)
            "live" -> {
                val uri = spec?.defaultUri.orEmpty()
                Result.success(uri to resolvedPkg)
            }
            "search" -> {
                if (spec == null) {
                    return Result.failure(IllegalArgumentException("No built-in search deep link for '$cleanApp'"))
                }
                if (spec.appName == "Channels DVR" && cleanContent.all { it.isDigit() || it == '.' } && cleanContent.isNotBlank()) {
                    return renderUriTemplate(spec.contentUriTemplate, mapOf("channel" to cleanContent))
                        .map { it to resolvedPkg }
                }
                if (cleanContent.isBlank() || spec.searchUriTemplate.isBlank()) {
                    return Result.success(spec.defaultUri to resolvedPkg)
                }
                renderUriTemplate(spec.searchUriTemplate, mapOf("query" to cleanContent))
                    .map { it to resolvedPkg }
            }
            else -> Result.failure(IllegalArgumentException("Unsupported mode '$mode' (use search, open, or live)"))
        }
    }
}

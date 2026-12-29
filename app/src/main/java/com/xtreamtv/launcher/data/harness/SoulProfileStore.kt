package com.xtreamtv.launcher.data.harness

import java.io.File

data class SoulProfile(
    val rawMarkdown: String = "",
    val vibe: String = "",
    val favoriteTeams: List<String> = emptyList(),
    val favoriteLeagues: List<String> = emptyList(),
    val preferredChannels: List<String> = emptyList(),
    val viewingTaste: List<String> = emptyList(),
    val dislikes: List<String> = emptyList(),
    val spoilerNotes: List<String> = emptyList(),
    val curatorGuidance: List<String> = emptyList(),
    val notes: List<String> = emptyList()
) {
    val isEmpty: Boolean
        get() = vibe.isBlank() &&
            favoriteTeams.isEmpty() &&
            favoriteLeagues.isEmpty() &&
            preferredChannels.isEmpty() &&
            viewingTaste.isEmpty() &&
            dislikes.isEmpty() &&
            spoilerNotes.isEmpty() &&
            notes.isEmpty()

    fun curatorGuidanceText(maxChars: Int = 400): String {
        if (curatorGuidance.isEmpty()) return ""
        val joined = curatorGuidance.joinToString(" ").trim()
        return if (joined.length <= maxChars) joined else joined.take(maxChars - 1).trimEnd() + "…"
    }

    fun matchesTeam(game: LiveSportsGame): Boolean {
        if (favoriteTeams.isEmpty()) return false
        val hay = "${game.name} ${game.shortName} ${game.awayTeam} ${game.homeTeam} ${game.awayAbbrev} ${game.homeAbbrev}".lowercase()
        return favoriteTeams.any { team ->
            val t = team.trim().lowercase()
            if (t.isBlank()) return@any false
            if (hay.contains(t)) return@any true
            val mascot = t.substringAfterLast(' ')
            mascot.length >= 4 && hay.contains(mascot)
        }
    }

    fun matchesLeague(league: String): Boolean {
        if (favoriteLeagues.isEmpty() || league.isBlank()) return false
        return favoriteLeagues.any { it.equals(league.trim(), ignoreCase = true) }
    }

    fun toCompactDigest(maxChars: Int = 340): String {
        val parts = mutableListOf<String>()
        if (favoriteTeams.isNotEmpty()) parts.add("Teams: ${favoriteTeams.joinToString(", ")}.")
        if (favoriteLeagues.isNotEmpty()) parts.add("Leagues: ${favoriteLeagues.joinToString(", ")}.")
        if (preferredChannels.isNotEmpty()) parts.add("Channels: ${preferredChannels.joinToString(", ")}.")
        if (viewingTaste.isNotEmpty()) parts.add("Likes: ${viewingTaste.joinToString(", ")}.")
        if (dislikes.isNotEmpty()) parts.add("Avoid: ${dislikes.joinToString(", ")}.")
        if (spoilerNotes.isNotEmpty()) parts.add("Rules: ${spoilerNotes.joinToString("; ")}.")
        if (vibe.isNotBlank()) parts.add("Vibe: $vibe")
        if (parts.isEmpty() && notes.isNotEmpty()) parts.add(notes.joinToString("; "))
        val joined = parts.joinToString(" ").trim()
        return if (joined.length <= maxChars) joined else joined.take(maxChars - 1).trimEnd() + "…"
    }

    fun toCloudContext(maxChars: Int = 2_000): String {
        val stripped = rawMarkdown
            .replace(htmlCommentRegex, "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        if (stripped.isBlank() || isEmpty) return ""
        return if (stripped.length <= maxChars) stripped else stripped.take(maxChars - 1).trimEnd() + "…"
    }

    companion object {
        private val htmlCommentRegex = Regex("""<!--[\s\S]*?-->""")
    }
}

object SoulProfileParser {
    private val headingRegex = Regex("""^#{1,3}\s+(.+?)\s*$""")
    private val bulletRegex = Regex("""^[-*•]\s+(.+)$""")
    private val htmlCommentRegex = Regex("""<!--[\s\S]*?-->""")
    private val parenTagRegex = Regex("""\(([A-Za-z0-9+/\s]{2,12})\)""")
    private val dislikePrefixRegex = Regex("""^(?:not into|no |avoid |skip |dislike |hate )""", RegexOption.IGNORE_CASE)
    private val knownLeagues = setOf("NFL", "NBA", "MLB", "NHL", "NCAAF", "NCAAB", "MLS", "EPL", "UFC", "F1", "PGA", "WNBA", "UCL")

    fun parse(rawMarkdown: String): SoulProfile {
        val cleaned = rawMarkdown.replace(htmlCommentRegex, "")
        var section = "notes"
        val vibeLines = mutableListOf<String>()
        val teams = linkedSetOf<String>()
        val leagues = linkedSetOf<String>()
        val channels = linkedSetOf<String>()
        val taste = linkedSetOf<String>()
        val dislikes = linkedSetOf<String>()
        val spoilers = linkedSetOf<String>()
        val curator = linkedSetOf<String>()
        val notes = linkedSetOf<String>()

        for (rawLine in cleaned.lineSequence()) {
            val line = rawLine.trim()
            if (line.isBlank()) continue
            headingRegex.matchEntire(line)?.let { m ->
                section = classifySection(m.groupValues[1])
                return@let
            }
            if (headingRegex.matches(line)) continue

            val item = bulletRegex.matchEntire(line)?.groupValues?.get(1)?.trim() ?: line
            if (item.isBlank()) continue

            when (section) {
                "vibe" -> vibeLines.add(item)
                "teams" -> {
                    splitListLine(item).forEach { entry ->
                        parenTagRegex.findAll(entry).forEach { m ->
                            val tag = m.groupValues[1].trim().uppercase()
                            if (tag in knownLeagues) leagues.add(tag)
                        }
                        val cleanTeam = entry.replace(parenTagRegex, "").trim(' ', '-', ',', ';')
                        if (cleanTeam.isNotBlank()) teams.add(cleanTeam)
                    }
                }
                "leagues" -> {
                    splitListLine(item).forEach { entry ->
                        val lg = entry.trim().uppercase()
                        if (lg.isNotBlank()) leagues.add(lg)
                    }
                }
                "channels" -> {
                    splitListLine(item).forEach { ch ->
                        if (ch.isNotBlank()) channels.add(ch)
                    }
                }
                "taste" -> {
                    if (dislikePrefixRegex.containsMatchIn(item)) {
                        dislikes.add(item.replace(dislikePrefixRegex, "").trim(' ', '.', ','))
                    } else if (item.contains("not into", ignoreCase = true) || item.contains("avoid ", ignoreCase = true)) {
                        dislikes.add(item)
                    } else {
                        taste.add(item)
                    }
                }
                "spoilers" -> spoilers.add(item)
                "curator" -> curator.add(item)
                else -> notes.add(item)
            }
        }

        return SoulProfile(
            rawMarkdown = rawMarkdown,
            vibe = vibeLines.joinToString(" ").trim(),
            favoriteTeams = teams.toList(),
            favoriteLeagues = leagues.toList(),
            preferredChannels = channels.toList(),
            viewingTaste = taste.toList(),
            dislikes = dislikes.toList(),
            spoilerNotes = spoilers.toList(),
            curatorGuidance = curator.toList(),
            notes = notes.toList()
        )
    }

    private fun classifySection(heading: String): String {
        val h = heading.lowercase()
        return when {
            h.contains("for you") || h.contains("curator") || h.contains("curat") || h.contains("suggest") || h.contains("guidance") -> "curator"
            h.contains("vibe") || h.contains("persona") || h.contains("tone") -> "vibe"
            h.contains("team") -> "teams"
            h.contains("league") || h.contains("sport") -> "leagues"
            h.contains("taste") || h.contains("genre") || h.contains("viewing") || h.contains("prefer") -> "taste"
            h.contains("channel") -> "channels"
            h.contains("spoiler") || h.contains("alert") || h.contains("rule") -> "spoilers"
            else -> "notes"
        }
    }

    private fun splitListLine(line: String): List<String> {
        return if (line.contains(',')) {
            line.split(',').map { it.trim() }.filter { it.isNotBlank() }
        } else {
            listOf(line.trim())
        }
    }
}

class SoulProfileStore(private val storageFile: File?) {
    private val lock = Any()
    @Volatile
    private var cachedRaw: String = DEFAULT_TEMPLATE
    @Volatile
    private var cachedProfile: SoulProfile = SoulProfileParser.parse(DEFAULT_TEMPLATE)

    init {
        loadFromDisk()
    }

    fun current(): SoulProfile = cachedProfile

    fun readRaw(): String = synchronized(lock) { cachedRaw }

    fun saveRaw(markdown: String): Result<SoulProfile> = synchronized(lock) {
        val trimmed = markdown.trim()
        if (trimmed.length > MAX_CHARS) {
            return Result.failure(IllegalArgumentException("SOUL.md exceeds $MAX_CHARS characters (${trimmed.length})"))
        }
        val content = trimmed.ifBlank { DEFAULT_TEMPLATE }
        cachedRaw = content
        cachedProfile = SoulProfileParser.parse(content)
        persistLocked()
        Result.success(cachedProfile)
    }

    fun resetToTemplate(): SoulProfile = synchronized(lock) {
        cachedRaw = DEFAULT_TEMPLATE
        cachedProfile = SoulProfileParser.parse(DEFAULT_TEMPLATE)
        persistLocked()
        cachedProfile
    }

    fun updateSection(section: String, entry: String, mode: String = "add"): Result<SoulProfile> = synchronized(lock) {
        val cleanEntry = entry.trim().removePrefix("-").removePrefix("*").trim()
        if (cleanEntry.isBlank()) {
            return Result.failure(IllegalArgumentException("Entry cannot be blank"))
        }
        val heading = sectionHeadingFor(section)
            ?: return Result.failure(IllegalArgumentException("Unknown SOUL.md section '$section'"))
        val cleanMode = mode.trim().lowercase().ifBlank { "add" }

        val lines = cachedRaw.lines().toMutableList()
        val headingIdx = lines.indexOfFirst { it.trim().equals(heading, ignoreCase = true) }

        if (cleanMode == "remove") {
            val needle = cleanEntry.lowercase()
            val removed = if (headingIdx >= 0) {
                var endIdx = headingIdx + 1
                while (endIdx < lines.size && !lines[endIdx].trim().startsWith("#")) endIdx++
                var didRemove = false
                for (i in (endIdx - 1) downTo (headingIdx + 1)) {
                    if (lines[i].lowercase().contains(needle) && !lines[i].trim().startsWith("<!--")) {
                        lines.removeAt(i)
                        didRemove = true
                    }
                }
                didRemove
            } else {
                false
            }
            return if (removed) {
                saveRaw(lines.joinToString("\n"))
            } else {
                Result.success(cachedProfile)
            }
        }

        // Add mode
        val bulletLine = if (heading == "# Assistant Vibe") cleanEntry else "- $cleanEntry"
        if (headingIdx >= 0) {
            var insertIdx = headingIdx + 1
            while (insertIdx < lines.size && !lines[insertIdx].trim().startsWith("#")) {
                if (lines[insertIdx].trim().equals(bulletLine, ignoreCase = true) ||
                    lines[insertIdx].trim().removePrefix("-").trim().equals(cleanEntry, ignoreCase = true)
                ) {
                    return Result.success(cachedProfile)
                }
                insertIdx++
            }
            // Insert before trailing blank lines prior to next heading
            while (insertIdx > headingIdx + 1 && lines[insertIdx - 1].isBlank()) {
                insertIdx--
            }
            lines.add(insertIdx, bulletLine)
        } else {
            if (lines.isNotEmpty() && lines.last().isNotBlank()) lines.add("")
            lines.add(heading)
            lines.add(bulletLine)
        }
        return saveRaw(lines.joinToString("\n"))
    }

    private fun sectionHeadingFor(section: String): String? = when (section.trim().lowercase()) {
        "favorite_teams", "teams" -> "# Favorite Teams"
        "favorite_leagues", "leagues", "sports" -> "# Favorite Leagues"
        "viewing_taste", "taste", "preferences" -> "# Viewing Taste & Channels"
        "spoilers_alerts", "spoilers", "alerts", "rules" -> "# Spoilers & Alerts"
        "curator_guidance", "for_you", "curator", "guidance" -> "# For You Guidance"
        "vibe", "persona", "tone" -> "# Assistant Vibe"
        "notes" -> "# Notes"
        else -> null
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        if (!file.exists()) return
        runCatching {
            val raw = file.readText().take(MAX_CHARS)
            if (raw.isNotBlank()) {
                synchronized(lock) {
                    cachedRaw = raw
                    cachedProfile = SoulProfileParser.parse(raw)
                }
            }
        }
    }

    private fun persistLocked() {
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(cachedRaw)
            tmp.renameTo(file)
        }
    }

    companion object {
        const val MAX_CHARS = 8_000

        val DEFAULT_TEMPLATE = """
            # Assistant Vibe
            <!-- Example: Concise sports-fan tone. Keep spoken replies to 1-2 sentences. -->

            # Favorite Teams
            <!-- Example: - Denver Broncos (NFL) -->
            <!-- Example: - Denver Nuggets (NBA) -->

            # Favorite Leagues
            <!-- Example: NFL, NBA, NHL, MLB -->

            # Viewing Taste & Channels
            <!-- Example: - Prefer HD/60fps feeds; avoid SD channels. -->
            <!-- Example: - Into sci-fi, prestige drama, and live sports. -->

            # Spoilers & Alerts
            <!-- Example: - Alert me when a favorite team is in a close game late. -->
            <!-- Example: - Avoid spoiling movies or episodes I haven't finished. -->

            # For You Guidance
            - Prioritize live sports and live events first.
            - Deprioritize routine sports reruns; only surface a replay if it is a notable/interesting matchup or involves a favorite team.

            # Notes
        """.trimIndent()
    }
}

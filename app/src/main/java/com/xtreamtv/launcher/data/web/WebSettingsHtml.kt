package com.xtreamtv.launcher.data.web

import java.lang.ref.SoftReference
import java.nio.charset.StandardCharsets

/**
 * Loads the companion web UI HTML template from classpath resource `/web/settings.html`
 * instead of embedding a 195 KB string literal inside DEX bytecode.
 */
object WebSettingsHtml {
    private const val RESOURCE_PATH = "/web/settings.html"
    private const val SCHEMA_PLACEHOLDER = "{{__SETTINGS_SCHEMA__}}"
    private const val STATE_PLACEHOLDER = "{{__INITIAL_STATE__}}"

    private val lock = Any()
    private var cachedParts: SoftReference<Triple<String, String, String>>? = null

    private fun loadParts(): Triple<String, String, String> {
        cachedParts?.get()?.let { return it }
        synchronized(lock) {
            cachedParts?.get()?.let { return it }
            val raw = WebSettingsHtml::class.java.getResourceAsStream(RESOURCE_PATH)?.use { stream ->
                stream.bufferedReader(StandardCharsets.UTF_8).readText()
            } ?: error("Missing web settings template resource: $RESOURCE_PATH")

            val schemaIdx = raw.indexOf(SCHEMA_PLACEHOLDER)
            require(schemaIdx >= 0) { "Missing $SCHEMA_PLACEHOLDER in $RESOURCE_PATH" }
            val afterSchema = schemaIdx + SCHEMA_PLACEHOLDER.length
            val stateIdx = raw.indexOf(STATE_PLACEHOLDER, startIndex = afterSchema)
            require(stateIdx >= 0) { "Missing $STATE_PLACEHOLDER after schema in $RESOURCE_PATH" }
            val afterState = stateIdx + STATE_PLACEHOLDER.length

            return Triple(
                raw.substring(0, schemaIdx),
                raw.substring(afterSchema, stateIdx),
                raw.substring(afterState)
            ).also { cachedParts = SoftReference(it) }
        }
    }

    fun render(schemaJson: String, initialStateJson: String): String {
        val (p0, p1, p2) = loadParts()
        val safeSchema = schemaJson.replace("</", "<\\/")
        val safeState = initialStateJson.replace("</", "<\\/")
        val totalLen = p0.length + safeSchema.length + p1.length + safeState.length + p2.length
        return StringBuilder(totalLen)
            .append(p0)
            .append(safeSchema)
            .append(p1)
            .append(safeState)
            .append(p2)
            .toString()
    }
}

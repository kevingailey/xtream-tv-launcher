package com.xtreamtv.launcher.data.assistant

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ParsedToolCalls(
    val calls: List<ChatToolCall>,
    val cleanedContent: String
)

/**
 * Extracts structured tool calls from raw assistant text emitted by small local models
 * when an OpenAI-compatible server passes them through in `message.content`.
 *
 * Supports:
 * 1. LFM2 native Pythonic calls: `<|tool_call_start|>[fn(a="x", b=true)]<|tool_call_end|>`
 * 2. JSON tag calls: `<tool_call>{"name":"fn","arguments":{"a":"x"}}</tool_call>`
 */
object LocalToolCallParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val lfm2BlockRegex = Regex("""<\|tool_call_start\|>(.*?)<\|tool_call_end\|>""", RegexOption.DOT_MATCHES_ALL)
    private val jsonTagRegex = Regex("""<tool_call>(.*?)</tool_call>""", RegexOption.DOT_MATCHES_ALL)

    fun parse(rawContent: String): ParsedToolCalls {
        if (rawContent.isBlank()) return ParsedToolCalls(emptyList(), rawContent)

        val lfmCalls = mutableListOf<ChatToolCall>()
        var callIndex = 0
        for (match in lfm2BlockRegex.findAll(rawContent)) {
            val extracted = parsePythonicCallList(match.groupValues[1], startIndex = callIndex)
            lfmCalls.addAll(extracted)
            callIndex += extracted.size
        }
        if (lfmCalls.isNotEmpty()) {
            val cleaned = rawContent.replace(lfm2BlockRegex, "").trim()
            return ParsedToolCalls(calls = lfmCalls, cleanedContent = cleaned)
        }

        val jsonCalls = mutableListOf<ChatToolCall>()
        for (match in jsonTagRegex.findAll(rawContent)) {
            val parsed = parseJsonToolCall(match.groupValues[1], index = jsonCalls.size)
            if (parsed != null) jsonCalls.add(parsed)
        }
        if (jsonCalls.isNotEmpty()) {
            val cleaned = rawContent.replace(jsonTagRegex, "").trim()
            return ParsedToolCalls(calls = jsonCalls, cleanedContent = cleaned)
        }

        return ParsedToolCalls(emptyList(), rawContent)
    }

    private fun parseJsonToolCall(raw: String, index: Int): ChatToolCall? {
        val obj = runCatching { json.parseToJsonElement(raw.trim()).jsonObject }.getOrNull() ?: return null
        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (name.isBlank()) return null
        val argsElem = obj["arguments"]
        val argsJson = when (argsElem) {
            is JsonObject -> argsElem.toString()
            is JsonArray -> argsElem.toString()
            is JsonPrimitive -> {
                if (argsElem.isString) {
                    val str = argsElem.content.trim()
                    if (str.startsWith("{")) str else "{}"
                } else {
                    "{}"
                }
            }
            null -> "{}"
        }
        val id = obj["id"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "local_call_$index"
        return ChatToolCall(id = id, name = name, argumentsJson = argsJson)
    }

    private fun parsePythonicCallList(raw: String, startIndex: Int): List<ChatToolCall> {
        var text = raw.trim()
        if (text.startsWith("[") && text.endsWith("]")) {
            text = text.substring(1, text.length - 1).trim()
        }
        if (text.isBlank()) return emptyList()

        val results = mutableListOf<ChatToolCall>()
        var i = 0
        while (i < text.length) {
            while (i < text.length && (text[i].isWhitespace() || text[i] == ',')) i++
            if (i >= text.length) break

            val nameStart = i
            while (i < text.length && (text[i].isLetterOrDigit() || text[i] == '_')) i++
            val name = text.substring(nameStart, i).trim()
            while (i < text.length && text[i].isWhitespace()) i++
            if (name.isBlank() || i >= text.length || text[i] != '(') break

            val argsStart = i + 1
            val closeParen = findMatchingParen(text, i)
            if (closeParen == -1) break
            val argsBody = text.substring(argsStart, closeParen)
            val argsObj = parsePythonicKwargs(argsBody)
            results.add(
                ChatToolCall(
                    id = "local_call_${startIndex + results.size}",
                    name = name,
                    argumentsJson = argsObj.toString()
                )
            )
            i = closeParen + 1
        }
        return results
    }

    private fun findMatchingParen(s: String, openIndex: Int): Int {
        var depth = 0
        var quote: Char? = null
        var escaped = false
        for (idx in openIndex until s.length) {
            val ch = s[idx]
            if (escaped) {
                escaped = false
                continue
            }
            if (quote != null) {
                if (ch == '\\') escaped = true
                else if (ch == quote) quote = null
            } else {
                when (ch) {
                    '"', '\'' -> quote = ch
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return idx
                    }
                }
            }
        }
        return -1
    }

    private fun parsePythonicKwargs(body: String): JsonObject {
        val entries = splitTopLevelArgs(body)
        return buildJsonObject {
            for (entry in entries) {
                val eq = findTopLevelEquals(entry)
                if (eq <= 0) continue
                val key = entry.substring(0, eq).trim().removeSurrounding("\"").removeSurrounding("'")
                val rawVal = entry.substring(eq + 1).trim()
                if (key.isBlank()) continue
                val elem = parseScalarOrJson(rawVal)
                if (elem != null) {
                    put(key, elem)
                }
            }
        }
    }

    private fun splitTopLevelArgs(body: String): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        var depthParen = 0
        var depthBracket = 0
        var depthBrace = 0
        var quote: Char? = null
        var escaped = false
        for (i in body.indices) {
            val ch = body[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (quote != null) {
                if (ch == '\\') escaped = true
                else if (ch == quote) quote = null
            } else {
                when (ch) {
                    '"', '\'' -> quote = ch
                    '(' -> depthParen++
                    ')' -> depthParen--
                    '[' -> depthBracket++
                    ']' -> depthBracket--
                    '{' -> depthBrace++
                    '}' -> depthBrace--
                    ',' -> if (depthParen == 0 && depthBracket == 0 && depthBrace == 0) {
                        parts.add(body.substring(start, i))
                        start = i + 1
                    }
                }
            }
        }
        if (start < body.length) parts.add(body.substring(start))
        return parts
    }

    private fun findTopLevelEquals(entry: String): Int {
        var quote: Char? = null
        var escaped = false
        for (i in entry.indices) {
            val ch = entry[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (quote != null) {
                if (ch == '\\') escaped = true
                else if (ch == quote) quote = null
            } else {
                if (ch == '"' || ch == '\'') quote = ch
                else if (ch == '=') return i
            }
        }
        return -1
    }

    private fun parseScalarOrJson(raw: String): kotlinx.serialization.json.JsonElement? {
        if (raw.isBlank()) return JsonPrimitive("")
        if ((raw.startsWith('"') && raw.endsWith('"') && raw.length >= 2) ||
            (raw.startsWith('\'') && raw.endsWith('\'') && raw.length >= 2)
        ) {
            return JsonPrimitive(unescapeQuoted(raw.substring(1, raw.length - 1)))
        }
        return when (raw.lowercase()) {
            "true" -> JsonPrimitive(true)
            "false" -> JsonPrimitive(false)
            "none", "null" -> kotlinx.serialization.json.JsonNull
            else -> {
                raw.toLongOrNull()?.let { return JsonPrimitive(it) }
                raw.toDoubleOrNull()?.let { return JsonPrimitive(it) }
                if (raw.startsWith("{") || raw.startsWith("[")) {
                    runCatching { json.parseToJsonElement(raw) }.getOrNull()?.let { return it }
                }
                JsonPrimitive(raw)
            }
        }
    }

    private fun unescapeQuoted(inner: String): String {
        val sb = StringBuilder(inner.length)
        var i = 0
        while (i < inner.length) {
            val ch = inner[i]
            if (ch == '\\' && i + 1 < inner.length) {
                when (val next = inner[i + 1]) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '"', '\'', '\\' -> sb.append(next)
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }
}

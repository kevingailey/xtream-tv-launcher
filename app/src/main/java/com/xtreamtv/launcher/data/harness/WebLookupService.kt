package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.network.AppHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class WebLookupResult(
    val ok: Boolean,
    val kind: String,
    val title: String,
    val summary: String,
    val source: String,
    val details: Map<String, String> = emptyMap()
)

/**
 * Zero-API-key web & weather lookup using Open-Meteo, DuckDuckGo Instant Answer, and Wikipedia.
 */
class WebLookupService(
    private val client: OkHttpClient = AppHttpClient.shared,
    private val geocodingBaseUrl: String = "https://geocoding-api.open-meteo.com",
    private val weatherBaseUrl: String = "https://api.open-meteo.com",
    private val ddgBaseUrl: String = "https://api.duckduckgo.com",
    private val wikiBaseUrl: String = "https://en.wikipedia.org"
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    suspend fun lookup(query: String, kind: String = "auto"): WebLookupResult = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return@withContext WebLookupResult(
                ok = false,
                kind = kind,
                title = "",
                summary = "Please provide a lookup query.",
                source = "none"
            )
        }
        val mode = kind.trim().lowercase().ifBlank { "auto" }
        val isWeather = mode == "weather" || (mode == "auto" && isWeatherQuery(cleanQuery))
        if (isWeather) {
            return@withContext lookupWeather(cleanQuery)
        }
        lookupFact(cleanQuery)
    }

    private fun lookupWeather(rawQuery: String): WebLookupResult {
        val location = extractLocation(rawQuery).ifBlank { rawQuery }
        val encLoc = enc(location)
        val geoUrl = "${geocodingBaseUrl.trimEnd('/')}/v1/search?name=$encLoc&count=1&language=en&format=json"
        val geoBody = getString(geoUrl)
            ?: return WebLookupResult(false, "weather", location, "Unable to reach weather geocoding service.", "Open-Meteo")

        val geoObj = runCatching { json.parseToJsonElement(geoBody).jsonObject }.getOrNull()
        val first = geoObj?.get("results")?.jsonArray?.firstOrNull()?.jsonObject
            ?: return WebLookupResult(false, "weather", location, "No location found for '$location'.", "Open-Meteo")

        val placeName = first["name"]?.jsonPrimitive?.contentOrNull ?: location
        val region = first["admin1"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val country = first["country_code"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val lat = first["latitude"]?.jsonPrimitive?.doubleOrNull
        val lon = first["longitude"]?.jsonPrimitive?.doubleOrNull
        if (lat == null || lon == null) {
            return WebLookupResult(false, "weather", placeName, "Location coordinates unavailable.", "Open-Meteo")
        }

        val forecastUrl = "${weatherBaseUrl.trimEnd('/')}/v1/forecast" +
            "?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code" +
            "&temperature_unit=fahrenheit&wind_speed_unit=mph&timezone=auto&forecast_days=3"
        val fcBody = getString(forecastUrl)
            ?: return WebLookupResult(false, "weather", placeName, "Weather forecast request failed.", "Open-Meteo")

        val fcObj = runCatching { json.parseToJsonElement(fcBody).jsonObject }.getOrNull()
            ?: return WebLookupResult(false, "weather", placeName, "Invalid weather forecast response.", "Open-Meteo")

        val current = fcObj["current"]?.jsonObject
        val tempF = current?.get("temperature_2m")?.jsonPrimitive?.doubleOrNull?.roundToInt()
        val windMph = current?.get("wind_speed_10m")?.jsonPrimitive?.doubleOrNull?.roundToInt()
        val humidity = current?.get("relative_humidity_2m")?.jsonPrimitive?.intOrNull
        val curCode = current?.get("weather_code")?.jsonPrimitive?.intOrNull ?: -1
        val curDesc = decodeWmoCode(curCode)

        val daily = fcObj["daily"]?.jsonObject
        val dates = daily?.get("time")?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
        val highs = daily?.get("temperature_2m_max")?.jsonArray?.mapNotNull { it.jsonPrimitive.doubleOrNull?.roundToInt() }.orEmpty()
        val lows = daily?.get("temperature_2m_min")?.jsonArray?.mapNotNull { it.jsonPrimitive.doubleOrNull?.roundToInt() }.orEmpty()
        val precips = daily?.get("precipitation_probability_max")?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }.orEmpty()

        val label = listOf(placeName, region, country).filter { it.isNotBlank() }.joinToString(", ")
        val summaryParts = mutableListOf<String>()
        if (tempF != null) {
            summaryParts.add("Currently ${tempF}°F, $curDesc" + (windMph?.let { ", wind ${it} mph" }.orEmpty()) + (humidity?.let { ", humidity ${it}%" }.orEmpty()))
        }
        val dailyParts = dates.indices.take(3).mapNotNull { i ->
            val hi = highs.getOrNull(i) ?: return@mapNotNull null
            val lo = lows.getOrNull(i) ?: return@mapNotNull null
            val pop = precips.getOrNull(i)
            val dayLabel = when (i) {
                0 -> "Today"
                1 -> "Tomorrow"
                else -> dates[i]
            }
            "$dayLabel: ${hi}°/${lo}°F" + (if (pop != null && pop >= 15) " (${pop}% precip)" else "")
        }
        if (dailyParts.isNotEmpty()) {
            summaryParts.add(dailyParts.joinToString("; "))
        }
        val details = buildMap {
            if (tempF != null) put("tempF", "$tempF")
            put("condition", curDesc)
            if (windMph != null) put("windMph", "$windMph")
            if (humidity != null) put("humidity", "$humidity")
        }
        return WebLookupResult(
            ok = true,
            kind = "weather",
            title = "Weather · $label",
            summary = summaryParts.joinToString(". ").take(480),
            source = "Open-Meteo",
            details = details
        )
    }

    private fun lookupFact(query: String): WebLookupResult {
        val ddgUrl = "${ddgBaseUrl.trimEnd('/')}/?q=${enc(query)}&format=json&no_html=1&skip_disambig=1"
        val ddgBody = getString(ddgUrl)
        if (ddgBody != null) {
            val obj = runCatching { json.parseToJsonElement(ddgBody).jsonObject }.getOrNull()
            val heading = obj?.get("Heading")?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { query }
            val candidates = listOf(
                obj?.get("Answer")?.jsonPrimitive?.contentOrNull.orEmpty(),
                obj?.get("AbstractText")?.jsonPrimitive?.contentOrNull.orEmpty(),
                obj?.get("Definition")?.jsonPrimitive?.contentOrNull.orEmpty(),
                obj?.get("RelatedTopics")?.jsonArray?.firstOrNull()?.jsonObject?.get("Text")?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            val best = candidates.firstOrNull { it.isNotBlank() }
            if (best != null) {
                val src = obj?.get("AbstractSource")?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "DuckDuckGo" }
                return WebLookupResult(
                    ok = true,
                    kind = "fact",
                    title = heading,
                    summary = best.trim().take(480),
                    source = src
                )
            }
        }

        // Wikipedia fallback
        val searchUrl = "${wikiBaseUrl.trimEnd('/')}/w/api.php?action=opensearch&search=${enc(query)}&limit=1&namespace=0&format=json"
        val searchBody = getString(searchUrl)
        val topTitle = runCatching {
            val arr = json.parseToJsonElement(searchBody ?: return@runCatching "").jsonArray
            arr.getOrNull(1)?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
        }.getOrDefault("")
        if (topTitle.isNotBlank()) {
            val summaryUrl = "${wikiBaseUrl.trimEnd('/')}/api/rest_v1/page/summary/${enc(topTitle.replace(' ', '_'))}"
            val sumBody = getString(summaryUrl)
            val sumObj = sumBody?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
            val extract = sumObj?.get("extract")?.jsonPrimitive?.contentOrNull.orEmpty()
            if (extract.isNotBlank()) {
                val title = sumObj?.get("title")?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { topTitle }
                return WebLookupResult(
                    ok = true,
                    kind = "fact",
                    title = title,
                    summary = extract.trim().take(480),
                    source = "Wikipedia"
                )
            }
        }

        return WebLookupResult(
            ok = false,
            kind = "fact",
            title = query,
            summary = "No quick answer found for '$query'.",
            source = "DuckDuckGo / Wikipedia"
        )
    }

    private fun getString(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "XtreamTVLauncher/1.0")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }.getOrNull()

    private fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    companion object {
        private val weatherKeywords = listOf("weather", "forecast", "temperature", "rain", "snow", "degrees", "humidity")
        private val locationStripRegex = Regex(
            """(?i)\b(?:what(?:'s| is) the |will it |check |get |tell me |the )?(?:weather|forecast|temperature|rain|snow|humidity)(?:\s+(?:like|in|for|at|near|around))?|\b(?:today|tomorrow|tonight|now|this week|outside)\b|\?"""
        )

        fun isWeatherQuery(query: String): Boolean {
            val lower = query.lowercase()
            return weatherKeywords.any { lower.contains(it) }
        }

        fun extractLocation(query: String): String {
            return query
                .replace(locationStripRegex, " ")
                .replace(Regex("""\s+"""), " ")
                .trim(' ', ',', '.', '?')
        }

        fun decodeWmoCode(code: Int): String = when (code) {
            0 -> "clear sky"
            1 -> "mainly clear"
            2 -> "partly cloudy"
            3 -> "overcast"
            45, 48 -> "foggy"
            51, 53, 55 -> "drizzle"
            56, 57 -> "freezing drizzle"
            61, 63, 65 -> "rain"
            66, 67 -> "freezing rain"
            71, 73, 75 -> "snow"
            77 -> "snow grains"
            80, 81, 82 -> "rain showers"
            85, 86 -> "snow showers"
            95 -> "thunderstorm"
            96, 99 -> "thunderstorm with hail"
            else -> "variable conditions"
        }
    }
}

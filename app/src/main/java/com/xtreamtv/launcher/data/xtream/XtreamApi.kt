package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.ConnectionTestResult
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.MediaCategoryKind
import com.xtreamtv.launcher.data.model.SeriesDetails
import com.xtreamtv.launcher.data.model.SeriesEpisode
import com.xtreamtv.launcher.data.model.StreamFormat
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.XtreamAccountInfo
import com.xtreamtv.launcher.data.model.XtreamCatalogPayload
import com.xtreamtv.launcher.data.network.AppHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeToSequence
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.PushbackInputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class XtreamLiveCatalogPart(
    val accountInfo: XtreamAccountInfo,
    val liveCategories: List<MediaCategory>,
    val liveChannels: List<LiveChannel>
)

data class XtreamVodCatalogPart(
    val vodCategories: List<MediaCategory>,
    val vodMovies: List<VodMovie>,
    val seriesCategories: List<MediaCategory>,
    val vodSeries: List<VodSeries>
)

@OptIn(ExperimentalSerializationApi::class)
class XtreamApi(
    private val client: OkHttpClient = defaultClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun authenticate(
        rawServerUrl: String,
        username: String,
        password: String
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val baseUrl = XtreamUrlBuilder.normalizeServerUrl(rawServerUrl)
        if (baseUrl.isBlank() || username.isBlank() || password.isBlank()) {
            return@withContext ConnectionTestResult(
                success = false,
                normalizedUrl = baseUrl,
                message = "Enter server URL, username, and password."
            )
        }

        try {
            val authUrl = XtreamUrlBuilder.apiUrl(baseUrl, username, password)
            val account = fetchStream(authUrl) { parseAuthStream(it) }
            val liveCount = runCatching {
                fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password, "get_live_streams")) { stream ->
                    var count = 0
                    streamJsonArray<LiveStreamDto>(stream) { count++ }
                    count
                }
            }.getOrDefault(0)
            val vodCount = runCatching {
                fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password, "get_vod_streams")) { stream ->
                    var count = 0
                    streamJsonArray<VodStreamDto>(stream) { count++ }
                    count
                }
            }.getOrDefault(0)
            val seriesCount = runCatching {
                fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password, "get_series")) { stream ->
                    var count = 0
                    streamJsonArray<SeriesDto>(stream) { count++ }
                    count
                }
            }.getOrDefault(0)

            ConnectionTestResult(
                success = true,
                normalizedUrl = baseUrl,
                accountInfo = account,
                liveChannelCount = liveCount,
                vodMovieCount = vodCount,
                seriesCount = seriesCount,
                message = "Connected (${account.status} · $liveCount live, $vodCount movies, $seriesCount series)"
            )
        } catch (e: Exception) {
            ConnectionTestResult(
                success = false,
                normalizedUrl = baseUrl,
                message = e.message ?: "Could not authenticate with Xtream server"
            )
        }
    }

    suspend fun fetchLiveCatalog(
        rawServerUrl: String,
        username: String,
        password: String
    ): XtreamLiveCatalogPart = coroutineScope {
        val baseUrl = XtreamUrlBuilder.normalizeServerUrl(rawServerUrl)
        require(baseUrl.isNotBlank()) { "Xtream server URL is empty" }
        require(username.isNotBlank()) { "Xtream username is empty" }
        require(password.isNotBlank()) { "Xtream password is empty" }

        val account = withContext(Dispatchers.IO) {
            fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password)) {
                parseAuthStream(it)
            }
        }

        val liveCategoriesDeferred = async(Dispatchers.IO) {
            runCatching {
                fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password, "get_live_categories")) { stream ->
                    val list = mutableListOf<MediaCategory>()
                    streamJsonArray<CategoryDto>(stream) { dto ->
                        val id = dto.categoryId.asText() ?: return@streamJsonArray
                        val name = dto.categoryName.asText()?.takeIf { it.isNotBlank() } ?: return@streamJsonArray
                        list.add(MediaCategory(id = id, name = name, kind = MediaCategoryKind.LIVE))
                    }
                    list
                }
            }.getOrDefault(emptyList())
        }

        val liveChannelsDeferred = async(Dispatchers.IO) {
            fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password, "get_live_streams")) { stream ->
                val list = mutableListOf<LiveChannel>()
                streamJsonArray<LiveStreamDto>(stream) { dto ->
                    val id = dto.streamId.asText() ?: return@streamJsonArray
                    val name = dto.name.asText()?.takeIf { it.isNotBlank() } ?: "Channel $id"
                    val num = dto.num.asText()?.takeIf { it.isNotBlank() } ?: id
                    val archiveFlag = dto.tvArchive.asInt() > 0
                    val archiveDays = dto.tvArchiveDuration.asInt()
                    list.add(
                        LiveChannel(
                            streamId = id,
                            number = num,
                            name = name,
                            logoUrl = dto.streamIcon.asText()?.takeIf { it.startsWith("http") },
                            categoryId = dto.categoryId.asText().orEmpty(),
                            epgChannelId = dto.epgChannelId.asText()?.takeIf { it.isNotBlank() },
                            hasCatchUp = archiveFlag || archiveDays > 0,
                            catchUpDays = if (archiveDays > 0) archiveDays else if (archiveFlag) 1 else 0
                        )
                    )
                }
                list
            }
        }

        XtreamLiveCatalogPart(
            accountInfo = account,
            liveCategories = liveCategoriesDeferred.await(),
            liveChannels = liveChannelsDeferred.await()
        )
    }

    suspend fun fetchVodCatalog(
        rawServerUrl: String,
        username: String,
        password: String
    ): XtreamVodCatalogPart = coroutineScope {
        val baseUrl = XtreamUrlBuilder.normalizeServerUrl(rawServerUrl)
        require(baseUrl.isNotBlank()) { "Xtream server URL is empty" }
        require(username.isNotBlank()) { "Xtream username is empty" }
        require(password.isNotBlank()) { "Xtream password is empty" }
        val fetchPermits = Semaphore(2)

        val vodCategoriesDeferred = async(Dispatchers.IO) {
            fetchPermits.withPermit {
                runCatching {
                    fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password, "get_vod_categories")) { stream ->
                        val list = mutableListOf<MediaCategory>()
                        streamJsonArray<CategoryDto>(stream) { dto ->
                            val id = dto.categoryId.asText() ?: return@streamJsonArray
                            val name = dto.categoryName.asText()?.takeIf { it.isNotBlank() } ?: return@streamJsonArray
                            list.add(MediaCategory(id = id, name = name, kind = MediaCategoryKind.VOD))
                        }
                        list
                    }
                }.getOrDefault(emptyList())
            }
        }

        val vodMoviesDeferred = async(Dispatchers.IO) {
            fetchPermits.withPermit {
                runCatching {
                    fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password, "get_vod_streams")) { stream ->
                        val list = mutableListOf<VodMovie>()
                        streamJsonArray<VodStreamDto>(stream) { dto ->
                            val id = dto.streamId.asText() ?: return@streamJsonArray
                            val name = dto.name.asText()?.takeIf { it.isNotBlank() } ?: return@streamJsonArray
                            val ext = dto.containerExtension.asText()?.takeIf { it.isNotBlank() } ?: "mp4"
                            list.add(
                                VodMovie(
                                    streamId = id,
                                    name = name,
                                    categoryId = dto.categoryId.asText().orEmpty(),
                                    posterUrl = dto.streamIcon.asText()?.takeIf { it.startsWith("http") },
                                    rating = dto.rating.asText()?.takeIf { it.isNotBlank() && it != "0" },
                                    addedEpochSec = dto.added.asLong(),
                                    containerExtension = ext
                                )
                            )
                        }
                        list.apply { sortByDescending { it.addedEpochSec } }
                    }
                }.getOrDefault(emptyList())
            }
        }

        val seriesCategoriesDeferred = async(Dispatchers.IO) {
            fetchPermits.withPermit {
                runCatching {
                    fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password, "get_series_categories")) { stream ->
                        val list = mutableListOf<MediaCategory>()
                        streamJsonArray<CategoryDto>(stream) { dto ->
                            val id = dto.categoryId.asText() ?: return@streamJsonArray
                            val name = dto.categoryName.asText()?.takeIf { it.isNotBlank() } ?: return@streamJsonArray
                            list.add(MediaCategory(id = id, name = name, kind = MediaCategoryKind.SERIES))
                        }
                        list
                    }
                }.getOrDefault(emptyList())
            }
        }

        val vodSeriesDeferred = async(Dispatchers.IO) {
            fetchPermits.withPermit {
                runCatching {
                    fetchStream(XtreamUrlBuilder.apiUrl(baseUrl, username, password, "get_series")) { stream ->
                        val list = mutableListOf<VodSeries>()
                        streamJsonArray<SeriesDto>(stream) { dto ->
                            val id = dto.seriesId.asText() ?: return@streamJsonArray
                            val name = dto.name.asText()?.takeIf { it.isNotBlank() } ?: return@streamJsonArray
                            val backdrop = extractFirstBackdrop(dto.backdropPath)
                            list.add(
                                VodSeries(
                                    seriesId = id,
                                    name = name,
                                    categoryId = dto.categoryId.asText().orEmpty(),
                                    posterUrl = dto.cover.asText()?.takeIf { it.startsWith("http") },
                                    backdropUrl = backdrop,
                                    rating = dto.rating.asText()?.takeIf { it.isNotBlank() && it != "0" },
                                    lastModifiedEpochSec = dto.lastModified.asLong(),
                                    plot = dto.plot.asText()?.takeIf { it.isNotBlank() }?.take(140),
                                    genre = dto.genre.asText()?.takeIf { it.isNotBlank() }?.take(60),
                                    cast = null,
                                    releaseDate = dto.releaseDate.asText()?.takeIf { it.isNotBlank() }
                                )
                            )
                        }
                        list.apply { sortByDescending { it.lastModifiedEpochSec } }
                    }
                }.getOrDefault(emptyList())
            }
        }

        XtreamVodCatalogPart(
            vodCategories = vodCategoriesDeferred.await(),
            vodMovies = vodMoviesDeferred.await(),
            seriesCategories = seriesCategoriesDeferred.await(),
            vodSeries = vodSeriesDeferred.await()
        )
    }

    suspend fun fetchCatalog(
        rawServerUrl: String,
        username: String,
        password: String
    ): XtreamCatalogPayload = coroutineScope {
        val livePart = fetchLiveCatalog(rawServerUrl, username, password)
        val vodPart = fetchVodCatalog(rawServerUrl, username, password)
        XtreamCatalogPayload(
            accountInfo = livePart.accountInfo,
            liveCategories = livePart.liveCategories,
            liveChannels = livePart.liveChannels,
            vodCategories = vodPart.vodCategories,
            vodMovies = vodPart.vodMovies,
            seriesCategories = vodPart.seriesCategories,
            vodSeries = vodPart.vodSeries
        )
    }

    suspend fun fetchChannelEpg(
        rawServerUrl: String,
        username: String,
        password: String,
        streamId: String,
        serverTimezone: String = "UTC",
        catchUpDays: Int = 0,
        nowMs: Long = System.currentTimeMillis()
    ): ChannelEpgData = withContext(Dispatchers.IO) {
        val baseUrl = XtreamUrlBuilder.normalizeServerUrl(rawServerUrl)
        val fullTableUrl = XtreamUrlBuilder.apiUrl(
            baseUrl,
            username,
            password,
            action = "get_simple_data_table",
            extraParams = mapOf("stream_id" to streamId)
        )
        val fullResult = runCatching {
            fetchStream(fullTableUrl) { parseEpgStream(it, serverTimezone, catchUpDays, nowMs) }
        }.getOrNull()

        if (fullResult != null && (fullResult.currentProgram != null || fullResult.catchUpPrograms.isNotEmpty() || fullResult.allPrograms.isNotEmpty())) {
            return@withContext fullResult
        }

        val shortEpgUrl = XtreamUrlBuilder.apiUrl(
            baseUrl,
            username,
            password,
            action = "get_short_epg",
            extraParams = mapOf("stream_id" to streamId, "limit" to "20")
        )
        runCatching {
            fetchStream(shortEpgUrl) { parseEpgStream(it, serverTimezone, catchUpDays, nowMs) }
        }.getOrDefault(fullResult ?: ChannelEpgData())
    }

    suspend fun fetchVodInfo(
        rawServerUrl: String,
        username: String,
        password: String,
        movie: VodMovie
    ): VodMovie = withContext(Dispatchers.IO) {
        val baseUrl = XtreamUrlBuilder.normalizeServerUrl(rawServerUrl)
        val url = XtreamUrlBuilder.apiUrl(
            baseUrl,
            username,
            password,
            action = "get_vod_info",
            extraParams = mapOf("vod_id" to movie.providerStreamId)
        )
        runCatching {
            fetchStream(url) { stream ->
                val dto = json.decodeFromStream<VodInfoResponseDto>(stream)
                val info = dto.info
                val backdrop = extractFirstBackdrop(info?.backdropPath)
                movie.copy(
                    posterUrl = info?.movieImage.asText()?.takeIf { it.startsWith("http") } ?: movie.posterUrl,
                    backdropUrl = backdrop ?: movie.backdropUrl,
                    plot = info?.plot.asText()?.takeIf { it.isNotBlank() } ?: movie.plot,
                    genre = info?.genre.asText()?.takeIf { it.isNotBlank() } ?: movie.genre,
                    director = info?.director.asText()?.takeIf { it.isNotBlank() } ?: movie.director,
                    cast = info?.cast.asText()?.takeIf { it.isNotBlank() } ?: movie.cast,
                    duration = info?.duration.asText()?.takeIf { it.isNotBlank() } ?: movie.duration,
                    releaseDate = info?.releaseDate.asText()?.takeIf { it.isNotBlank() } ?: movie.releaseDate,
                    rating = info?.rating.asText()?.takeIf { it.isNotBlank() && it != "0" } ?: movie.rating,
                    containerExtension = dto.movieData?.containerExtension.asText()?.takeIf { it.isNotBlank() }
                        ?: movie.containerExtension
                )
            }
        }.getOrDefault(movie)
    }

    suspend fun fetchSeriesInfo(
        rawServerUrl: String,
        username: String,
        password: String,
        series: VodSeries
    ): SeriesDetails = withContext(Dispatchers.IO) {
        val baseUrl = XtreamUrlBuilder.normalizeServerUrl(rawServerUrl)
        val url = XtreamUrlBuilder.apiUrl(
            baseUrl,
            username,
            password,
            action = "get_series_info",
            extraParams = mapOf("series_id" to series.providerSeriesId)
        )
        fetchStream(url) { stream ->
            val dto = json.decodeFromStream<SeriesInfoResponseDto>(stream)
            val info = dto.info
            val enrichedSeries = series.copy(
                posterUrl = info?.cover.asText()?.takeIf { it.startsWith("http") } ?: series.posterUrl,
                backdropUrl = extractFirstBackdrop(info?.backdropPath) ?: series.backdropUrl,
                plot = info?.plot.asText()?.takeIf { it.isNotBlank() } ?: series.plot,
                genre = info?.genre.asText()?.takeIf { it.isNotBlank() } ?: series.genre,
                cast = info?.cast.asText()?.takeIf { it.isNotBlank() } ?: series.cast,
                rating = info?.rating.asText()?.takeIf { it.isNotBlank() && it != "0" } ?: series.rating,
                releaseDate = info?.releaseDate.asText()?.takeIf { it.isNotBlank() } ?: series.releaseDate
            )

            val seasonsMap = sortedMapOf<Int, List<SeriesEpisode>>()
            val episodesElement = dto.episodes
            if (episodesElement is JsonObject) {
                for ((seasonKey, seasonValue) in episodesElement) {
                    val seasonNum = seasonKey.toIntOrNull() ?: continue
                    val arr = seasonValue as? JsonArray ?: continue
                    val parsedEpisodes = arr.mapNotNull { elem ->
                        runCatching { json.decodeFromJsonElement<SeriesEpisodeDto>(elem) }
                            .getOrNull()
                            ?.let { epDto ->
                                val epId = epDto.id.asText() ?: return@let null
                                val epNum = epDto.episodeNum.asInt()
                                val title = epDto.title.asText()?.takeIf { it.isNotBlank() } ?: "Episode $epNum"
                                SeriesEpisode(
                                    id = XtreamCatalogMerger.scopedId(series.accountId, epId),
                                    seasonNumber = epDto.season.asInt().takeIf { it > 0 } ?: seasonNum,
                                    episodeNumber = epNum,
                                    title = title,
                                    plot = epDto.info?.plot.asText()?.takeIf { it.isNotBlank() },
                                    imageUrl = epDto.info?.movieImage.asText()?.takeIf { it.startsWith("http") },
                                    durationSec = epDto.info?.durationSecs.asLong(),
                                    containerExtension = epDto.containerExtension.asText()?.takeIf { it.isNotBlank() }
                                        ?: "mp4",
                                    accountId = series.accountId,
                                    rawId = epId
                                )
                            }
                    }.sortedBy { it.episodeNumber }
                    if (parsedEpisodes.isNotEmpty()) {
                        seasonsMap[seasonNum] = parsedEpisodes
                    }
                }
            }
            SeriesDetails(series = enrichedSeries, seasons = seasonsMap)
        }
    }

    internal fun parseAuthStream(inputStream: InputStream): XtreamAccountInfo {
        val response = json.decodeFromStream<AuthResponseDto>(inputStream)
        val user = response.userInfo ?: throw IOException("Missing user_info in Xtream response")
        val authValue = user.auth.asInt()
        if (authValue != 1) {
            val msg = user.message.asText()?.takeIf { it.isNotBlank() } ?: "Invalid Xtream credentials"
            throw IOException(msg)
        }
        val server = response.serverInfo
        val timezone = server?.timezone.asText()?.takeIf { it.isNotBlank() } ?: "UTC"
        val serverTimeNow = server?.timestampNow.asLong()
        val offsetSec = if (serverTimeNow > 0L) {
            serverTimeNow - (System.currentTimeMillis() / 1000L)
        } else {
            0L
        }
        return XtreamAccountInfo(
            username = user.username.asText().orEmpty(),
            status = user.status.asText()?.takeIf { it.isNotBlank() } ?: "Active",
            expDateEpochSec = user.expDate.asLong().takeIf { it > 0L },
            activeConnections = user.activeCons.asInt(),
            maxConnections = user.maxConnections.asInt().coerceAtLeast(1),
            serverTimezone = timezone,
            serverTimeOffsetSec = offsetSec
        )
    }

    internal fun parseEpgStream(
        inputStream: InputStream,
        serverTimezone: String,
        catchUpDays: Int,
        nowMs: Long
    ): ChannelEpgData {
        val response = json.decodeFromStream<EpgResponseDto>(inputStream)
        val zone = runCatching { ZoneId.of(serverTimezone.ifBlank { "UTC" }) }.getOrDefault(ZoneId.of("UTC"))
        val catchUpWindowMs = catchUpDays.coerceAtLeast(0).toLong() * 86_400_000L

        val programs = response.epgListings.orEmpty().mapNotNull { dto ->
            val rawTitle = XtreamUrlBuilder.decodeXtreamText(dto.title.asText())
            if (rawTitle.isBlank()) return@mapNotNull null
            val startRaw = dto.start.asText()
            val endRaw = dto.end.asText()
            val startMs = dto.startTimestamp.asLong().takeIf { it > 0L }?.times(1000L)
                ?: parseRawDateTimeMs(startRaw, zone)
                ?: return@mapNotNull null
            val endMs = dto.stopTimestamp.asLong().takeIf { it > 0L }?.times(1000L)
                ?: parseRawDateTimeMs(endRaw, zone)
                ?: (startMs + 3_600_000L)
            val hasArchive = dto.hasArchive.asInt() > 0 ||
                (catchUpWindowMs > 0L && startMs <= nowMs && (nowMs - startMs) <= catchUpWindowMs)
            EpgProgram(
                id = dto.id.asText() ?: "${startMs}_$rawTitle",
                title = rawTitle,
                description = XtreamUrlBuilder.decodeXtreamText(dto.description.asText()),
                startTimeMs = startMs,
                endTimeMs = maxOf(endMs, startMs + 60_000L),
                startRaw = startRaw,
                hasArchive = hasArchive
            )
        }.sortedBy { it.startTimeMs }

        val current = programs.firstOrNull { it.isLiveAt(nowMs) }
        val next = programs.firstOrNull { it.startTimeMs >= (current?.endTimeMs ?: nowMs) }
        val catchUp = programs
            .filter { it.startTimeMs <= nowMs && (it.hasArchive || (catchUpWindowMs > 0L && (nowMs - it.startTimeMs) <= catchUpWindowMs)) }
            .sortedByDescending { it.startTimeMs }
            .take(MAX_CATCHUP_PROGRAMS)

        return ChannelEpgData(
            currentProgram = current,
            nextProgram = next,
            catchUpPrograms = catchUp,
            allPrograms = programs
        )
    }

    private fun parseRawDateTimeMs(raw: String?, zone: ZoneId): Long? {
        val text = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            LocalDateTime.parse(text, rawDateTimeFormatter).atZone(zone).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun extractFirstBackdrop(element: JsonElement?): String? {
        return when (element) {
            is JsonPrimitive -> element.contentOrNull?.takeIf { it.startsWith("http") }
            is JsonArray -> element.firstOrNull()?.let { first ->
                (first as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("http") }
            }
            else -> null
        }
    }

    private inline fun <reified T> streamJsonArray(
        inputStream: InputStream,
        onItem: (T) -> Unit
    ) {
        val pushback = PushbackInputStream(BufferedInputStream(inputStream, 16 * 1024), 8)
        val firstChar = peekFirstNonWhitespace(pushback) ?: return
        if (firstChar != '[') return
        val seq = json.decodeToSequence<T>(pushback, DecodeSequenceMode.ARRAY_WRAPPED)
        for (item in seq) {
            onItem(item)
        }
    }

    private fun peekFirstNonWhitespace(input: PushbackInputStream): Char? {
        val buf = mutableListOf<Int>()
        while (buf.size < 8) {
            val b = input.read()
            if (b == -1) break
            buf.add(b)
            val c = b.toChar()
            if (!c.isWhitespace()) {
                for (i in buf.indices.reversed()) {
                    input.unread(buf[i])
                }
                return c
            }
        }
        for (i in buf.indices.reversed()) {
            input.unread(buf[i])
        }
        return null
    }

    private fun <T> fetchStream(url: String, parser: (InputStream) -> T): T {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} from Xtream server")
            }
            val body = resp.body ?: throw IOException("Empty response body from Xtream server")
            return body.byteStream().use(parser)
        }
    }

    private fun JsonPrimitive?.asText(): String? = this?.contentOrNull?.trim()
    private fun JsonPrimitive?.asInt(): Int = asText()?.toDoubleOrNull()?.toInt() ?: 0
    private fun JsonPrimitive?.asLong(): Long = asText()?.toDoubleOrNull()?.toLong() ?: 0L

    @Serializable
    private data class AuthResponseDto(
        @SerialName("user_info") val userInfo: UserInfoDto? = null,
        @SerialName("server_info") val serverInfo: ServerInfoDto? = null
    )

    @Serializable
    private data class UserInfoDto(
        val username: JsonPrimitive? = null,
        val status: JsonPrimitive? = null,
        val auth: JsonPrimitive? = null,
        val message: JsonPrimitive? = null,
        @SerialName("exp_date") val expDate: JsonPrimitive? = null,
        @SerialName("active_cons") val activeCons: JsonPrimitive? = null,
        @SerialName("max_connections") val maxConnections: JsonPrimitive? = null
    )

    @Serializable
    private data class ServerInfoDto(
        val timezone: JsonPrimitive? = null,
        @SerialName("timestamp_now") val timestampNow: JsonPrimitive? = null
    )

    @Serializable
    private data class CategoryDto(
        @SerialName("category_id") val categoryId: JsonPrimitive? = null,
        @SerialName("category_name") val categoryName: JsonPrimitive? = null
    )

    @Serializable
    private data class LiveStreamDto(
        val num: JsonPrimitive? = null,
        val name: JsonPrimitive? = null,
        @SerialName("stream_id") val streamId: JsonPrimitive? = null,
        @SerialName("stream_icon") val streamIcon: JsonPrimitive? = null,
        @SerialName("epg_channel_id") val epgChannelId: JsonPrimitive? = null,
        @SerialName("category_id") val categoryId: JsonPrimitive? = null,
        @SerialName("tv_archive") val tvArchive: JsonPrimitive? = null,
        @SerialName("tv_archive_duration") val tvArchiveDuration: JsonPrimitive? = null
    )

    @Serializable
    private data class VodStreamDto(
        val name: JsonPrimitive? = null,
        @SerialName("stream_id") val streamId: JsonPrimitive? = null,
        @SerialName("stream_icon") val streamIcon: JsonPrimitive? = null,
        val rating: JsonPrimitive? = null,
        val added: JsonPrimitive? = null,
        @SerialName("category_id") val categoryId: JsonPrimitive? = null,
        @SerialName("container_extension") val containerExtension: JsonPrimitive? = null
    )

    @Serializable
    private data class SeriesDto(
        val name: JsonPrimitive? = null,
        @SerialName("series_id") val seriesId: JsonPrimitive? = null,
        val cover: JsonPrimitive? = null,
        val plot: JsonPrimitive? = null,
        val cast: JsonPrimitive? = null,
        val genre: JsonPrimitive? = null,
        @SerialName("releaseDate") val releaseDate: JsonPrimitive? = null,
        @SerialName("last_modified") val lastModified: JsonPrimitive? = null,
        val rating: JsonPrimitive? = null,
        @SerialName("backdrop_path") val backdropPath: JsonElement? = null,
        @SerialName("category_id") val categoryId: JsonPrimitive? = null
    )

    @Serializable
    private data class EpgResponseDto(
        @SerialName("epg_listings") val epgListings: List<EpgListingDto>? = null
    )

    @Serializable
    private data class EpgListingDto(
        val id: JsonPrimitive? = null,
        val title: JsonPrimitive? = null,
        val description: JsonPrimitive? = null,
        val start: JsonPrimitive? = null,
        val end: JsonPrimitive? = null,
        @SerialName("start_timestamp") val startTimestamp: JsonPrimitive? = null,
        @SerialName("stop_timestamp") val stopTimestamp: JsonPrimitive? = null,
        @SerialName("has_archive") val hasArchive: JsonPrimitive? = null
    )

    @Serializable
    private data class VodInfoResponseDto(
        val info: VodInfoDto? = null,
        @SerialName("movie_data") val movieData: VodMovieDataDto? = null
    )

    @Serializable
    private data class VodInfoDto(
        @SerialName("movie_image") val movieImage: JsonPrimitive? = null,
        @SerialName("backdrop_path") val backdropPath: JsonElement? = null,
        val plot: JsonPrimitive? = null,
        val genre: JsonPrimitive? = null,
        val director: JsonPrimitive? = null,
        val cast: JsonPrimitive? = null,
        val duration: JsonPrimitive? = null,
        @SerialName("releasedate") val releaseDate: JsonPrimitive? = null,
        val rating: JsonPrimitive? = null
    )

    @Serializable
    private data class VodMovieDataDto(
        @SerialName("container_extension") val containerExtension: JsonPrimitive? = null
    )

    @Serializable
    private data class SeriesInfoResponseDto(
        val info: SeriesDto? = null,
        val episodes: JsonElement? = null
    )

    @Serializable
    private data class SeriesEpisodeDto(
        val id: JsonPrimitive? = null,
        @SerialName("episode_num") val episodeNum: JsonPrimitive? = null,
        val title: JsonPrimitive? = null,
        val season: JsonPrimitive? = null,
        @SerialName("container_extension") val containerExtension: JsonPrimitive? = null,
        val info: EpisodeInfoDto? = null
    )

    @Serializable
    private data class EpisodeInfoDto(
        val plot: JsonPrimitive? = null,
        @SerialName("movie_image") val movieImage: JsonPrimitive? = null,
        @SerialName("duration_secs") val durationSecs: JsonPrimitive? = null
    )

    companion object {
        const val USER_AGENT = "XtreamTVLauncher/1.0"
        private const val MAX_CATCHUP_PROGRAMS = 60
        private val rawDateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        fun defaultClient(): OkHttpClient = AppHttpClient.shared.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}

package com.xtreamtv.launcher.data.xtream

import android.content.Context
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.MediaCategoryKind
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.XtreamAccountInfo
import com.xtreamtv.launcher.data.model.XtreamCatalogPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class CatalogCacheRepository(private val cacheFile: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun load(serverUrl: String, username: String): XtreamCatalogPayload? =
        loadFromFile(cacheFile, serverUrl, username)

    suspend fun loadForAccount(accountId: String, serverUrl: String, username: String): XtreamCatalogPayload? =
        loadFromFile(fileForAccount(accountId), serverUrl, username)

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun loadFromFile(
        targetFile: File,
        serverUrl: String,
        username: String
    ): XtreamCatalogPayload? = withContext(Dispatchers.IO) {
        if (!targetFile.exists()) return@withContext null
        val key = cacheKey(serverUrl, username)
        if (key.isBlank()) return@withContext null

        runCatching {
            val snap = BufferedInputStream(FileInputStream(targetFile), 32 * 1024).use { bis ->
                json.decodeFromStream<CachedCatalog>(bis)
            }
            if (snap.key != key) return@withContext null
            XtreamCatalogPayload(
                accountInfo = XtreamAccountInfo(
                    username = snap.account.username,
                    status = snap.account.status,
                    expDateEpochSec = snap.account.expDateEpochSec,
                    activeConnections = snap.account.activeConnections,
                    maxConnections = snap.account.maxConnections,
                    serverTimezone = snap.account.serverTimezone,
                    serverTimeOffsetSec = snap.account.serverTimeOffsetSec
                ),
                liveCategories = snap.liveCategories.map { MediaCategory(it.id, it.name, MediaCategoryKind.LIVE) },
                liveChannels = snap.liveChannels.map {
                    LiveChannel(
                        streamId = it.streamId,
                        number = it.number,
                        name = it.name,
                        logoUrl = it.logoUrl,
                        categoryId = it.categoryId,
                        epgChannelId = it.epgChannelId,
                        hasCatchUp = it.hasCatchUp,
                        catchUpDays = it.catchUpDays
                    )
                },
                vodCategories = snap.vodCategories.map { MediaCategory(it.id, it.name, MediaCategoryKind.VOD) },
                vodMovies = snap.vodMovies.map {
                    VodMovie(
                        streamId = it.streamId,
                        name = it.name,
                        categoryId = it.categoryId,
                        posterUrl = it.posterUrl,
                        rating = it.rating,
                        addedEpochSec = it.addedEpochSec,
                        containerExtension = it.containerExtension
                    )
                },
                seriesCategories = snap.seriesCategories.map { MediaCategory(it.id, it.name, MediaCategoryKind.SERIES) },
                vodSeries = snap.vodSeries.map {
                    VodSeries(
                        seriesId = it.seriesId,
                        name = it.name,
                        categoryId = it.categoryId,
                        posterUrl = it.posterUrl,
                        backdropUrl = it.backdropUrl,
                        rating = it.rating,
                        lastModifiedEpochSec = it.lastModifiedEpochSec,
                        plot = it.plot,
                        genre = it.genre,
                        cast = it.cast,
                        releaseDate = it.releaseDate
                    )
                }
            )
        }.getOrNull()
    }

    suspend fun save(serverUrl: String, username: String, payload: XtreamCatalogPayload) =
        saveToFile(cacheFile, serverUrl, username, payload)

    suspend fun saveForAccount(accountId: String, serverUrl: String, username: String, payload: XtreamCatalogPayload) =
        saveToFile(fileForAccount(accountId), serverUrl, username, payload)

    suspend fun deleteForAccount(accountId: String) = withContext(Dispatchers.IO) {
        runCatching { fileForAccount(accountId).delete() }
        Unit
    }

    private suspend fun saveToFile(
        targetFile: File,
        serverUrl: String,
        username: String,
        payload: XtreamCatalogPayload
    ) = withContext(Dispatchers.IO) {
        val key = cacheKey(serverUrl, username)
        if (key.isBlank()) return@withContext
        runCatching {
            val snap = CachedCatalog(
                key = key,
                savedAtMs = System.currentTimeMillis(),
                account = CachedAccount(
                    username = payload.accountInfo.username,
                    status = payload.accountInfo.status,
                    expDateEpochSec = payload.accountInfo.expDateEpochSec,
                    activeConnections = payload.accountInfo.activeConnections,
                    maxConnections = payload.accountInfo.maxConnections,
                    serverTimezone = payload.accountInfo.serverTimezone,
                    serverTimeOffsetSec = payload.accountInfo.serverTimeOffsetSec
                ),
                liveCategories = payload.liveCategories.map { CachedCategory(it.id, it.name) },
                liveChannels = payload.liveChannels.map {
                    CachedLiveChannel(
                        streamId = it.streamId,
                        number = it.number,
                        name = it.name,
                        logoUrl = it.logoUrl,
                        categoryId = it.categoryId,
                        epgChannelId = it.epgChannelId,
                        hasCatchUp = it.hasCatchUp,
                        catchUpDays = it.catchUpDays
                    )
                },
                vodCategories = payload.vodCategories.map { CachedCategory(it.id, it.name) },
                vodMovies = payload.vodMovies.map {
                    CachedMovie(
                        streamId = it.streamId,
                        name = it.name,
                        categoryId = it.categoryId,
                        posterUrl = it.posterUrl,
                        rating = it.rating,
                        addedEpochSec = it.addedEpochSec,
                        containerExtension = it.containerExtension
                    )
                },
                seriesCategories = payload.seriesCategories.map { CachedCategory(it.id, it.name) },
                vodSeries = payload.vodSeries.map {
                    CachedSeries(
                        seriesId = it.seriesId,
                        name = it.name,
                        categoryId = it.categoryId,
                        posterUrl = it.posterUrl,
                        backdropUrl = it.backdropUrl,
                        rating = it.rating,
                        lastModifiedEpochSec = it.lastModifiedEpochSec,
                        plot = it.plot,
                        genre = it.genre,
                        cast = it.cast,
                        releaseDate = it.releaseDate
                    )
                }
            )
            val parent = targetFile.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
            @OptIn(ExperimentalSerializationApi::class)
            BufferedOutputStream(FileOutputStream(tmp), 32 * 1024).use { bos ->
                json.encodeToStream(snap, bos)
                bos.flush()
            }
            if (targetFile.exists()) targetFile.delete()
            tmp.renameTo(targetFile)
        }
    }

    private fun fileForAccount(accountId: String): File {
        if (XtreamCatalogMerger.isPrimaryAccountId(accountId)) return cacheFile
        val safeId = accountId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(cacheFile.parentFile, "xtream_catalog_cache_$safeId.json")
    }

    private fun cacheKey(serverUrl: String, username: String): String {
        val norm = XtreamUrlBuilder.normalizeServerUrl(serverUrl)
        val user = username.trim()
        if (norm.isBlank() || user.isBlank()) return ""
        return "$norm|$user"
    }

    /**
     * Never persist ephemeral localhost/127.0.0.1 reverse-proxy URLs created by
     * EmbeddedTailscaleManager; each app process binds a new random port.
     */
    private fun sanitizeStreamUrl(url: String): String {
        if (url.isBlank()) return ""
        val lower = url.lowercase()
        return if (lower.startsWith("http://127.0.0.1:") ||
            lower.startsWith("http://localhost:") ||
            lower.startsWith("https://127.0.0.1:") ||
            lower.startsWith("https://localhost:")
        ) {
            ""
        } else {
            url
        }
    }

    @Serializable
    private data class CachedCatalog(
        val key: String = "",
        val savedAtMs: Long = 0L,
        val account: CachedAccount = CachedAccount(),
        val liveCategories: List<CachedCategory> = emptyList(),
        val liveChannels: List<CachedLiveChannel> = emptyList(),
        val vodCategories: List<CachedCategory> = emptyList(),
        val vodMovies: List<CachedMovie> = emptyList(),
        val seriesCategories: List<CachedCategory> = emptyList(),
        val vodSeries: List<CachedSeries> = emptyList()
    )

    @Serializable
    private data class CachedAccount(
        val username: String = "",
        val status: String = "",
        val expDateEpochSec: Long? = null,
        val activeConnections: Int = 0,
        val maxConnections: Int = 1,
        val serverTimezone: String = "UTC",
        val serverTimeOffsetSec: Long = 0L
    )

    @Serializable
    private data class CachedCategory(val id: String = "", val name: String = "")

    @Serializable
    private data class CachedLiveChannel(
        val streamId: String = "",
        val number: String = "",
        val name: String = "",
        val logoUrl: String? = null,
        val categoryId: String = "",
        val epgChannelId: String? = null,
        val hasCatchUp: Boolean = false,
        val catchUpDays: Int = 0
    )

    @Serializable
    private data class CachedMovie(
        val streamId: String = "",
        val name: String = "",
        val categoryId: String = "",
        val posterUrl: String? = null,
        val rating: String? = null,
        val addedEpochSec: Long = 0L,
        val containerExtension: String = "mp4"
    )

    @Serializable
    private data class CachedSeries(
        val seriesId: String = "",
        val name: String = "",
        val categoryId: String = "",
        val posterUrl: String? = null,
        val backdropUrl: String? = null,
        val rating: String? = null,
        val lastModifiedEpochSec: Long = 0L,
        val plot: String? = null,
        val genre: String? = null,
        val cast: String? = null,
        val releaseDate: String? = null
    )

    companion object {
        private const val CACHE_FILE_NAME = "xtream_catalog_cache.json"

        fun forContext(context: Context): CatalogCacheRepository =
            CatalogCacheRepository(File(context.applicationContext.cacheDir, CACHE_FILE_NAME))
    }
}

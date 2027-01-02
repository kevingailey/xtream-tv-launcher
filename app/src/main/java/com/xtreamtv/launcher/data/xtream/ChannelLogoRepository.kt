package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.network.AppHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/**
 * Thread-safe bounded LRU repository for channel logo images served by the local web remote.
 * Capped at 100 entries / 2 MB total to protect 32-bit ARMv7 memory headroom.
 */
class ChannelLogoRepository(
    private val maxEntries: Int = 100,
    private val maxBytes: Int = 2 * 1024 * 1024
) {
    private val lock = Any()
    private var cacheBytes = 0
    private val cache = object : LinkedHashMap<String, Pair<ByteArray, String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<ByteArray, String>>?): Boolean {
            if (eldest != null && (size > maxEntries || cacheBytes > maxBytes)) {
                cacheBytes -= eldest.value.first.size
                return true
            }
            return false
        }
    }

    fun clear() {
        synchronized(lock) {
            cache.clear()
            cacheBytes = 0
        }
    }

    suspend fun fetchLogo(
        streamId: String,
        rawUrl: String,
        tailnetProxyAddr: String?
    ): Pair<ByteArray, String>? = withContext(Dispatchers.IO) {
        val cleanId = streamId.trim()
        val cleanUrl = rawUrl.trim()
        if (cleanId.isBlank() ||
            (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true))
        ) {
            return@withContext null
        }
        synchronized(lock) {
            cache[cleanId]?.let { return@withContext it }
        }

        val builder = AppHttpClient.shared.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
        if (!tailnetProxyAddr.isNullOrBlank() && !cleanUrl.contains("127.0.0.1") && !cleanUrl.contains("localhost")) {
            val host = tailnetProxyAddr.substringBefore(':').trim()
            val port = tailnetProxyAddr.substringAfter(':', "").toIntOrNull()
            if (host.isNotBlank() && port != null && port in 1..65535) {
                builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)))
            }
        }
        val req = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", XtreamApi.USER_AGENT)
            .get()
            .build()
        val fetched = runCatching {
            builder.build().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val maxSingleLogoBytes = 512 * 1024
                if (body.contentLength() > maxSingleLogoBytes) return@use null
                val bytes = body.bytes()
                if (bytes.isEmpty() || bytes.size > maxSingleLogoBytes) return@use null
                val ct = detectImageContentType(resp.header("Content-Type"), bytes) ?: return@use null
                bytes to ct
            }
        }.getOrNull() ?: return@withContext null

        synchronized(lock) {
            val prev = cache.remove(cleanId)
            if (prev != null) cacheBytes -= prev.first.size
            cache[cleanId] = fetched
            cacheBytes += fetched.first.size
            while (cache.size > maxEntries || cacheBytes > maxBytes) {
                val it = cache.entries.iterator()
                if (!it.hasNext()) break
                val eldest = it.next()
                cacheBytes -= eldest.value.first.size
                it.remove()
            }
        }
        fetched
    }

    private fun detectImageContentType(header: String?, bytes: ByteArray): String? {
        val clean = header?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        if (clean.startsWith("image/")) return clean
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        ) return "image/png"
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        ) return "image/jpeg"
        if (bytes.size >= 4 &&
            bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()
        ) return "image/gif"
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) return "image/webp"
        val head = bytes.copyOfRange(0, minOf(bytes.size, 64)).toString(Charsets.UTF_8).trimStart()
        if (head.startsWith("<svg") || head.startsWith("<?xml")) return "image/svg+xml"
        return null
    }
}

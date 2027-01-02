package com.xtreamtv.launcher.data.cast

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

data class CachedCastMedia(
    val token: String,
    val file: File,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

class CastMediaCache(cacheRootDir: File) {

    private val mediaDir = File(cacheRootDir, "cast_media")
    private val lock = Any()
    private val clearGeneration = AtomicLong(0L)

    @Volatile
    private var activeMedia: CachedCastMedia? = null

    fun saveFromStream(
        input: InputStream,
        contentLength: Long,
        rawFileName: String,
        rawMimeType: String
    ): Result<CachedCastMedia> {
        if (contentLength <= 0L) {
            return Result.failure(IllegalArgumentException("Upload is empty"))
        }
        if (contentLength > MAX_UPLOAD_BYTES) {
            return Result.failure(
                IllegalArgumentException("File exceeds ${MAX_UPLOAD_BYTES / (1024L * 1024L)} MB limit")
            )
        }
        val gen = clearGeneration.get()
        if (!mediaDir.exists() && !mediaDir.mkdirs()) {
            return Result.failure(IOException("Could not create cast media cache directory"))
        }

        val cleanName = sanitizeFileName(rawFileName)
        val ext = cleanName.substringAfterLast('.', "").lowercase(Locale.US).take(8)
        val token = UUID.randomUUID().toString().replace("-", "")
        val targetFile = File(mediaDir, if (ext.isNotBlank()) "upload_$token.$ext" else "upload_$token.bin")
        val mime = rawMimeType.trim().substringBefore(';').lowercase(Locale.US)
            .takeIf { it.startsWith("video/") || it.startsWith("audio/") }
            ?: CastUrlRouter.guessMimeType(cleanName)
            ?: "video/mp4"

        // Stream outside lock so Main-thread clear()/stopCasting() never ANRs during a large upload.
        return runCatching {
            var total = 0L
            val buf = ByteArray(BUFFER_BYTES)
            FileOutputStream(targetFile).use { fos ->
                while (total < contentLength) {
                    val toRead = minOf(buf.size.toLong(), contentLength - total).toInt()
                    val read = input.read(buf, 0, toRead)
                    if (read == -1) break
                    fos.write(buf, 0, read)
                    total += read
                }
                fos.flush()
            }
            if (total <= 0L) {
                throw IOException("Uploaded file contained no data")
            }
            if (total < contentLength) {
                throw IOException("Incomplete upload ($total / $contentLength bytes)")
            }
            val created = CachedCastMedia(
                token = token,
                file = targetFile,
                fileName = cleanName,
                mimeType = mime,
                sizeBytes = total
            )
            synchronized(lock) {
                if (clearGeneration.get() != gen) {
                    throw IOException("Upload cancelled")
                }
                val prev = activeMedia
                activeMedia = created
                if (prev != null && prev.file.canonicalPath != targetFile.canonicalPath) {
                    runCatching { prev.file.delete() }
                }
            }
            created
        }.onFailure {
            runCatching { targetFile.delete() }
        }
    }

    fun getByToken(token: String): CachedCastMedia? {
        if (token.isBlank() || token.contains('/') || token.contains('\\')) return null
        val cur = activeMedia ?: return null
        return if (cur.token == token && cur.file.isFile) cur else null
    }

    fun clear() {
        clearGeneration.incrementAndGet()
        synchronized(lock) {
            clearLocked()
        }
    }

    private fun clearLocked() {
        activeMedia = null
        if (mediaDir.exists()) {
            mediaDir.listFiles()?.forEach { f ->
                if (f.isFile) runCatching { f.delete() }
            }
        }
    }

    companion object {
        const val MAX_UPLOAD_BYTES: Long = 150L * 1024L * 1024L
        private const val BUFFER_BYTES = 64 * 1024

        private fun sanitizeFileName(raw: String): String {
            val base = raw.trim().substringAfterLast('/').substringAfterLast('\\')
            val cleaned = base.replace(Regex("""[^A-Za-z0-9._\- ]"""), "_").trim()
            return cleaned.take(96).ifBlank { "Cast Video.mp4" }
        }
    }
}

package com.xtreamtv.launcher.data.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * On-demand 640x360 JPEG video frame grabber for Live X-Ray and visual assistant queries.
 * Primary path uses Android PixelCopy on the ExoPlayer SurfaceView (zero su, clean video without
 * HUD/captions). Falls back to root screencap with inSampleSize downsampling when unavailable.
 */
object VideoFrameGrabber {
    private const val TAG = "VideoFrameGrabber"
    const val DEFAULT_WIDTH = 640
    const val DEFAULT_HEIGHT = 360
    const val DEFAULT_JPEG_QUALITY = 72
    const val RING_WIDTH = 512
    const val RING_HEIGHT = 288
    const val RING_JPEG_QUALITY = 65
    private const val MAX_RING_STORE_BYTES = 128 * 1024

    @Volatile
    private var surfaceRef: WeakReference<SurfaceView>? = null
    private val captureInFlight = AtomicBoolean(false)
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val bitmapLock = Any()
    private val captureMutex = Mutex()
    private var cachedBitmap: Bitmap? = null
    private var cachedWidth = 0
    private var cachedHeight = 0

    private fun obtainBitmap(width: Int, height: Int): Bitmap? = synchronized(bitmapLock) {
        val existing = cachedBitmap
        if (existing != null && !existing.isRecycled && cachedWidth == width && cachedHeight == height) {
            return existing
        }
        runCatching { existing?.recycle() }
        cachedBitmap = null
        return try {
            Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565).also {
                cachedBitmap = it
                cachedWidth = width
                cachedHeight = height
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to allocate PixelCopy bitmap: ${t.message}")
            null
        }
    }

    fun releaseCachedBitmap() = synchronized(bitmapLock) {
        if (!captureInFlight.get()) {
            runCatching { cachedBitmap?.recycle() }
            cachedBitmap = null
            cachedWidth = 0
            cachedHeight = 0
        }
    }

    private val VISUAL_PHRASES = listOf(
        "who is that",
        "who's that",
        "whos that",
        "what's on screen",
        "what is on screen",
        "on my screen",
        "on the screen",
        "on the tv",
        "read the screen",
        "read the ticker",
        "read the chyron",
        "what jersey",
        "what actor",
        "what actress",
        "what team is wearing",
        "what car",
        "what product",
        "look at",
        "what is that",
        "what's that",
        "identify",
        "describe the scene",
        "what am i looking at"
    )

    fun attachSurface(view: SurfaceView?) {
        if (view != null) {
            surfaceRef = WeakReference(view)
        }
    }

    fun detachSurface(view: SurfaceView?) {
        val current = surfaceRef?.get()
        if (view == null || current === view) {
            surfaceRef = null
        }
    }

    fun encodeJpegDataUrl(jpegBytes: ByteArray): String =
        "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpegBytes)

    fun isVisualIntentQuery(rawQuery: String): Boolean {
        val lower = rawQuery.trim().lowercase()
        if (lower.isEmpty()) return false
        return VISUAL_PHRASES.any { lower.contains(it) }
    }

    suspend fun sampleIntoRingBuffer(
        mediaKey: String,
        channelOrTitle: String,
        mediaPosMs: Long
    ): Boolean {
        if (mediaKey.isBlank()) return false
        if (!captureInFlight.compareAndSet(false, true)) return false
        return try {
            val jpegBytes = captureViaPixelCopy(RING_WIDTH, RING_HEIGHT, RING_JPEG_QUALITY) ?: return false
            VideoFrameRingBuffer.record(
                BufferedVideoFrame(
                    timestampMs = System.currentTimeMillis(),
                    mediaKey = mediaKey,
                    channelOrTitle = channelOrTitle,
                    mediaPosMs = mediaPosMs.coerceAtLeast(0L),
                    width = RING_WIDTH,
                    height = RING_HEIGHT,
                    jpegBytes = jpegBytes
                )
            )
        } finally {
            captureInFlight.set(false)
        }
    }

    suspend fun captureRawJpeg(
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
        quality: Int = DEFAULT_JPEG_QUALITY
    ): ByteArray? {
        val pixelCopyJpeg = if (captureInFlight.compareAndSet(false, true)) {
            try {
                captureViaPixelCopy(width, height, quality)
            } finally {
                captureInFlight.set(false)
            }
        } else {
            null
        }
        if (pixelCopyJpeg != null) return pixelCopyJpeg
        return VideoFrameRingBuffer.latest(mediaKey = null, maxAgeMs = 15_000L)?.jpegBytes
    }

    suspend fun captureFrameJpegDataUrl(
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
        quality: Int = DEFAULT_JPEG_QUALITY,
        preferFreshRingMs: Long = 0L,
        mediaKey: String? = null,
        channelOrTitle: String = "",
        allowRingFallback: Boolean = true,
        rootFallbackPng: (suspend () -> Result<ByteArray>)? = null
    ): String? {
        if (preferFreshRingMs > 0L) {
            VideoFrameRingBuffer.latest(mediaKey = mediaKey, maxAgeMs = preferFreshRingMs)?.let { fresh ->
                return encodeJpegDataUrl(fresh.jpegBytes)
            }
        }
        val pixelCopyJpeg = if (captureInFlight.compareAndSet(false, true)) {
            try {
                captureViaPixelCopy(width, height, quality)
            } finally {
                captureInFlight.set(false)
            }
        } else {
            null
        }
        if (pixelCopyJpeg != null) {
            if (!mediaKey.isNullOrBlank() && pixelCopyJpeg.size <= MAX_RING_STORE_BYTES) {
                VideoFrameRingBuffer.record(
                    BufferedVideoFrame(
                        timestampMs = System.currentTimeMillis(),
                        mediaKey = mediaKey,
                        channelOrTitle = channelOrTitle,
                        mediaPosMs = 0L,
                        width = width,
                        height = height,
                        jpegBytes = pixelCopyJpeg
                    )
                )
            }
            return encodeJpegDataUrl(pixelCopyJpeg)
        }
        if (allowRingFallback) {
            VideoFrameRingBuffer.latest(mediaKey = mediaKey, maxAgeMs = 45_000L)?.let { cached ->
                return encodeJpegDataUrl(cached.jpegBytes)
            }
        }
        if (rootFallbackPng != null) {
            val pngBytes = rootFallbackPng().getOrNull() ?: return null
            val fallbackJpeg = downscalePngToJpeg(pngBytes, width, height, quality)
            if (fallbackJpeg != null) {
                return encodeJpegDataUrl(fallbackJpeg)
            }
        }
        return null
    }

    private suspend fun captureViaPixelCopy(width: Int, height: Int, quality: Int): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null
        val sv = surfaceRef?.get() ?: return null
        val surface = sv.holder?.surface ?: return null
        if (!surface.isValid || sv.width <= 0 || sv.height <= 0) return null

        return captureMutex.withLock {
            val bmp = obtainBitmap(width, height) ?: return@withLock null
            val copyResult = withTimeoutOrNull(1_500L) {
                suspendCancellableCoroutine<Int> { cont ->
                    try {
                        PixelCopy.request(
                            sv,
                            bmp,
                            { result ->
                                if (cont.isActive) cont.resume(result)
                            },
                            mainHandler
                        )
                    } catch (t: Throwable) {
                        Log.w(TAG, "PixelCopy.request threw: ${t.message}")
                        if (cont.isActive) cont.resume(PixelCopy.ERROR_UNKNOWN)
                    }
                }
            }
            if (copyResult != PixelCopy.SUCCESS) {
                Log.w(TAG, "PixelCopy failed (result=$copyResult)")
                return@withLock null
            }
            withContext(Dispatchers.IO) {
                ByteArrayOutputStream(48 * 1024).use { out ->
                    if (!bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)) return@withContext null
                    out.toByteArray()
                }
            }
        }
    }

    private suspend fun downscalePngToJpeg(
        pngBytes: ByteArray,
        targetWidth: Int,
        targetHeight: Int,
        quality: Int
    ): ByteArray? = withContext(Dispatchers.IO) {
        var decoded: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 3
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            decoded = BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size, opts) ?: return@withContext null
            val outBmp = if (decoded.width > targetWidth || decoded.height > targetHeight) {
                scaled = Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true)
                scaled
            } else {
                decoded
            }
            ByteArrayOutputStream(48 * 1024).use { out ->
                if (!outBmp.compress(Bitmap.CompressFormat.JPEG, quality, out)) return@withContext null
                out.toByteArray()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Root PNG fallback encode failed: ${t.message}")
            null
        } finally {
            if (scaled != null && scaled !== decoded) scaled?.recycle()
            decoded?.recycle()
        }
    }

    private val supplementalContextRegex = Regex(
        """(?i)\b(?:what(?:'s| is)\s+happening|what\s+did\s+i\s+miss|catch\s+me\s+up|who(?:'s| is)\s+winning|what(?:'s| is)\s+the\s+score|what\s+score|what\s+(?:ad|commercial)|what\s+(?:show|game|movie|channel)\s+is\s+this|read\s+(?:the\s+)?screen|what\s+does\s+(?:it|the\s+screen|that)\s+say)\b"""
    )

    private val recentVisualLookbackRegex = Regex(
        """(?i)\b(?:what\s+was\s+(?:just\s+)?on\s+(?:the\s+)?screen|what\s+did\s+they\s+just\s+show|earlier\s+on\s+(?:the\s+)?screen|a\s+minute\s+ago|a\s+moment\s+ago|seconds\s+ago|before\s+the\s+commercial|what\s+was\s+that\s+(?:graphic|ad|commercial|replay|logo|score|number|chyron|stat|stats|player|jersey|car|product))\b"""
    )

    fun isScreenContextSupplementalQuery(query: String): Boolean {
        val clean = query.trim()
        if (clean.isBlank()) return false
        return supplementalContextRegex.containsMatchIn(clean)
    }

    fun isRecentVisualLookbackQuery(query: String): Boolean {
        val clean = query.trim()
        if (clean.isBlank()) return false
        return recentVisualLookbackRegex.containsMatchIn(clean)
    }
}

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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.Base64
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

    @Volatile
    private var surfaceRef: WeakReference<SurfaceView>? = null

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

    suspend fun captureFrameJpegDataUrl(
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
        quality: Int = DEFAULT_JPEG_QUALITY,
        rootFallbackPng: (suspend () -> Result<ByteArray>)? = null
    ): String? {
        val pixelCopyJpeg = captureViaPixelCopy(width, height, quality)
        if (pixelCopyJpeg != null) {
            return encodeJpegDataUrl(pixelCopyJpeg)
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

        val bmp = try {
            Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to allocate PixelCopy bitmap: ${t.message}")
            return null
        }

        return try {
            val copyResult = withTimeoutOrNull(1_500L) {
                suspendCancellableCoroutine<Int> { cont ->
                    try {
                        PixelCopy.request(
                            sv,
                            bmp,
                            { result ->
                                if (cont.isActive) cont.resume(result)
                            },
                            Handler(Looper.getMainLooper())
                        )
                    } catch (t: Throwable) {
                        Log.w(TAG, "PixelCopy.request threw: ${t.message}")
                        if (cont.isActive) cont.resume(PixelCopy.ERROR_UNKNOWN)
                    }
                }
            }
            if (copyResult != PixelCopy.SUCCESS) {
                Log.w(TAG, "PixelCopy failed (result=$copyResult)")
                return null
            }
            withContext(Dispatchers.IO) {
                ByteArrayOutputStream(48 * 1024).use { out ->
                    if (!bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)) return@withContext null
                    out.toByteArray()
                }
            }
        } finally {
            bmp.recycle()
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
}

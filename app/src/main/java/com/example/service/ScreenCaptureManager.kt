package com.example.service

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display

private const val TAG = "ScreenCaptureManager"

object ScreenCaptureManager {
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null

    @Volatile
    private var latestFrame: Bitmap? = null

    @Volatile
    private var overrideTestFrame: Bitmap? = null

    fun setTestFrame(bitmap: Bitmap?) {
        overrideTestFrame = bitmap
    }

    fun getCurrentFrame(): Bitmap? = latestFrame ?: overrideTestFrame

    fun startProjection(context: Context, resultCode: Int, data: Intent): Boolean {
        return try {
            stopProjection()
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mgr.getMediaProjection(resultCode, data) ?: return false
            mediaProjection = projection

            val displayManager = context.getSystemService(DisplayManager::class.java)
            val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display?.getRealMetrics(metrics)
            val width = (metrics.widthPixels / 2).coerceIn(360, 1080)
            val height = (metrics.heightPixels / 2).coerceIn(640, 1920)
            val density = metrics.densityDpi.coerceAtLeast(160)

            handlerThread = HandlerThread("MacroCaptureThread").apply { start() }
            handler = Handler(handlerThread!!.looper)

            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopProjection()
                }
            }, handler)

            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).apply {
                setOnImageAvailableListener({ reader ->
                    val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                    try {
                        val plane = image.planes[0]
                        val buffer = plane.buffer
                        val pixelStride = plane.pixelStride
                        val rowStride = plane.rowStride
                        val rowPadding = rowStride - pixelStride * image.width
                        val rawBitmap = Bitmap.createBitmap(
                            image.width + rowPadding / pixelStride,
                            image.height,
                            Bitmap.Config.ARGB_8888
                        )
                        rawBitmap.copyPixelsFromBuffer(buffer)
                        val cropped = if (rawBitmap.width != image.width) {
                            Bitmap.createBitmap(rawBitmap, 0, 0, image.width, image.height).also {
                                rawBitmap.recycle()
                            }
                        } else {
                            rawBitmap
                        }
                        latestFrame = cropped
                    } catch (e: Exception) {
                        Log.w(TAG, "Frame capture conversion failed", e)
                    } finally {
                        image.close()
                    }
                }, handler)
            }

            virtualDisplay = projection.createVirtualDisplay(
                "MacroHarlerCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader!!.surface,
                null,
                handler
            )

            RuntimeBus.update {
                it.copy(
                    mediaProjectionActive = true,
                    lastEventMessage = "MediaProjection ekran yakalama aktif (${width}x${height})"
                )
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaProjection", e)
            RuntimeBus.update {
                it.copy(
                    mediaProjectionActive = false,
                    lastEventMessage = "Ekran yakalama başlatılamadı: ${e.localizedMessage}"
                )
            }
            false
        }
    }

    fun stopProjection() {
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { mediaProjection?.stop() }
        runCatching { handlerThread?.quitSafely() }
        virtualDisplay = null
        imageReader = null
        mediaProjection = null
        handlerThread = null
        handler = null
        latestFrame = null
        RuntimeBus.update { it.copy(mediaProjectionActive = false) }
    }
}

package com.example.engine.render

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import com.example.domain.PhotoFilter
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zero-permission Photo Mode capture helper:
 *  - Captures the live Filament [SurfaceView] via [PixelCopy] (API 24+).
 *  - Applies optional color tone and subtle "আমার গ্রাম" corner watermark on a mutable bitmap.
 *  - Saves to MediaStore Pictures/AmarGram on API 29+, or provides PNG bytes for SAF CreateDocument on API 24–28.
 */
object PhotoCaptureHelper {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun buildFileName(nowMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))
        return "AmarGram_$stamp.png"
    }

    fun captureSurface(
        surfaceView: SurfaceView,
        filter: PhotoFilter,
        showWatermark: Boolean,
        watermarkText: String,
        onComplete: (Bitmap?) -> Unit,
    ) {
        val width = surfaceView.width
        val height = surfaceView.height
        val surface = surfaceView.holder?.surface
        if (width <= 0 || height <= 0 || surface == null || !surface.isValid) {
            onComplete(null)
            return
        }
        val rawBitmap = runCatching {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }.getOrNull()
        if (rawBitmap == null) {
            onComplete(null)
            return
        }
        runCatching {
            PixelCopy.request(
                surfaceView,
                rawBitmap,
                { copyResult ->
                    if (copyResult == PixelCopy.SUCCESS) {
                        val styled = runCatching {
                            applyStyleAndWatermark(rawBitmap, filter, showWatermark, watermarkText)
                        }.getOrNull()
                        if (styled != rawBitmap) {
                            rawBitmap.recycle()
                        }
                        onComplete(styled)
                    } else {
                        rawBitmap.recycle()
                        onComplete(null)
                    }
                },
                mainHandler,
            )
        }.onFailure {
            rawBitmap.recycle()
            onComplete(null)
        }
    }

    private fun applyStyleAndWatermark(
        source: Bitmap,
        filter: PhotoFilter,
        showWatermark: Boolean,
        watermarkText: String,
    ): Bitmap {
        if (filter == PhotoFilter.NATURAL && (!showWatermark || watermarkText.isBlank())) {
            return source
        }
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        when (filter) {
            PhotoFilter.NATURAL -> Unit
            PhotoFilter.GOLDEN -> {
                val cm = ColorMatrix(
                    floatArrayOf(
                        1.10f, 0.04f, 0.00f, 0f, 10f,
                        0.02f, 1.04f, 0.00f, 0f, 4f,
                        0.00f, 0.00f, 0.88f, 0f, -6f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
                imgPaint.colorFilter = ColorMatrixColorFilter(cm)
            }
            PhotoFilter.MONSOON -> {
                val cm = ColorMatrix(
                    floatArrayOf(
                        0.90f, 0.00f, 0.02f, 0f, -6f,
                        0.00f, 1.00f, 0.04f, 0f, 0f,
                        0.02f, 0.04f, 1.12f, 0f, 10f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
                imgPaint.colorFilter = ColorMatrixColorFilter(cm)
            }
        }
        canvas.drawBitmap(source, 0f, 0f, imgPaint)

        if (showWatermark && watermarkText.isNotBlank()) {
            val textSizePx = (source.height * 0.036f).coerceIn(22f, 44f)
            val padH = textSizePx * 0.65f
            val padV = textSizePx * 0.32f
            val margin = (source.height * 0.032f).coerceIn(18f, 40f)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(240, 248, 240, 222)
                textSize = textSizePx
                isFakeBoldText = true
            }
            val textWidth = textPaint.measureText(watermarkText)
            val fm = textPaint.fontMetrics
            val boxW = textWidth + padH * 2f
            val boxH = (fm.descent - fm.ascent) + padV * 2f
            val rect = RectF(
                source.width - margin - boxW,
                source.height - margin - boxH,
                source.width - margin,
                source.height - margin,
            )
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(136, 26, 22, 18)
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(rect, boxH * 0.45f, boxH * 0.45f, pillPaint)
            canvas.drawText(
                watermarkText,
                rect.left + padH,
                rect.top + padV - fm.ascent,
                textPaint,
            )
        }
        return out
    }

    fun encodePngBytes(bitmap: Bitmap): ByteArray? = runCatching {
        ByteArrayOutputStream().use { out ->
            if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) out.toByteArray() else null
        }
    }.getOrNull()

    fun savePngToMediaStore(context: Context, pngBytes: ByteArray, fileName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AmarGram")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        }.getOrNull() ?: return false

        val wrote = runCatching {
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(pngBytes)
                stream.flush()
            } ?: return@runCatching false
            true
        }.getOrDefault(false)

        if (!wrote) {
            runCatching { resolver.delete(uri, null, null) }
            return false
        }
        val doneValues = ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
        }
        runCatching { resolver.update(uri, doneValues, null, null) }
        return true
    }

    fun writePngToUri(context: Context, uri: Uri, pngBytes: ByteArray): Boolean = runCatching {
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(pngBytes)
            stream.flush()
            true
        } ?: false
    }.getOrDefault(false)
}

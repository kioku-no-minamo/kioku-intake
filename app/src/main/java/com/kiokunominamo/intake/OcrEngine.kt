package com.kiokunominamo.intake

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.benjaminwan.ocrlibrary.OcrEngine as RapidOcrEngine
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class OcrError { IMAGE_UNREADABLE, MODEL_COPY_FAILED, ENGINE_INIT_FAILED, RECOGNITION_FAILED }

class OcrException(val code: OcrError, cause: Throwable? = null) : Exception(code.name, cause)

data class OcrRecognition(
    val text: String,
    val lines: List<OcrTextLine>,
    val meanConfidence: Int
)

/**
 * Decode a picked image into a bounded OCR bitmap.
 *
 * Real bottle photos need more than raw RGB: labels are small in the frame and
 * often low-contrast. We first bound the source to 3000 px, then convert to a
 * luminance image with 1%-clipped autocontrast and upscale it (at most 2x,
 * capped near 4000 px on the long side). The same preparation is deliberately
 * simple deterministic pixel work using only Android framework classes.
 */
object OcrImages {
    fun load(context: Context, uri: Uri, maxDim: Int = 3000): Bitmap {
        val resolver = context.contentResolver
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // With inJustDecodeBounds=true decodeStream returns null even on success.
            val boundsStream = resolver.openInputStream(uri)
                ?: throw OcrException(OcrError.IMAGE_UNREADABLE)
            boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw OcrException(OcrError.IMAGE_UNREADABLE)
            }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: throw OcrException(OcrError.IMAGE_UNREADABLE)

            val orientation = try {
                resolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } catch (e: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f); matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f); matrix.postScale(-1f, 1f)
                }
            }
            var bitmap = if (!matrix.isIdentity) {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                    .also { if (it !== decoded) decoded.recycle() }
            } else decoded

            val enhanced = contrastGrayscale(bitmap)
            if (enhanced !== bitmap) bitmap.recycle()
            bitmap = enhanced

            // Real labels like this bottle occupy a small part of a phone photo.
            // A 1.5x-2x upsample lets the detector see the small "0g" boxes.
            val longest = max(bitmap.width, bitmap.height)
            if (longest in 1 until 3000) {
                val factor = min(2f, 4000f / longest)
                val scaled = Bitmap.createScaledBitmap(
                    bitmap, (bitmap.width * factor).toInt(), (bitmap.height * factor).toInt(), true
                )
                if (scaled !== bitmap) {
                    bitmap.recycle()
                    bitmap = scaled
                }
            }
            return bitmap
        } catch (e: OcrException) {
            throw e
        } catch (e: OutOfMemoryError) {
            throw OcrException(OcrError.IMAGE_UNREADABLE, e)
        } catch (e: Exception) {
            throw OcrException(OcrError.IMAGE_UNREADABLE, e)
        }
    }

    /** Luminance + 1%-clipped autocontrast histogram stretch, returning opaque gray ARGB. */
    private fun contrastGrayscale(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val total = w * h
        val px = IntArray(total)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val hist = IntArray(256)
        for (i in 0 until total) {
            val c = px[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            // ITU-R BT.601 luma, scaled to 0..255.
            val lum = ((r * 77 + g * 150 + b * 29) ushr 8).coerceIn(0, 255)
            px[i] = lum
            hist[lum]++
        }
        val cutoff = (total * 0.01f).toInt().coerceAtLeast(0)
        var low = 0
        var accumulated = 0
        for (i in 0..255) {
            accumulated += hist[i]
            if (accumulated > cutoff) { low = i; break }
        }
        var high = 255
        accumulated = 0
        for (i in 255 downTo 0) {
            accumulated += hist[i]
            if (accumulated > cutoff) { high = i; break }
        }
        if (high <= low) { low = 0; high = 255 }
        val range = (high - low).coerceAtLeast(1)
        val out = IntArray(256)
        for (i in 0..255) {
            val v = (((i - low).coerceIn(0, range) * 255f) / range + 0.5f).toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        for (i in 0 until total) px[i] = out[px[i]]
        val dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        dst.setPixels(px, 0, w, 0, 0, w, h)
        return dst
    }
}

/**
 * On-device Chinese/English text detection + recognition with RapidOCR Android
 * ONNX (PaddleOCR PP-OCRv3 models). Native inference/memory is kept in one
 * process-wide engine, created on the background OCR worker at first use.
 */
object OcrEngine {
    private val lock = Any()
    private var rapid: RapidOcrEngine? = null

    private fun engine(context: Context): RapidOcrEngine = synchronized(lock) {
        rapid ?: try {
            RapidOcrEngine(context.applicationContext).also {
                // Tuned for small low-contrast label text: accept weaker boxes but
                // keep low-confidence rows flagged by the parser's review threshold.
                it.padding = 50
                it.boxScoreThresh = 0.30f
                it.boxThresh = 0.30f
                it.unClipRatio = 1.6f
                it.doAngle = false
                it.mostAngle = false
            }
        } catch (e: Throwable) {
            throw OcrException(OcrError.ENGINE_INIT_FAILED, e)
        }
    }

    fun recognize(context: Context, bitmap: Bitmap): OcrRecognition {
        val rapidEngine = engine(context)
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        try {
            val result = try {
                rapidEngine.detect(bitmap, output, max(bitmap.width, bitmap.height))
            } catch (e: Throwable) {
                throw OcrException(OcrError.RECOGNITION_FAILED, e)
            }
            val pieces = ArrayList<OcrPiece>()
            for (block in result.textBlocks.orEmpty()) {
                val text = block.text?.trim().orEmpty()
                if (text.isEmpty()) continue
                val points = block.boxPoint.orEmpty()
                if (points.isEmpty()) continue
                val xs = points.map { it.x.toFloat() }
                val ys = points.map { it.y.toFloat() }
                pieces.add(
                    OcrPiece(
                        text = text,
                        confidence = (block.boxScore.coerceIn(0f, 1f) * 100f).roundToInt(),
                        left = xs.minOrNull() ?: continue,
                        top = ys.minOrNull() ?: continue,
                        right = xs.maxOrNull() ?: continue,
                        bottom = ys.maxOrNull() ?: continue
                    )
                )
            }
            val lines = RapidOcrRows.assemble(pieces)
            val raw = lines.joinToString("\n") { it.text }
            var weighted = 0.0
            var weight = 0.0
            for (piece in pieces) {
                val w = piece.text.trim().length.coerceAtLeast(1).toDouble()
                weighted += piece.confidence * w
                weight += w
            }
            val mean = if (weight > 0.0) (weighted / weight).roundToInt().coerceIn(0, 100) else -1
            return OcrRecognition(raw, lines, mean)
        } finally {
            if (!output.isRecycled) output.recycle()
        }
    }
}

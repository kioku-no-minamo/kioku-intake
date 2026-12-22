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
import kotlin.math.sqrt

enum class OcrError {
    IMAGE_UNREADABLE, MODEL_COPY_FAILED, ENGINE_INIT_FAILED, RECOGNITION_FAILED, WORKER_FAILED
}

class OcrException(val code: OcrError, cause: Throwable? = null) : Exception(code.name, cause)

data class OcrRecognition(
    val text: String,
    val lines: List<OcrTextLine>,
    val meanConfidence: Int,
    val tableCount: Int = 1,
    val ambiguousTables: Boolean = false,
    val orientationDegrees: Int = 0,
    val barcode: BarcodeResult? = null,
    /** Raw detector boxes in the orientation used for recognition; useful for diagnostics/tests. */
    val pieces: List<OcrPiece> = emptyList()
)

/**
 * Decode and prepare picked images without holding more pixels than the detector can use.
 *
 * The source is bounded at 3000 px during decoding (power-of-two inSampleSize), EXIF-rotated,
 * converted to BT.601 luminance with 1% clipped autocontrast, then bounded to a 2400 px long
 * side. Small/medium inputs are proposed at 2x for tiny label glyphs, then both a 7 MP pixel
 * budget and a 3200 px side cap are enforced before allocating the result. v0.3.0 allowed
 * 12-17 MP outputs near 4000 px; the bounded budget keeps more resolution than a flat 2400 cap
 * for landscape photos while cutting the worst detector allocation by over half.
 */
object OcrImages {
    const val OCR_MAX_SIDE = 3200
    const val OCR_MAX_PIXELS = 7_000_000L
    const val DETAIL_MAX_SIDE = 4000
    const val DETAIL_MAX_PIXELS = 12_000_000L
    const val COMPACT_MAX_SIDE = 2600
    const val COMPACT_MAX_PIXELS = 3_600_000L

    fun load(
        context: Context, uri: Uri, maxDim: Int = 3000,
        rotationDegrees: Int = 0, profile: Int = 0
    ): Bitmap {
        var bitmap: Bitmap? = null
        try {
            bitmap = decodeOriented(context, uri, maxDim, rotationDegrees)
            val enhanced = contrastGrayscale(bitmap)
            if (enhanced !== bitmap) {
                bitmap.recycle()
                bitmap = enhanced
            }
            val longest = max(bitmap.width, bitmap.height)
            var factor = if (longest in 1 until 3000) 2f else 1f
            val maxPixels = when (profile) {
                1 -> DETAIL_MAX_PIXELS
                2 -> COMPACT_MAX_PIXELS
                else -> OCR_MAX_PIXELS
            }
            val maxSide = when (profile) {
                1 -> DETAIL_MAX_SIDE
                2 -> COMPACT_MAX_SIDE
                else -> OCR_MAX_SIDE
            }
            val projectedPixels = bitmap.width.toDouble() * bitmap.height * factor * factor
            if (projectedPixels > maxPixels) {
                factor *= sqrt(maxPixels / projectedPixels).toFloat()
            }
            if (longest * factor > maxSide) factor *= maxSide.toFloat() / (longest * factor)
            if (factor != 1f) {
                val w = (bitmap.width * factor).toInt().coerceAtLeast(1)
                val h = (bitmap.height * factor).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
                if (scaled !== bitmap) {
                    bitmap.recycle()
                    bitmap = scaled
                }
            }
            return bitmap
        } catch (e: OcrException) {
            bitmap?.let { if (!it.isRecycled) it.recycle() }
            throw e
        } catch (e: OutOfMemoryError) {
            bitmap?.let { if (!it.isRecycled) it.recycle() }
            throw OcrException(OcrError.IMAGE_UNREADABLE, e)
        } catch (e: Exception) {
            bitmap?.let { if (!it.isRecycled) it.recycle() }
            throw OcrException(OcrError.IMAGE_UNREADABLE, e)
        }
    }

    /** Lightweight RGB preview for the UI and barcode work; no contrast stretch or upscale. */
    fun loadPreview(context: Context, uri: Uri, maxDim: Int = 1200, rotationDegrees: Int = 0): Bitmap {
        try {
            return decodeOriented(context, uri, maxDim, rotationDegrees)
        } catch (e: OcrException) {
            throw e
        } catch (e: OutOfMemoryError) {
            throw OcrException(OcrError.IMAGE_UNREADABLE, e)
        } catch (e: Exception) {
            throw OcrException(OcrError.IMAGE_UNREADABLE, e)
        }
    }

    private fun decodeOriented(context: Context, uri: Uri, maxDim: Int, rotationDegrees: Int): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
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

        val extra = ((rotationDegrees % 360) + 360) % 360
        if (extra != 0) {
            val rotate = Matrix().apply { postRotate(extra.toFloat()) }
            val turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, rotate, true)
            if (turned !== bitmap) {
                bitmap.recycle()
                bitmap = turned
            }
        }
        return bitmap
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
 * On-device Chinese/English detection + recognition with RapidOCR Android ONNX.
 *
 * This object is intentionally used only inside the short-lived :ocr provider process (see
 * OcrWorker.kt). The native engine retains roughly 0.2-1.9 GB RSS after a recognition; letting
 * it serve multiple scans in the UI process caused the LMK to kill the app. One recognition per
 * process bounds the lifetime of that retained native state.
 */
object OcrEngine {
    private val lock = Any()
    private var rapid: RapidOcrEngine? = null

    private fun engine(context: Context): RapidOcrEngine = synchronized(lock) {
        rapid ?: try {
            RapidOcrEngine(context.applicationContext).also {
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

    fun recognize(
        context: Context,
        bitmap: Bitmap,
        orientationDegrees: Int = 0,
        includeBarcode: Boolean = true
    ): OcrRecognition {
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
            val layout = RapidOcrRows.analyze(pieces)
            var weighted = 0.0
            var weight = 0.0
            for (piece in pieces) {
                val w = piece.text.trim().length.coerceAtLeast(1).toDouble()
                weighted += piece.confidence * w
                weight += w
            }
            val mean = if (weight > 0.0) (weighted / weight).roundToInt().coerceIn(0, 100) else -1
            val barcode = if (includeBarcode) {
                try { BarcodeScanner.scan(bitmap) } catch (_: Exception) { null }
            } else null
            return OcrRecognition(
                text = layout.allLines.joinToString("\n") { it.text },
                lines = layout.lines,
                meanConfidence = mean,
                tableCount = layout.tableCount,
                ambiguousTables = layout.ambiguous,
                orientationDegrees = orientationDegrees,
                barcode = barcode,
                pieces = pieces
            )
        } finally {
            if (!output.isRecycled) output.recycle()
        }
    }
}

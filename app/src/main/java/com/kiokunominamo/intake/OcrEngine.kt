package com.kiokunominamo.intake

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

enum class OcrError { IMAGE_UNREADABLE, MODEL_COPY_FAILED, ENGINE_INIT_FAILED, RECOGNITION_FAILED }

class OcrException(val code: OcrError, cause: Throwable? = null) : Exception(code.name, cause)

data class OcrRecognition(
    val text: String,
    val lines: List<OcrTextLine>,
    val meanConfidence: Int
)

/** Decode a picked image to a bounded RGB bitmap and apply camera EXIF rotation. */
object OcrImages {
    fun load(context: Context, uri: Uri, maxDim: Int = 2200): Bitmap {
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

            // Very small screenshots / thumbnails benefit from gentle upscaling before OCR.
            val longest = max(bitmap.width, bitmap.height)
            if (longest in 1 until 1400) {
                val factor = min(2f, 1600f / longest)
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
        } catch (e: Exception) {
            throw OcrException(OcrError.IMAGE_UNREADABLE, e)
        } catch (e: OutOfMemoryError) {
            throw OcrException(OcrError.IMAGE_UNREADABLE, e)
        }
    }
}

/**
 * On-device Tesseract 5 OCR through Tesseract4Android. This class deliberately owns
 * no Android UI state: it runs on a background executor and returns plain text/line
 * confidences for the conservative pure-Kotlin parser.
 */
object OcrEngine {
    private val models = mapOf(
        "eng.traineddata" to 4_113_088L,
        "chi_sim.traineddata" to 2_469_156L
    )

    @Synchronized
    private fun ensureModels(context: Context): File {
        val root = File(context.filesDir, "ocr-engine")
        val tessdata = File(root, "tessdata")
        if (!tessdata.exists() && !tessdata.mkdirs()) {
            throw OcrException(OcrError.MODEL_COPY_FAILED)
        }
        for ((name, expectedSize) in models) {
            val dest = File(tessdata, name)
            if (dest.isFile && dest.length() == expectedSize) continue
            val tmp = File(tessdata, "$name.tmp")
            try {
                context.assets.open("tessdata/$name").use { input ->
                    FileOutputStream(tmp).use { output -> input.copyTo(output) }
                }
                if (tmp.length() != expectedSize) {
                    tmp.delete()
                    throw OcrException(OcrError.MODEL_COPY_FAILED)
                }
                if (dest.exists() && !dest.delete()) {
                    tmp.delete()
                    throw OcrException(OcrError.MODEL_COPY_FAILED)
                }
                if (!tmp.renameTo(dest)) {
                    tmp.delete()
                    throw OcrException(OcrError.MODEL_COPY_FAILED)
                }
            } catch (e: OcrException) {
                throw e
            } catch (e: Exception) {
                tmp.delete()
                throw OcrException(OcrError.MODEL_COPY_FAILED, e)
            }
        }
        return root
    }

    fun recognize(context: Context, bitmap: Bitmap): OcrRecognition {
        val dataRoot = ensureModels(context)
        val api = TessBaseAPI()
        try {
            val initialized = try {
                api.init(dataRoot.absolutePath, "eng+chi_sim", TessBaseAPI.OEM_LSTM_ONLY)
            } catch (e: Exception) {
                throw OcrException(OcrError.ENGINE_INIT_FAILED, e)
            } catch (e: UnsatisfiedLinkError) {
                throw OcrException(OcrError.ENGINE_INIT_FAILED, e)
            }
            if (!initialized) throw OcrException(OcrError.ENGINE_INIT_FAILED)
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            api.setVariable("preserve_interword_spaces", "1")
            api.setImage(bitmap)
            val raw = try {
                api.getUTF8Text() ?: ""
            } catch (e: Exception) {
                throw OcrException(OcrError.RECOGNITION_FAILED, e)
            } catch (e: UnsatisfiedLinkError) {
                throw OcrException(OcrError.RECOGNITION_FAILED, e)
            }
            val text = raw.replace('\u000C', '\n').trim()
            val mean = try { api.meanConfidence().coerceIn(0, 100) } catch (e: Exception) { -1 }
            val lines = ArrayList<OcrTextLine>()
            try {
                val iterator = api.resultIterator
                if (iterator != null) {
                    iterator.begin()
                    var guard = 0
                    do {
                        val level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
                        val lineText = iterator.getUTF8Text(level)
                        val confidence = iterator.confidence(level).toInt().coerceIn(0, 100)
                        if (lineText != null) {
                            for (part in lineText.replace('\u000C', '\n').split('\n')) {
                                if (part.isNotBlank()) lines.add(OcrTextLine(part.trim(), confidence))
                            }
                        }
                        guard++
                    } while (guard < 2000 && iterator.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE))
                    iterator.delete()
                }
            } catch (e: Throwable) {
                lines.clear()
            }
            if (lines.isEmpty() && text.isNotBlank()) {
                val fallbackConfidence = if (mean >= 0) mean else 0
                for (part in text.split('\n')) {
                    if (part.isNotBlank()) lines.add(OcrTextLine(part.trim(), fallbackConfidence))
                }
            }
            return OcrRecognition(text, lines, mean)
        } finally {
            try { api.recycle() } catch (e: Throwable) { /* native cleanup is best-effort */ }
        }
    }
}

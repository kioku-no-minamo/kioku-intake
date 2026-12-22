package com.kiokunominamo.intake

import android.app.ActivityManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process

/**
 * Runs RapidOCR in the private `:ocr` process. The AAR's native engine retains hundreds of MB
 * after a scan, so the UI process never loads it. Each request is answered once, then the
 * provider kills its own process; the parent waits for the child to disappear before starting
 * another rotation/scan. No image, OCR text or barcode is exposed outside the app: the
 * provider is not exported and there is no permission or network declaration.
 */
class OcrWorkerProvider : ContentProvider() {
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(): Boolean = true

    private fun exitSoon() {
        main.removeCallbacksAndMessages(null)
        main.postDelayed({
            Process.killProcess(Process.myPid())
        }, 120)
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method == "shutdown") {
            exitSoon()
            return Bundle()
        }
        if (method != "recognize") return null
        val answer = Bundle()
        val context = context?.applicationContext
        if (context == null || extras == null) {
            answer.putBoolean("ok", false)
            answer.putString("error", OcrError.WORKER_FAILED.name)
            exitSoon()
            return answer
        }
        val uri = extras.getString("uri")?.let { Uri.parse(it) }
        val rotation = extras.getInt("rotation", 0)
        val profile = extras.getInt("profile", 0)
        if (uri == null) {
            answer.putBoolean("ok", false)
            answer.putString("error", OcrError.IMAGE_UNREADABLE.name)
            exitSoon()
            return answer
        }
        var bitmap: android.graphics.Bitmap? = null
        try {
            bitmap = OcrImages.load(context, uri, rotationDegrees = rotation, profile = profile)
            val recognition = OcrEngine.recognize(context, bitmap, rotation)
            answer.putBoolean("ok", true)
            answer.putString("text", recognition.text)
            answer.putStringArrayList("lineTexts", ArrayList(recognition.lines.map { it.text }))
            answer.putIntArray("lineConfidences", recognition.lines.map { it.confidence }.toIntArray())
            answer.putInt("meanConfidence", recognition.meanConfidence)
            answer.putInt("tableCount", recognition.tableCount)
            answer.putBoolean("ambiguousTables", recognition.ambiguousTables)
            answer.putInt("orientationDegrees", rotation)
            answer.putString("barcode", recognition.barcode?.value)
            answer.putString("barcodeFormat", recognition.barcode?.format)
            val pieces = recognition.pieces
            answer.putStringArrayList("pieceTexts", ArrayList(pieces.map { it.text }))
            answer.putIntArray("pieceConfidences", pieces.map { it.confidence }.toIntArray())
            answer.putFloatArray("pieceLeft", pieces.map { it.left }.toFloatArray())
            answer.putFloatArray("pieceTop", pieces.map { it.top }.toFloatArray())
            answer.putFloatArray("pieceRight", pieces.map { it.right }.toFloatArray())
            answer.putFloatArray("pieceBottom", pieces.map { it.bottom }.toFloatArray())
        } catch (e: OcrException) {
            answer.putBoolean("ok", false)
            answer.putString("error", e.code.name)
        } catch (e: OutOfMemoryError) {
            answer.putBoolean("ok", false)
            answer.putString("error", OcrError.WORKER_FAILED.name)
        } catch (e: Throwable) {
            answer.putBoolean("ok", false)
            answer.putString("error", OcrError.WORKER_FAILED.name)
        } finally {
            bitmap?.let { if (!it.isRecycled) it.recycle() }
            exitSoon()
        }
        return answer
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = 0

    @Suppress("unused")
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = null
}

/** Blocking client for the short-lived OCR process; call only from the scan background thread. */
object OcrWorkerClient {
    const val AUTHORITY = "com.kiokunominamo.intake.ocrworker"
    private val endpoint = Uri.parse("content://$AUTHORITY/ocr")

    /**
     * Upright first. Turned labels are retried in fresh worker processes only when the first
     * pass found fewer than two numeric core fields. Each attempt is bounded/reclaimed.
     */
    fun recognizeBest(context: Context, uri: Uri): OcrRecognition {
        var best: OcrRecognition? = null
        var bestEvidence = -1
        var firstError: OcrException? = null
        try {
            val first = recognize(context, uri, 0)
            best = first
            bestEvidence = OcrResultPolicy.numericEvidence(first.lines)
        } catch (e: OcrException) {
            firstError = e
        }
        val first = best
        var chosenRotation = first?.orientationDegrees ?: 0
        if (first != null && OcrResultPolicy.shouldTryRotation(first.lines)) {
            for (rotation in OcrResultPolicy.alternateRotations) {
                try {
                    val alternative = recognize(context, uri, rotation)
                    val evidence = OcrResultPolicy.numericEvidence(alternative.lines)
                    if (evidence > bestEvidence) {
                        best = alternative
                        bestEvidence = evidence
                        chosenRotation = rotation
                    }
                    if (bestEvidence >= 2) break
                } catch (_: OcrException) {
                    // Another orientation may still work; keep the best completed attempt.
                }
            }
        }
        // Upright but low-yield labels get two alternate raster budgets, each in a fresh worker.
        // A detail pass rejected by the low-memory killer cannot hurt the normal result.
        if (best != null && bestEvidence < 4) {
            for (profile in intArrayOf(1, 2)) {
                try {
                    val alternative = recognize(context, uri, chosenRotation, profile)
                    val evidence = OcrResultPolicy.numericEvidence(alternative.lines)
                    if (evidence > bestEvidence) {
                        best = alternative
                        bestEvidence = evidence
                    }
                    if (bestEvidence >= 4) break
                } catch (_: OcrException) {
                    // Keep the best completed attempt; an OOM detail pass is optional.
                }
            }
        }
        return best ?: throw (firstError ?: OcrException(OcrError.WORKER_FAILED))
    }

    fun recognize(context: Context, uri: Uri, rotationDegrees: Int = 0, profile: Int = 0): OcrRecognition {
        val args = Bundle().apply {
            putString("uri", uri.toString())
            putInt("rotation", rotationDegrees)
            putInt("profile", profile)
        }
        val reply = try {
            context.contentResolver.call(endpoint, "recognize", null, args)
        } catch (e: Throwable) {
            stopAndWait(context)
            throw OcrException(OcrError.WORKER_FAILED, e)
        }
        try {
            if (reply == null) throw OcrException(OcrError.WORKER_FAILED)
            if (!reply.getBoolean("ok", false)) {
                val code = reply.getString("error")?.let { runCatching { OcrError.valueOf(it) }.getOrNull() }
                    ?: OcrError.WORKER_FAILED
                throw OcrException(code)
            }
            val texts = reply.getStringArrayList("lineTexts").orEmpty()
            val confs = reply.getIntArray("lineConfidences") ?: intArrayOf()
            val lines = texts.mapIndexed { i, text -> OcrTextLine(text, confs.getOrElse(i) { 0 }) }
            val pieceTexts = reply.getStringArrayList("pieceTexts").orEmpty()
            val pieceConfs = reply.getIntArray("pieceConfidences") ?: intArrayOf()
            val left = reply.getFloatArray("pieceLeft") ?: floatArrayOf()
            val top = reply.getFloatArray("pieceTop") ?: floatArrayOf()
            val right = reply.getFloatArray("pieceRight") ?: floatArrayOf()
            val bottom = reply.getFloatArray("pieceBottom") ?: floatArrayOf()
            val pieces = pieceTexts.indices.map { i ->
                OcrPiece(
                    pieceTexts[i], pieceConfs.getOrElse(i) { 0 },
                    left.getOrElse(i) { 0f }, top.getOrElse(i) { 0f },
                    right.getOrElse(i) { 0f }, bottom.getOrElse(i) { 0f }
                )
            }
            val format = reply.getString("barcodeFormat")
            val value = reply.getString("barcode")
            val barcode = if (!value.isNullOrBlank() && !format.isNullOrBlank()) BarcodeResult(value, format) else null
            return OcrRecognition(
                text = reply.getString("text").orEmpty(),
                lines = lines,
                meanConfidence = reply.getInt("meanConfidence", -1),
                tableCount = reply.getInt("tableCount", 1),
                ambiguousTables = reply.getBoolean("ambiguousTables", false),
                orientationDegrees = reply.getInt("orientationDegrees", rotationDegrees),
                barcode = barcode,
                pieces = pieces
            )
        } finally {
            stopAndWait(context)
        }
    }

    private fun stopAndWait(context: Context) {
        try {
            context.contentResolver.call(endpoint, "shutdown", null, null)
        } catch (_: Throwable) {
            // The worker may already be gone because its own timed exit fired.
        }
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val workerName = context.packageName + ":ocr"
        for (attempt in 0..30) {
            val running = manager?.runningAppProcesses?.any { it.processName == workerName } == true
            if (!running) return
            try { Thread.sleep(40) } catch (_: InterruptedException) { return }
        }
    }
}

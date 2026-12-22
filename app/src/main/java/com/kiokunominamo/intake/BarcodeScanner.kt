package com.kiokunominamo.intake

import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.EnumMap
import kotlin.math.max

data class BarcodeResult(val value: String, val format: String) {
    val displayFormat: String get() = format.replace('_', '-')
}

/**
 * Offline product-barcode extraction with pure-Java ZXing core.
 *
 * EAN/UPC carry checksums, which makes accidental number matches unlikely. Code 128 is also
 * accepted because some outer cartons use it. We deliberately do not enable every symbology:
 * QR codes, PDF417 and text-like 2D formats are not product barcodes for this screen.
 *
 * Photos may store the bars vertically, so rotation is only attempted after the upright pass
 * fails. Work is bounded near 1800 px to keep decoder memory far below the OCR inference cost.
 */
object BarcodeScanner {
    private val formats = listOf(
        BarcodeFormat.EAN_13,
        BarcodeFormat.EAN_8,
        BarcodeFormat.UPC_A,
        BarcodeFormat.UPC_E,
        BarcodeFormat.CODE_128
    )

    fun scan(source: Bitmap): BarcodeResult? {
        val longest = max(source.width, source.height)
        var working = source
        var ownsWorking = false
        try {
            if (longest > 1800) {
                val scale = 1800f / longest
                working = Bitmap.createScaledBitmap(
                    source,
                    (source.width * scale).toInt().coerceAtLeast(1),
                    (source.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                ownsWorking = working !== source
            }
            for (rotation in intArrayOf(0, 90, 270, 180)) {
                var rotated = working
                var ownsRotated = false
                try {
                    if (rotation != 0) {
                        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                        rotated = Bitmap.createBitmap(working, 0, 0, working.width, working.height, matrix, true)
                        ownsRotated = rotated !== working
                    }
                    val w = rotated.width
                    val h = rotated.height
                    val pixels = IntArray(w * h)
                    rotated.getPixels(pixels, 0, w, 0, 0, w, h)
                    val sourceBits = RGBLuminanceSource(w, h, pixels)
                    val binary = BinaryBitmap(HybridBinarizer(sourceBits))
                    val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
                        put(DecodeHintType.POSSIBLE_FORMATS, formats)
                        put(DecodeHintType.TRY_HARDER, true)
                    }
                    val reader = MultiFormatReader()
                    reader.setHints(hints)
                    try {
                        val decoded = reader.decodeWithState(binary)
                        val value = decoded.text?.trim().orEmpty()
                        if (value.isNotEmpty() && value.length <= 64) {
                            return BarcodeResult(value, decoded.barcodeFormat.name)
                        }
                    } catch (_: Exception) {
                        // Not found / checksum rejected in this orientation: try the next one.
                    } finally {
                        reader.reset()
                    }
                } finally {
                    if (ownsRotated && !rotated.isRecycled) rotated.recycle()
                }
            }
            return null
        } finally {
            if (ownsWorking && !working.isRecycled) working.recycle()
        }
    }
}

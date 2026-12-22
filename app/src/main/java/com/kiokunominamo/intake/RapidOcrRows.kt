package com.kiokunominamo.intake

import kotlin.math.abs
import kotlin.math.max

/** One text box returned by the detector/recognizer, in bitmap pixel coordinates. */
data class OcrPiece(
    val text: String,
    val confidence: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerY: Float get() = (top + bottom) / 2f
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
}

/**
 * RapidOCR returns detector boxes, not semantic lines: a row such as
 * "蛋白质 0g 0%" usually arrives as three boxes. Reassemble visual rows by
 * vertical overlap so the conservative parser can see labels and values on one
 * line. Two-column Chinese nutrition tables intentionally merge into one wide
 * visual row; OcrParser already bounds each nutrient at the next nutrient key.
 *
 * Pure Kotlin so row grouping can be tested on the JVM without Android/ONNX.
 */
object RapidOcrRows {
    private val anchorRegex = Regex(
        "能量|热量|蛋白(?:质)?|脂肪|碳水(?:化合物)?|胆固醇|膳食纤维|糖|钠|维生素|钙|铁|钾|" +
            "energy|calories?|proteins?|fats?|carbohydrates?|carbs?|sugars?|fiber|sodium|cholesterol|vitamins?",
        RegexOption.IGNORE_CASE
    )
    private val headerWords = Regex("每\\s*100|NRV|项目|营养|成分|serving|per\\s+100", RegexOption.IGNORE_CASE)
    private val zeroGramAliases = setOf("bo", "b0", "og", "o0", "6o", "6g", "g", "o", "0")

    private fun compact(text: String): String = text.replace(Regex("\\s+"), "").lowercase()
    private fun isAnchor(piece: OcrPiece): Boolean = anchorRegex.containsMatchIn(piece.text)
    private fun isMacroAnchor(text: String): Boolean =
        Regex("蛋白|脂肪|碳水|protein|fat|carb", RegexOption.IGNORE_CASE).containsMatchIn(text)

    /**
     * RapidOCR's detector gives a tight box per text fragment. Attach numeric
     * fragments to the nearest nutrient-label anchor to their left; this handles
     * two-column tables where visually adjacent rows overlap vertically. The
     * pre-existing parser then reads one line per nutrient row.
     */
    fun assemble(pieces: List<OcrPiece>): List<OcrTextLine> {
        val usable = pieces.filter {
            it.text.isNotBlank() && it.right >= it.left && it.bottom >= it.top
        }
        val anchors = usable.filter { isAnchor(it) }
        if (anchors.isEmpty()) {
            return usable.sortedWith(compareBy<OcrPiece> { it.top }.thenBy { it.left })
                .map { OcrTextLine(it.text.trim(), it.confidence) }
        }
        class AnchorBox(val anchor: OcrPiece) {
            val extras = ArrayList<OcrPiece>()
        }
        val groups = anchors.associateWith { AnchorBox(it) }
        val standalone = ArrayList<OcrPiece>()
        for (piece in usable) {
            if (groups.containsKey(piece)) continue
            val lower = piece.text.trim().lowercase().trim('!', '！')
            val hasDigit = piece.text.any { it.isDigit() }
            val looksNumeric = hasDigit || lower in zeroGramAliases || lower.replace(" ", "") in zeroGramAliases
            if (!looksNumeric || headerWords.containsMatchIn(piece.text)) {
                standalone.add(piece)
                continue
            }
            var best: AnchorBox? = null
            var bestScore = Float.MAX_VALUE
            for (group in groups.values) {
                val a = group.anchor
                if (a.left > piece.left + 4f) continue
                val topDelta = abs(piece.top - a.top)
                if (topDelta > 1.75f * max(a.height, piece.height)) continue
                val horizontalGap = max(0f, piece.left - a.right)
                val score = topDelta + 0.05f * horizontalGap
                if (score < bestScore) {
                    bestScore = score
                    best = group
                }
            }
            if (best == null) standalone.add(piece) else best.extras.add(piece)
        }

        val out = ArrayList<Pair<Float, OcrTextLine>>()
        for (piece in standalone) {
            out.add(piece.top to OcrTextLine(piece.text.trim(), piece.confidence.coerceIn(0, 100)))
        }
        for (group in groups.values) {
            val ordered = group.extras.sortedWith(compareBy<OcrPiece> { it.left }.thenBy { it.top })
            val parts = ArrayList<String>()
            parts.add(group.anchor.text.trim())
            val macro = isMacroAnchor(group.anchor.text)
            for (piece in ordered) {
                var token = piece.text.trim()
                if (macro && token.count { it.isLetter() || it.isDigit() } <= 2) {
                    val lower = token.lowercase().trim('!', '！')
                    if (lower in zeroGramAliases) token = "0g"
                }
                if (parts.none { it.equals(token, ignoreCase = true) }) parts.add(token)
            }
            val confidence = (listOf(group.anchor) + ordered).minOf { it.confidence }.coerceIn(0, 100)
            val line = OcrTextLine(parts.joinToString(" ").trim(), confidence)
            out.add(group.anchor.top to line)
        }
        return out.sortedBy { it.first }.map { it.second }
    }
}

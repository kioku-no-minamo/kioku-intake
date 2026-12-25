package com.kiokunominamo.intake

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One text box returned by the detector/recognizer, in bitmap pixel coordinates. */
data class OcrPiece(
    val text: String,
    val confidence: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** Synthesized by splitting one tall vertical OCR box into individual label rows. */
    val stacked: Boolean = false
) {
    val centerY: Float get() = (top + bottom) / 2f
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
    val width: Float get() = (right - left).coerceAtLeast(1f)
}

data class OcrLayout(
    /** Lines for the single selected table (or all columns of one table when unambiguous). */
    val lines: List<OcrTextLine>,
    /** All OCR rows, including other tables, for the raw-text viewer only. */
    val allLines: List<OcrTextLine>,
    val tableCount: Int,
    val ambiguous: Boolean
)

/**
 * Reassemble RapidOCR's tight detector boxes into nutrient rows.
 *
 * v0.3.0 attached every numeric fragment to any nutrient label to its left. That worked for one
 * table (including two-column tables) but mixed the two independent tables in R016. Here anchors
 * are first clustered by their printed left edge (one cluster per label column), numeric boxes
 * are only allowed inside their own cluster, and repeated primary nutrients (two energies etc.)
 * mark the page as multi-table. In that case only the leftmost table is parsed and the caller
 * must flag the whole draft for review.
 *
 * Pure Kotlin so all layout rules are testable on the JVM without Android/ONNX.
 */
object RapidOcrRows {
    private enum class AnchorKind { ENERGY, PROTEIN, FAT_TOTAL, FAT_SUB, CARBS_TOTAL, OTHER }
    private data class Anchored(val piece: OcrPiece, val kind: AnchorKind)

    private val primaryKinds = setOf(
        AnchorKind.ENERGY, AnchorKind.PROTEIN, AnchorKind.FAT_TOTAL, AnchorKind.CARBS_TOTAL
    )
    private val headerWords = Regex("每\\s*100|NRV|项目|营养|成分|serving|per\\s+100", RegexOption.IGNORE_CASE)
    private val zeroGramAliases = setOf("bo", "b0", "og", "o0", "6o", "6g", "g", "o", "0")
    private val zeroEnergyAliases = setOf("okj", "okcal", "okkal")
    private val ignoredStackedMinerals = setOf("磷", "钾", "镁", "铁", "锌", "钙", "铜", "锰", "碘", "硒")
    private val stackedTokens = listOf(
        "维生素b12", "碳水化合物", "膳食纤维", "饱和脂肪", "反式脂肪", "胆固醇",
        "维生素a", "维生素b1", "维生素b2", "维生素b6", "维生素c", "维生素d", "维生素e", "维生素k",
        "蛋白质", "能量", "脂肪", "烟酸", "叶酸", "泛酸", "生物素", "糖",
        "钠", "磷", "钾", "镁", "铁", "锌", "钙", "铜", "锰", "碘", "硒"
    ).sortedByDescending { it.length }

    private fun compact(text: String): String = text.replace(Regex("\\s+"), "").lowercase()

    /** Classify only labels at the start of a detected box, not nutrient claims in prose. */
    private fun anchorKind(raw: String): AnchorKind? {
        var t = compact(raw).trimStart { !it.isLetterOrDigit() }
        if (t.startsWith("一") && (t.startsWith("一饱和") || t.startsWith("一反式") ||
                t.startsWith("一糖") || t.startsWith("一膳食"))) t = t.substring(1)
        return when {
            t.startsWith("能量") || t.startsWith("热量") || t.startsWith("energy") ||
                t.startsWith("calorie") || t.startsWith("能昌") || t.startsWith("能重") ||
                t.startsWith("能里") -> AnchorKind.ENERGY
            t.startsWith("蛋白质") || t.startsWith("蛋白質") || t.startsWith("protein") -> AnchorKind.PROTEIN
            t.startsWith("饱和脂肪") || t.startsWith("飽和脂肪") || t.startsWith("saturated") ||
                t.startsWith("反式脂肪") || t.startsWith("transfat") ||
                t.startsWith("反式脂肪酸") -> AnchorKind.FAT_SUB
            t.startsWith("脂肪") || t.startsWith("totalfat") ||
                Regex("^fats?(?![a-z])").containsMatchIn(t) -> AnchorKind.FAT_TOTAL
            t.startsWith("碳水化合物") || t.startsWith("碳水") || t.startsWith("carbohydrate") ||
                t.startsWith("carbs") || Regex("^carb(?![a-z])").containsMatchIn(t) -> AnchorKind.CARBS_TOTAL
            t.startsWith("糖") || t.startsWith("膳食纤维") || t.startsWith("膳食纖維") ||
                t.startsWith("胆固醇") || t.startsWith("膽固醇") || t.startsWith("钠") ||
                t.startsWith("鈉") || t.startsWith("维生素") || t.startsWith("維生素") ||
                t.startsWith("钙") || t.startsWith("鈣") || t.startsWith("铁") || t.startsWith("鐵") ||
                t.startsWith("钾") || t.startsWith("鉀") || t.startsWith("磷") || t.startsWith("镁") ||
                t.startsWith("鎂") || t.startsWith("锌") || t.startsWith("鋅") || t.startsWith("铜") ||
                t.startsWith("銅") || t.startsWith("锰") || t.startsWith("錳") || t.startsWith("碘") ||
                t.startsWith("硒") || t.startsWith("sugars") ||
                t.startsWith("fiber") || t.startsWith("fibre") || t.startsWith("sodium") ||
                t.startsWith("cholesterol") || t.startsWith("vitamin") || t.startsWith("calcium") ||
                t.startsWith("iron") || t.startsWith("potassium") ||
                Regex("^sugar(?![a-z])").containsMatchIn(t) -> AnchorKind.OTHER
            else -> null
        }
    }

    private fun isPrimary(kind: AnchorKind): Boolean = kind in primaryKinds

    private fun sameDetectedLabel(a: OcrPiece, b: OcrPiece): Boolean {
        val horizontalOverlap = min(a.right, b.right) - max(a.left, b.left)
        val minWidth = min(a.width, b.width)
        val geometry = horizontalOverlap >= 0.45f * minWidth &&
            abs(a.centerY - b.centerY) <= 0.65f * max(a.height, b.height)
        if (!geometry) return false
        val ta = compact(a.text).trim('-', '—', '一')
        val tb = compact(b.text).trim('-', '—', '一')
        if (ta == tb) return true
        // OCR variants of the same primary nutrient label can be deduplicated by kind.
        // Never merge different "other" labels (e.g. 膳食纤维 vs a vertically stacked
        // 钠/磷/钾/镁/铁/锌 mineral box) merely because both kind == OTHER.
        val ka = anchorKind(a.text)
        return ka == anchorKind(b.text) && ka in primaryKinds
    }

    /**
     * RapidOCR sometimes emits a whole vertical column of short mineral labels as one tall
     * box, e.g. "钠磷钾镁铁锌" with height ~6 rows. Keep it as one anchor would assign its
     * first value (8 mg sodium) to the nearby fiber row and lose sodium entirely. Segment
     * only when the complete text is a sequence of known label tokens and the box is at
     * least ~2.2 normal line heights; split both geometry and text proportionally.
     */
    private fun splitStackedLabels(pieces: List<OcrPiece>): List<OcrPiece> {
        if (pieces.isEmpty()) return pieces
        val heights = pieces.map { it.height }.sorted()
        val typical = heights[heights.size / 2]
        val minStacked = max(180f, 2.2f * typical)
        val out = ArrayList<OcrPiece>(pieces.size)
        for (piece in pieces) {
            if (piece.height < minStacked) { out.add(piece); continue }
            val t = compact(piece.text)
            if (t.length < 2) { out.add(piece); continue }
            val tokens = ArrayList<String>()
            var at = 0
            while (at < t.length) {
                val token = stackedTokens.firstOrNull { t.startsWith(it, at) }
                if (token == null) break
                tokens.add(token); at += token.length
            }
            if (at != t.length || tokens.size < 2) { out.add(piece); continue }
            // Non-energy/mineral enrichment rows are not fields in this app. Keep the
            // extracted sodium (and any stacked macro anchors) but do not let ignored
            // minerals attract their neighbors' numbers.
            val keptTokens = tokens.withIndex().filter { it.value !in ignoredStackedMinerals }
            if (keptTokens.isEmpty()) { continue }
            var consumed = 0
            var previousY = piece.top
            for (i in tokens.indices) {
                val token = tokens[i]
                val endChars = consumed + token.length
                val endY = if (i == tokens.lastIndex) piece.bottom
                else piece.top + piece.height * endChars / t.length
                val endX = piece.left + piece.width * endChars / t.length
                if (token !in ignoredStackedMinerals) {
                    out.add(
                        OcrPiece(
                            token, piece.confidence, piece.left, previousY,
                            max(piece.left + 1f, endX), endY, stacked = true
                        )
                    )
                }
                previousY = endY
                consumed = endChars
            }
        }
        return out
    }

    fun assemble(pieces: List<OcrPiece>): List<OcrTextLine> = analyze(pieces).lines

    fun analyze(pieces: List<OcrPiece>): OcrLayout {
        val filtered = pieces.filter {
            it.text.isNotBlank() && it.right >= it.left && it.bottom >= it.top
        }
        val usable = splitStackedLabels(filtered)
        if (usable.isEmpty()) return OcrLayout(emptyList(), emptyList(), 1, false)

        val uniqueAnchors = ArrayList<Anchored>()
        for (piece in usable.sortedWith(compareBy<OcrPiece> { it.top }.thenBy { it.left }.thenByDescending { it.confidence })) {
            val kind = anchorKind(piece.text) ?: continue
            val duplicate = uniqueAnchors.indexOfFirst {
                it.kind == kind && sameDetectedLabel(it.piece, piece)
            }
            if (duplicate >= 0) {
                // Keep the higher-confidence reading, but only when it is the same printed box.
                if (piece.confidence > uniqueAnchors[duplicate].piece.confidence) {
                    uniqueAnchors[duplicate] = Anchored(piece, kind)
                }
            } else {
                uniqueAnchors.add(Anchored(piece, kind))
            }
        }
        if (uniqueAnchors.isEmpty()) {
            val raw = usable.sortedWith(compareBy<OcrPiece> { it.top }.thenBy { it.left })
                .map { OcrTextLine(it.text.trim(), it.confidence.coerceIn(0, 100)) }
            return OcrLayout(raw, raw, 1, false)
        }

        // One printed label column has nearly the same left edge. Separate columns when that
        // edge jumps by more than ~2.4 label heights (two-column labels and side-by-side tables).
        val heights = uniqueAnchors.map { it.piece.height }.sorted()
        val medianHeight = heights[heights.size / 2]
        val clusterGap = max(70f, 2.4f * medianHeight)
        val clusters = ArrayList<MutableList<Anchored>>()
        for (anchor in uniqueAnchors.sortedWith(compareBy<Anchored> { it.piece.left }.thenBy { it.piece.top })) {
            val last = clusters.lastOrNull()
            if (last == null || anchor.piece.left - last.last().piece.left > clusterGap) {
                clusters.add(arrayListOf(anchor))
            } else {
                last.add(anchor)
            }
        }

        val kindCounts = uniqueAnchors.filter { isPrimary(it.kind) }.groupingBy { it.kind }.eachCount()
        val tableCount = max(1, kindCounts.values.maxOrNull() ?: 1)
        val ambiguous = tableCount > 1

        var selectedAnchors: List<Anchored> = uniqueAnchors
        if (ambiguous) {
            // Prefer the leftmost column cluster that contains a primary nutrient. For stacked
            // tables in the same column, stop at the second energy row (the next table begins).
            val chosen = clusters.filter { c -> c.any { isPrimary(it.kind) } }
                .minByOrNull { c -> c.minOf { it.piece.left } } ?: clusters.first()
            val energies = chosen.filter { it.kind == AnchorKind.ENERGY }
                .sortedBy { it.piece.top }
            val cutoff = if (energies.size > 1) energies[1].piece.top + 1f else Float.MAX_VALUE
            val firstBand = chosen.filter { it.piece.top < cutoff }
            selectedAnchors = if (firstBand.isNotEmpty()) firstBand else chosen
        }
        val selectedSet = selectedAnchors.toSet()

        class AnchorBox(val anchored: Anchored) {
            val extras = ArrayList<OcrPiece>()
        }
        val boxes = uniqueAnchors.associateWith { AnchorBox(it) }
        val standalone = ArrayList<OcrPiece>()
        for (piece in usable) {
            if (boxes.keys.any { it.piece === piece } || uniqueAnchors.any { it.piece === piece }) continue
            val lower = piece.text.trim().lowercase().trim('!', '！')
            val compactLower = compact(piece.text)
            val hasDigit = piece.text.any { it.isDigit() }
            val looksNumeric = hasDigit || lower in zeroGramAliases || lower.replace(" ", "") in zeroGramAliases ||
                compactLower in zeroEnergyAliases
            if (!looksNumeric || headerWords.containsMatchIn(piece.text)) {
                standalone.add(piece)
                continue
            }
            var best: AnchorBox? = null
            var bestScore = Float.MAX_VALUE
            for ((ci, cluster) in clusters.withIndex()) {
                val upper = if (ci + 1 < clusters.size) clusters[ci + 1].minOf { it.piece.left } else Float.MAX_VALUE
                if (piece.left >= upper) continue
                for (group in cluster) {
                    val a = group.piece
                    if (a.left > piece.left + 4f) continue
                    val topDelta = abs(piece.top - a.top)
                    val factor = if (a.stacked) 1.25f else 1.75f
                    if (topDelta > factor * max(a.height, piece.height)) continue
                    val horizontalGap = max(0f, piece.left - a.right)
                    val score = topDelta + 0.05f * horizontalGap
                    if (score < bestScore) {
                        bestScore = score
                        best = boxes[group]
                    }
                }
            }
            if (best == null) standalone.add(piece) else best.extras.add(piece)
        }

        val all = ArrayList<Pair<Float, OcrTextLine>>()
        val primary = ArrayList<Pair<Float, OcrTextLine>>()
        for (piece in standalone) {
            val line = OcrTextLine(piece.text.trim(), piece.confidence.coerceIn(0, 100))
            all.add(piece.top to line)
            primary.add(piece.top to line)
        }
        for ((anchored, box) in boxes) {
            val ordered = box.extras.sortedWith(compareBy<OcrPiece> { it.left }.thenBy { it.top })
            val parts = ArrayList<String>()
            parts.add(anchored.piece.text.trim())
            val macro = anchored.kind == AnchorKind.PROTEIN || anchored.kind == AnchorKind.FAT_TOTAL ||
                anchored.kind == AnchorKind.CARBS_TOTAL
            for (piece in ordered) {
                var token = piece.text.trim()
                if (macro && token.count { it.isLetter() || it.isDigit() } <= 2) {
                    val lower = token.lowercase().trim('!', '！')
                    if (lower in zeroGramAliases) token = "0g"
                }
                if (parts.none { it.equals(token, ignoreCase = true) }) parts.add(token)
            }
            val confidence = (listOf(anchored.piece) + ordered).minOf { it.confidence }.coerceIn(0, 100)
            val line = OcrTextLine(parts.joinToString(" ").trim(), confidence)
            all.add(anchored.piece.top to line)
            if (anchored in selectedSet) primary.add(anchored.piece.top to line)
        }
        val allSorted = all.sortedBy { it.first }.map { it.second }
        val primarySorted = primary.sortedBy { it.first }.map { it.second }
        return OcrLayout(primarySorted, allSorted, tableCount, ambiguous)
    }
}

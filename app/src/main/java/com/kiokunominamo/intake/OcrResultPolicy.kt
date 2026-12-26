package com.kiokunominamo.intake

enum class OcrNotice {
    MULTIPLE_TABLES,
    ROTATED_FOR_OCR,
    TEXT_REPAIRED,
    INFERRED_FROM_ROW,
    /** User-triggered GB 28050 NRV backfill; the filled fields are low-confidence Review. */
    NRV_BACKFILLED
}

/**
 * Pure post-processing between the OCR parser and the editable Scan UI.
 *
 * - A heuristic pre-table title is never auto-promoted: only an explicitly labelled food name
 *   (with sufficient confidence) is kept. Everything else becomes blank + Review.
 * - Multiple detected tables are never silently trusted. Only the selected table's lines reach
 *   OcrParser, and every positive confidence is capped below the review threshold here.
 * - Orientation retries are recorded so the user can see that the image was turned.
 */
object OcrResultPolicy {
    val alternateRotations = intArrayOf(90, 270, 180)

    fun apply(parsed: OcrDraft, ambiguousTables: Boolean, orientationDegrees: Int): OcrDraft {
        var d = parsed
        if (d.name.isNotBlank() && (!d.nameExplicit || d.nameConfidence < OcrParser.CONFIDENCE_REVIEW)) {
            d = d.copy(name = "", nameConfidence = 0)
        }
        val notices = LinkedHashSet<OcrNotice>(d.notices)
        if (orientationDegrees != 0) notices.add(OcrNotice.ROTATED_FOR_OCR)
        if (ambiguousTables) {
            notices.add(OcrNotice.MULTIPLE_TABLES)
            fun cap(confidence: Int): Int =
                if (confidence > 0) minOf(confidence, OcrParser.CONFIDENCE_REVIEW - 1) else 0
            d = d.copy(
                nameConfidence = cap(d.nameConfidence),
                servingConfidence = cap(d.servingConfidence),
                kcalConfidence = cap(d.kcalConfidence),
                proteinConfidence = cap(d.proteinConfidence),
                carbsConfidence = cap(d.carbsConfidence),
                fatConfidence = cap(d.fatConfidence),
                sodiumConfidence = cap(d.sodiumConfidence)
            )
        }
        return d.copy(notices = notices)
    }

    /** Number of core nutrition values visible in a raw recognition, used to judge orientation. */
    fun numericEvidence(lines: List<OcrTextLine>): Int {
        val d = OcrParser.parse(OcrLineRepair.apply(lines).lines)
        return listOf(d.kcal, d.protein, d.carbs, d.fat).count { it.isNotBlank() }
    }

    fun shouldTryRotation(lines: List<OcrTextLine>): Boolean =
        numericEvidence(lines) == 0 && lines.count { it.text.isNotBlank() } >= 3
}

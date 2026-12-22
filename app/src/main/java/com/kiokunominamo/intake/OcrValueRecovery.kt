package com.kiokunominamo.intake

/**
 * Last-resort geometry recovery for one observed table pattern: OCR recognized "蛋白质" and
 * both gram amounts but lost the adjacent "脂肪" label, so the total-fat value was attached
 * to the protein row. Only the second gram-quantified value is used, only when fat is absent,
 * and only when a separately recognized saturated-fat row also has a gram value. The result
 * is capped below the review threshold and carries an inferred-field notice.
 */
object OcrValueRecovery {
    private val gram = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:g|克|公克)(?![a-z])", RegexOption.IGNORE_CASE)

    private fun compact(text: String): String = text.replace(Regex("\\s+"), "").lowercase()
    private fun normalize(raw: String): String =
        java.math.BigDecimal(raw).stripTrailingZeros().toPlainString()

    fun apply(draft: OcrDraft, lines: List<OcrTextLine>): OcrDraft {
        if (OcrNotice.MULTIPLE_TABLES in draft.notices) return draft
        if (draft.fat.isNotBlank() || draft.protein.isBlank()) return draft
        val saturatedHasValue = lines.any {
            val t = compact(it.text)
            (t.startsWith("一饱和脂肪") || t.startsWith("饱和脂肪") || t.startsWith("饱和脂肪酸") ||
                t.startsWith("saturated")) && gram.containsMatchIn(it.text)
        }
        if (!saturatedHasValue) return draft
        val proteinLine = lines.firstOrNull {
            val t = compact(it.text)
            (t.startsWith("蛋白质") || t.startsWith("蛋白質") || t.startsWith("protein")) &&
                gram.findAll(it.text).count() >= 2
        } ?: return draft
        val values = gram.findAll(proteinLine.text).map { normalize(it.groupValues[1]) }.toList()
        if (values.size < 2 || values[0] != draft.protein) return draft
        return draft.copy(
            fat = values[1],
            fatConfidence = minOf(proteinLine.confidence, OcrParser.CONFIDENCE_REVIEW - 1),
            notices = draft.notices + OcrNotice.INFERRED_FROM_ROW
        )
    }
}

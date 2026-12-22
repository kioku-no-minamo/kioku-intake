package com.kiokunominamo.intake

data class OcrRepairResult(val lines: List<OcrTextLine>, val changed: Boolean)

/**
 * Narrow, auditable OCR repairs for printed units. A changed line is always lowered below the
 * review threshold, so a suggested value can never masquerade as a confident reading.
 *
 * Examples seen in the GB 28050 test set:
 *   "脂肪 4.69 8%" -> "脂肪 4.6g 8%"       (g read as 9)
 *   "脂肪 08" / "脂肪 09 0%" -> "脂肪 0g"    (0g OCR-confused)
 *   "能量 1197手焦" -> "能量 1197千焦"       (千 read as 手)
 *   "OkJ" -> "0kJ"                            (zero read as O)
 *   "碳水化合物 刃57.3克" -> "碳水化合物 57.3克" (stray leading glyph)
 *
 * The parser's stricter extractor still decides whether the repaired text is a complete value;
 * this object never guesses a missing number from NRV or another nutrient.
 */
object OcrLineRepair {
    private val han = "\\u4e00-\\u9fff"
    private val zeroTokens = Regex("(?<![\\p{L}\\p{N}])(?:09|08|o9|b9|6q|0q)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    private val trailingUnit = Regex("(?<![\\d.])(\\d+\\.\\d)[98](?=\\s|$|%)")
    private val strayPrefix = Regex("^((?:蛋白质|蛋白質|脂肪|碳水化合物|碳水)(?:\\s+)?)[$han](?=\\d)")
    private val energyO = Regex("(?<![a-z0-9])okj(?![a-z])", RegexOption.IGNORE_CASE)
    private val energyOCal = Regex("(?<![a-z0-9])okcal(?![a-z])", RegexOption.IGNORE_CASE)
    private val dryJoule = Regex("(?:手|乎|午|干|乾|天)焦")
    private val dryCalorie = Regex("(?:手|乎|午|干|乾|天)卡")

    private fun compact(text: String): String = text.replace(Regex("\\s+"), "").lowercase()

    private fun isPrimaryMacro(text: String): Boolean {
        val t = compact(text)
        return t.startsWith("蛋白质") || t.startsWith("蛋白質") || t.startsWith("protein") ||
            t.startsWith("碳水化合物") || t.startsWith("碳水") || t.startsWith("carbohydrate") ||
            t.startsWith("carbs") || t.startsWith("totalfat") ||
            (t.startsWith("脂肪") && !t.startsWith("脂肪酶")) ||
            Regex("^fats?(?![a-z])").containsMatchIn(t)
    }

    private fun isEnergy(text: String): Boolean {
        val t = compact(text)
        return t.startsWith("能量") || t.startsWith("热量") || t.startsWith("energy") ||
            t.startsWith("calorie") || t.startsWith("能昌") || t.startsWith("能重")
    }

    fun apply(lines: List<OcrTextLine>): OcrRepairResult {
        var any = false
        val out = ArrayList<OcrTextLine>(lines.size)
        for (line in lines) {
            val original = line.text
            var text = original
            text = dryJoule.replace(text, "千焦")
            text = dryCalorie.replace(text, "千卡")
            text = text.replace("碳水花合物", "碳水化合物")
                .replace("碳水华合物", "碳水化合物")
                .replace("炭水化合物", "碳水化合物")
                .replace("炭水花合物", "碳水化合物")
            if (isEnergy(text)) {
                text = energyO.replace(text, "0kJ")
                text = energyOCal.replace(text, "0kcal")
            }
            if (isPrimaryMacro(text)) {
                text = zeroTokens.replace(text, "0g")
                text = trailingUnit.replace(text) { "${it.groupValues[1]}g" }
                text = strayPrefix.replace(text) { it.groupValues[1] }
            }
            val changed = text != original
            if (changed) any = true
            out.add(
                if (changed) OcrTextLine(text, minOf(line.confidence, OcrParser.CONFIDENCE_REVIEW - 1))
                else line
            )
        }
        return OcrRepairResult(out, any)
    }
}

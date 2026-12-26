package com.kiokunominamo.intake

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Pure-Kotlin helpers behind the Scan page conversion controls. Nothing here touches Android,
 * the database or the network: every function takes the editable text as-is, returns normalized
 * decimal text (at most [OcrConversions.DISPLAY_DECIMALS] places, trailing zeros stripped) or
 * null/blank when the input cannot be converted safely.
 *
 * The saved custom-food model is always kcal and per serving. The UI may show/enter energy in
 * kJ and nutrients per 100 g / 100 mL; these helpers do the real arithmetic in both directions.
 */

/** Which unit the editable Scan energy field currently shows. Saved foods always store kcal. */
enum class OcrEnergyUnit { KCAL, KJ }

/** An editable nutrient field that can be scaled or recovered from a recognized NRV%. */
enum class OcrNutrient { ENERGY, PROTEIN, CARBS, FAT, SODIUM }

/** The five editable Scan nutrient fields. [energy] is in the currently displayed energy unit. */
data class OcrFormValues(
    val energy: String,
    val protein: String,
    val carbs: String,
    val fat: String,
    val sodiumMg: String
)

/**
 * Outcome of a user-triggered NRV backfill. [filled] holds only the fields that were blank and
 * actually got a value (a field whose NRV-derived value exceeds the custom-food bounds is left
 * blank and not listed). [draft] is the label-basis draft after the fill.
 */
data class OcrNrvBackfill(val draft: OcrDraft, val filled: Set<OcrNutrient>) {
    val changed: Boolean get() = filled.isNotEmpty()
}

object OcrConversions {
    /** Energy: 1 kcal = 4.184 kJ. */
    private val KJ_PER_KCAL = BigDecimal("4.184")
    private val HUNDRED = BigDecimal("100")

    /** GB 28050 nutrient reference values (NRV). */
    const val ENERGY_NRV_KJ = 8400.0
    const val PROTEIN_NRV_G = 60.0
    const val FAT_NRV_G = 60.0
    const val CARBS_NRV_G = 300.0
    const val SODIUM_NRV_MG = 2000.0

    /** Editable nutrient inputs accept/display at most this many decimal places. */
    const val DISPLAY_DECIMALS = 2

    /** Back-calculated values are prefilled below the review threshold, never as confident. */
    const val REVIEW_CONFIDENCE = OcrParser.CONFIDENCE_REVIEW - 1

    /**
     * Mirrors the custom-food maxima in IntakeRules (kept local because this pure helper has no
     * dependency on the intake domain) so an NRV backfill can never invent an unsavable value.
     */
    const val MAX_KCAL = 5000.0
    const val MAX_MACRO_G = 1000.0
    const val MAX_SODIUM_MG = 50_000.0

    private val DECIMAL_PATTERN = Regex("""^(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+)$""")

    /**
     * Parses a trimmed, non-negative plain decimal (ASCII digits, optional fraction). Returns
     * null for blank text, signs, commas, exponents and anything non-numeric.
     */
    fun parseDecimal(text: String): BigDecimal? {
        var t = text.trim()
        if (t.startsWith("+")) t = t.substring(1)
        if (t.isEmpty() || t.startsWith("-")) return null
        if (!DECIMAL_PATTERN.matches(t)) return null
        return try {
            BigDecimal(t)
        } catch (e: Exception) {
            null
        }
    }

    /** HALF_UP to [DISPLAY_DECIMALS], trailing zeros stripped, always plain notation ("0" for zero). */
    fun formatDecimal(value: BigDecimal): String {
        val rounded = value.setScale(DISPLAY_DECIMALS, RoundingMode.HALF_UP)
        if (rounded.compareTo(BigDecimal.ZERO) == 0) return "0"
        return rounded.stripTrailingZeros().toPlainString()
    }

    /** kcal -> kJ with the label conversion 4.184, two-decimal HALF_UP. Blank on invalid input. */
    fun kcalToKj(kcalText: String): String {
        val kcal = parseDecimal(kcalText) ?: return ""
        return formatDecimal(kcal.multiply(KJ_PER_KCAL))
    }

    /** kJ -> kcal with the label conversion 4.184, two-decimal HALF_UP. Blank on invalid input. */
    fun kjToKcal(kjText: String): String {
        val kj = parseDecimal(kjText) ?: return ""
        return formatDecimal(kj.divide(KJ_PER_KCAL, DISPLAY_DECIMALS, RoundingMode.HALF_UP))
    }

    /** Null when [text] is blank or not a plain non-negative decimal. */
    fun convertEnergy(text: String, from: OcrEnergyUnit, to: OcrEnergyUnit): String? {
        val value = parseDecimal(text) ?: return null
        if (from == to) return formatDecimal(value)
        return if (from == OcrEnergyUnit.KCAL) {
            formatDecimal(value.multiply(KJ_PER_KCAL))
        } else {
            formatDecimal(value.divide(KJ_PER_KCAL, DISPLAY_DECIMALS, RoundingMode.HALF_UP))
        }
    }

    /**
     * Multiplies [valueText] by [numerator] / [denominator] and rounds HALF_UP to two decimals.
     * Null when any input is malformed or a scale factor is non-positive. Used for serving-size
     * edits and for the per-100 <-> per-serving conversion.
     */
    fun scale(valueText: String, numerator: String, denominator: String): String? {
        val value = parseDecimal(valueText) ?: return null
        val n = parseDecimal(numerator) ?: return null
        val d = parseDecimal(denominator) ?: return null
        if (n.signum() <= 0 || d.signum() <= 0) return null
        return formatDecimal(value.multiply(n).divide(d, DISPLAY_DECIMALS, RoundingMode.HALF_UP))
    }

    /** True when the text is a plain decimal greater than zero (a usable serving amount). */
    fun validServingAmount(text: String): Boolean =
        parseDecimal(text)?.let { it.signum() > 0 } == true

    /**
     * Converts one non-blank nutrient value between the label basis and per serving.
     * - per 100 g/mL -> per serving: value * servingAmount / 100
     * - per serving -> per 100 g/mL: value * 100 / servingAmount
     * Returns null for an invalid value, missing/non-positive serving amount, UNKNOWN basis, or
     * a per-100 g <-> per-100 mL switch (which would need a density, not a serving amount).
     */
    fun convertBasisValue(
        valueText: String,
        from: OcrBasis,
        to: OcrBasis,
        servingAmount: String
    ): String? {
        val value = parseDecimal(valueText) ?: return null
        if (from == OcrBasis.UNKNOWN || to == OcrBasis.UNKNOWN) return null
        if (from == to) return formatDecimal(value)
        val amount = parseDecimal(servingAmount) ?: return null
        if (amount.signum() <= 0) return null
        val fromPer100 = from == OcrBasis.PER_100_G || from == OcrBasis.PER_100_ML
        val toPer100 = to == OcrBasis.PER_100_G || to == OcrBasis.PER_100_ML
        return when {
            fromPer100 && to == OcrBasis.PER_SERVING ->
                scale(valueText, formatDecimal(amount), "100")
            from == OcrBasis.PER_SERVING && toPer100 ->
                scale(valueText, "100", formatDecimal(amount))
            else -> null
        }
    }

    /**
     * Scales all five editable values for a basis switch. Blank fields stay blank; any non-blank
     * malformed field or invalid serving amount makes the whole conversion return null so the UI
     * can refuse to partially convert. [OcrFormValues.energy] may be kcal or kJ: the factor is
     * linear, so it scales either displayed energy unit correctly.
     */
    fun convertBasis(
        values: OcrFormValues,
        from: OcrBasis,
        to: OcrBasis,
        servingAmount: String
    ): OcrFormValues? {
        if (from == OcrBasis.UNKNOWN || to == OcrBasis.UNKNOWN) return null
        if (from != to) {
            val validPair = if (from == OcrBasis.PER_SERVING) {
                to == OcrBasis.PER_100_G || to == OcrBasis.PER_100_ML
            } else {
                to == OcrBasis.PER_SERVING
            }
            if (!validPair || !validServingAmount(servingAmount)) return null
        }
        fun cv(text: String): String? {
            if (text.isBlank()) return ""
            return convertBasisValue(text, from, to, servingAmount)
        }
        val energy = cv(values.energy) ?: return null
        val protein = cv(values.protein) ?: return null
        val carbs = cv(values.carbs) ?: return null
        val fat = cv(values.fat) ?: return null
        val sodium = cv(values.sodiumMg) ?: return null
        return OcrFormValues(energy, protein, carbs, fat, sodium)
    }

    /**
     * "30 g" / "30 ml" description for a serving amount, suitable for the custom-food serving
     * field (recognized by IntakeRules.scaledServingAmount). Blank when invalid/unit unknown.
     */
    fun servingDescription(servingAmount: String, unit: OcrServingUnit): String {
        val amount = parseDecimal(servingAmount) ?: return ""
        if (amount.signum() <= 0) return ""
        return when (unit) {
            OcrServingUnit.GRAM -> formatDecimal(amount) + " g"
            OcrServingUnit.MILLILITER -> formatDecimal(amount) + " ml"
            OcrServingUnit.UNKNOWN -> ""
        }
    }

    /**
     * GB 28050 back-calculation for blank fields whose row carried one clear NRV%.
     *
     * Conservative rules:
     *  - Only blank amounts are filled. A present value (confident or low-confidence) is never
     *    overwritten; fields without a recognized NRV% stay blank.
     *  - References are GB 28050 NRV: energy 8400 kJ, protein 60 g, fat 60 g, carbs 300 g,
     *    sodium 2000 mg. Only the percentage on that nutrient's own row (already gated by the
     *    parser on an NRV column) is used.
     *  - Energy is computed in kJ; a printed kJ value wins, otherwise a printed kcal value is
     *    converted with 4.184, otherwise NRV% * 8400 kJ is converted to the canonical kcal.
     *  - Every filled field is set to [REVIEW_CONFIDENCE] (64, below the 65 review threshold)
     *    and the draft gains [OcrNotice.NRV_BACKFILLED]. Values above the custom-food limits
     *    (or malformed) are not filled.
     */
    fun fillMissingFromNrv(draft: OcrDraft): OcrNrvBackfill {
        var d = draft
        val filled = LinkedHashSet<OcrNutrient>()

        if (d.kcal.isBlank() && parseDecimal(d.energyNrvPercent) != null) {
            val printedKj = parseDecimal(d.energyKj)
            val printedKcal = parseDecimal(d.energyKcal)
            val kjText: String? = when {
                printedKj != null -> formatDecimal(printedKj)
                printedKcal != null -> formatDecimal(printedKcal.multiply(KJ_PER_KCAL))
                else -> nrvAmount(d.energyNrvPercent, "8400")
            }
            if (kjText != null) {
                val kcalText = formatDecimal(
                    parseDecimal(kjText)!!.divide(KJ_PER_KCAL, DISPLAY_DECIMALS, RoundingMode.HALF_UP)
                )
                if (withinLimit(kcalText, MAX_KCAL)) {
                    d = d.copy(
                        kcal = kcalText,
                        energyKj = kjText,
                        kcalConfidence = REVIEW_CONFIDENCE
                    )
                    filled.add(OcrNutrient.ENERGY)
                }
            }
        }

        if (d.protein.isBlank()) {
            val value = nrvAmount(d.proteinNrvPercent, "60")
            if (value != null && withinLimit(value, MAX_MACRO_G)) {
                d = d.copy(protein = value, proteinConfidence = REVIEW_CONFIDENCE)
                filled.add(OcrNutrient.PROTEIN)
            }
        }
        if (d.carbs.isBlank()) {
            val value = nrvAmount(d.carbsNrvPercent, "300")
            if (value != null && withinLimit(value, MAX_MACRO_G)) {
                d = d.copy(carbs = value, carbsConfidence = REVIEW_CONFIDENCE)
                filled.add(OcrNutrient.CARBS)
            }
        }
        if (d.fat.isBlank()) {
            val value = nrvAmount(d.fatNrvPercent, "60")
            if (value != null && withinLimit(value, MAX_MACRO_G)) {
                d = d.copy(fat = value, fatConfidence = REVIEW_CONFIDENCE)
                filled.add(OcrNutrient.FAT)
            }
        }
        if (d.sodiumMg.isBlank()) {
            val value = nrvAmount(d.sodiumNrvPercent, "2000")
            if (value != null && withinLimit(value, MAX_SODIUM_MG)) {
                d = d.copy(sodiumMg = value, sodiumConfidence = REVIEW_CONFIDENCE)
                filled.add(OcrNutrient.SODIUM)
            }
        }

        if (filled.isNotEmpty()) {
            d = d.copy(notices = d.notices + OcrNotice.NRV_BACKFILLED)
        }
        return OcrNrvBackfill(d, filled)
    }

    /** Percentage * reference / 100, rounded HALF_UP to two decimals; null for blank/invalid. */
    private fun nrvAmount(percentText: String, reference: String): String? {
        val percent = parseDecimal(percentText) ?: return null
        return formatDecimal(
            percent.multiply(BigDecimal(reference)).divide(HUNDRED, DISPLAY_DECIMALS, RoundingMode.HALF_UP)
        )
    }

    private fun withinLimit(valueText: String, max: Double): Boolean {
        val value = parseDecimal(valueText) ?: return false
        return value <= BigDecimal.valueOf(max)
    }
}

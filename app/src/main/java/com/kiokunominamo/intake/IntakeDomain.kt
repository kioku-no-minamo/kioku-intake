package com.kiokunominamo.intake

import kotlin.math.round
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Fixed one-decimal nutrient readout for the Home summary card. Snap via two decimals first
 * (the stored/displayed input precision) so 11.0 × 0.35 shows 3.9 rather than binary-noise 3.8.
 */
internal fun fmtOneDecimal(value: Double): String {
    if (!value.isFinite()) return "0.0"
    return BigDecimal.valueOf(value)
        .setScale(2, RoundingMode.HALF_UP)
        .setScale(1, RoundingMode.HALF_UP)
        .toPlainString()
}

/** Amount consumed when a serving's printed g/ml quantity is scaled by servings. */
data class ScaledServingAmount(val value: Double, val unit: String)

/**
 * Pure-Kotlin nutrition intake domain: no Android types, no external libraries.
 * Nutrition numbers are estimates for keeping a food record, not medical advice.
 */

/** Meal slots, persisted by [key] and displayed in declaration order. */
enum class Meal(val key: String) {
    BREAKFAST("breakfast"),
    LUNCH("lunch"),
    DINNER("dinner"),
    SNACK("snack");

    companion object {
        /** Returns the meal for a stored key, or null when the key is unknown. */
        fun fromKey(key: String): Meal? = entries.firstOrNull { it.key == key }
    }
}

/** Per-serving nutrition for a [Food], or a summed total when returned by [IntakeMath]. */
data class Nutrition(
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    /** Sodium in milligrams. Zero also covers legacy records created before sodium was tracked. */
    val sodiumMg: Double = 0.0
) {
    /** The per-serving values multiplied by [quantity]. */
    fun scaled(quantity: Double): Nutrition = Nutrition(
        kcal = kcal * quantity,
        proteinG = proteinG * quantity,
        carbsG = carbsG * quantity,
        fatG = fatG * quantity,
        sodiumMg = sodiumMg * quantity
    )

    operator fun plus(other: Nutrition): Nutrition = Nutrition(
        kcal = kcal + other.kcal,
        proteinG = proteinG + other.proteinG,
        carbsG = carbsG + other.carbsG,
        fatG = fatG + other.fatG,
        sodiumMg = sodiumMg + other.sodiumMg
    )

    operator fun minus(other: Nutrition): Nutrition = Nutrition(
        kcal = kcal - other.kcal,
        proteinG = proteinG - other.proteinG,
        carbsG = carbsG - other.carbsG,
        fatG = fatG - other.fatG,
        sodiumMg = sodiumMg - other.sodiumMg
    )

    /** True when all five fields are exactly zero. */
    fun isZero(): Boolean =
        kcal == 0.0 && proteinG == 0.0 && carbsG == 0.0 && fatG == 0.0 && sodiumMg == 0.0

    companion object {
        val ZERO = Nutrition(kcal = 0.0, proteinG = 0.0, carbsG = 0.0, fatG = 0.0, sodiumMg = 0.0)
    }
}

/**
 * A food definition. Built-in foods carry a stable [builtInKey] and Chinese fallback
 * [name]/[serving]; custom foods have a null key and user-entered text.
 * An [id] of 0 means the repository has not assigned a database id yet.
 */
data class Food(
    val id: Long = 0,
    val builtInKey: String? = null,
    val name: String,
    val serving: String,
    val unit: Nutrition
) {
    val isBuiltIn: Boolean get() = builtInKey != null
}

/**
 * One logged serving of food. The food name, serving text and per-serving [unit] are
 * snapshotted so later edits to the food do not rewrite history.
 */
data class IntakeEntry(
    val id: Long = 0,
    val epochDay: Long,
    val meal: Meal,
    val foodId: Long? = null,
    val foodKey: String? = null,
    val foodName: String,
    val serving: String,
    val quantity: Double,
    val unit: Nutrition,
    val createdAt: Long = 0
) {
    /** [unit] scaled by [quantity]; copies with new values recompute it. */
    val total: Nutrition = unit.scaled(quantity)
}

/**
 * Daily reference targets. [DEFAULT] is only an editable reference starting point,
 * not personalized advice.
 */
data class DailyPlan(
    val kcal: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double
) {
    /** The same targets as a [Nutrition], in kcal / grams / grams / grams order. */
    fun toNutrition(): Nutrition = Nutrition(kcal.toDouble(), proteinG, carbsG, fatG)

    companion object {
        /** Modifiable reference starting point: 2000 kcal, 100 g protein, 250 g carbs, 65 g fat. */
        val DEFAULT = DailyPlan(kcal = 2000, proteinG = 100.0, carbsG = 250.0, fatG = 65.0)
    }
}

/**
 * Stable validation error codes. The UI maps each code to factual localized copy;
 * the numeric bounds live in [IntakeRules] constants.
 */
enum class IntakeError {
    QUANTITY_FORMAT,
    QUANTITY_OUT_OF_RANGE,

    PLAN_KCAL_FORMAT,
    PLAN_KCAL_OUT_OF_RANGE,
    PLAN_PROTEIN_FORMAT,
    PLAN_PROTEIN_OUT_OF_RANGE,
    PLAN_CARBS_FORMAT,
    PLAN_CARBS_OUT_OF_RANGE,
    PLAN_FAT_FORMAT,
    PLAN_FAT_OUT_OF_RANGE,

    FOOD_NAME_BLANK,
    FOOD_NAME_TOO_LONG,
    FOOD_SERVING_BLANK,
    FOOD_SERVING_TOO_LONG,
    FOOD_KCAL_FORMAT,
    FOOD_KCAL_OUT_OF_RANGE,
    FOOD_PROTEIN_FORMAT,
    FOOD_PROTEIN_OUT_OF_RANGE,
    FOOD_CARBS_FORMAT,
    FOOD_CARBS_OUT_OF_RANGE,
    FOOD_FAT_FORMAT,
    FOOD_FAT_OUT_OF_RANGE,
    FOOD_SODIUM_FORMAT,
    FOOD_SODIUM_OUT_OF_RANGE
}

/** Outcome of validating user-entered text: a typed value or a stable error code. */
sealed class IntakeResult<out T> {
    data class Valid<T>(val value: T) : IntakeResult<T>()
    data class Invalid(val error: IntakeError) : IntakeResult<Nothing>()

    val isValid: Boolean get() = this is Valid
    val valueOrNull: T? get() = when (this) {
        is Valid -> value
        is Invalid -> null
    }
    val errorOrNull: IntakeError? get() = when (this) {
        is Valid -> null
        is Invalid -> error
    }

    fun <R> fold(onValid: (T) -> R, onInvalid: (IntakeError) -> R): R = when (this) {
        is Valid -> onValid(value)
        is Invalid -> onInvalid(error)
    }
}

/** Validation and parsing rules for quantities, daily plans and custom foods. */
object IntakeRules {
    const val QUANTITY_MIN = 0.25
    const val QUANTITY_MAX = 50.0
    const val QUANTITY_STEP = 0.5

    /** Decimal places accepted for a quantity or a custom-food value. */
    const val VALUE_DECIMALS = 2

    const val FOOD_NAME_MAX = 60
    const val FOOD_SERVING_MAX = 30
    const val FOOD_KCAL_MIN = 0.0
    const val FOOD_KCAL_MAX = 5000.0
    const val FOOD_MACRO_MIN = 0.0
    const val FOOD_MACRO_MAX = 1000.0
    const val FOOD_SODIUM_MIN = 0.0
    const val FOOD_SODIUM_MAX = 50_000.0

    /**
     * General-adult daily sodium reference ceiling (WHO guidance is below 2 g sodium/day).
     * This is a non-personalized Home reference, not an editable plan target or medical advice.
     */
    const val SODIUM_DAILY_REFERENCE_MG = 2000.0

    /** Daily plan macros take at most one decimal place, per docs/PRODUCT.md. */
    const val PLAN_MACRO_DECIMALS = 1
    const val PLAN_KCAL_MIN = 1
    const val PLAN_KCAL_MAX = 20_000
    const val PLAN_MACRO_MIN = 0.0
    const val PLAN_MACRO_MAX = 2000.0

    private val DECIMAL_PATTERN = Regex("""^[+-]?(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+)$""")
    private val INTEGER_PATTERN = Regex("""^[+-]?[0-9]+$""")

    /**
     * Parses a trimmed ASCII decimal (full-width digits and separators are normalized)
     * with at most [VALUE_DECIMALS] decimal places. Returns null for malformed text,
     * NaN/Infinity and values outside [QUANTITY_MIN]..[QUANTITY_MAX].
     */
    fun parseQuantity(text: String): Double? = parseQuantityResult(text).valueOrNull

    /** Same parse as [parseQuantity], with a stable error code for UI copy. */
    fun parseQuantityResult(text: String): IntakeResult<Double> {
        val value = parseDecimal(text, VALUE_DECIMALS) ?: return IntakeResult.Invalid(IntakeError.QUANTITY_FORMAT)
        if (value < QUANTITY_MIN || value > QUANTITY_MAX) {
            return IntakeResult.Invalid(IntakeError.QUANTITY_OUT_OF_RANGE)
        }
        return IntakeResult.Valid(value)
    }

    private val SERVING_AMOUNT_REGEX = Regex(
        "(?i)(?<![a-z])(\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?)\\s*(毫升|ml|克|g)(?![a-z])"
    )

    /**
     * Reads the printed gram/millilitre amount of one serving and scales it by [quantity].
     * Examples: "100 g" ×0.35 -> 35 g; "1 碗（150 g）" ×0.5 -> 75 g; "1 杯（300 ml）" -> ml.
     * Returns null when the serving text has no unambiguous g/ml amount (e.g. "1 份" or "5 mg").
     */
    fun scaledServingAmount(serving: String, quantity: Double): ScaledServingAmount? {
        if (!quantity.isFinite() || quantity <= 0.0) return null
        val match = SERVING_AMOUNT_REGEX.find(serving) ?: return null
        val base = match.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        val unit = when (match.groupValues[2].lowercase(Locale.ROOT)) {
            "g", "克" -> "g"
            "ml", "毫升" -> "ml"
            else -> return null
        }
        val value = base * quantity
        if (!value.isFinite() || value <= 0.0) return null
        return ScaledServingAmount(value, unit)
    }

    /**
     * Adds [steps] increments of [QUANTITY_STEP] to [current], rounds to
     * [VALUE_DECIMALS] and clamps the result to [QUANTITY_MIN]..[QUANTITY_MAX].
     * A non-finite [current] starts from [QUANTITY_MIN].
     */
    fun adjustQuantity(current: Double, steps: Int): Double {
        val base = if (current.isFinite()) current else QUANTITY_MIN
        val clamped = (base + steps * QUANTITY_STEP).coerceIn(QUANTITY_MIN, QUANTITY_MAX)
        return round(clamped * 100.0) / 100.0
    }

    /**
     * Validates daily plan fields. Kcal must be a whole number in
     * [PLAN_KCAL_MIN]..[PLAN_KCAL_MAX]; macros accept up to [PLAN_MACRO_DECIMALS] decimal
     * places in [PLAN_MACRO_MIN]..[PLAN_MACRO_MAX]. The first error in kcal, protein,
     * carbs, fat order is returned. No personalization or medical judgement is applied.
     */
    fun validatePlan(kcalText: String, proteinText: String, carbsText: String, fatText: String): IntakeResult<DailyPlan> {
        val kcal = when (val parsed = parsePlanKcal(kcalText)) {
            is IntakeResult.Valid -> parsed.value
            is IntakeResult.Invalid -> return parsed
        }
        val protein = when (val parsed = parsePlanMacro(proteinText, IntakeError.PLAN_PROTEIN_FORMAT, IntakeError.PLAN_PROTEIN_OUT_OF_RANGE)) {
            is IntakeResult.Valid -> parsed.value
            is IntakeResult.Invalid -> return parsed
        }
        val carbs = when (val parsed = parsePlanMacro(carbsText, IntakeError.PLAN_CARBS_FORMAT, IntakeError.PLAN_CARBS_OUT_OF_RANGE)) {
            is IntakeResult.Valid -> parsed.value
            is IntakeResult.Invalid -> return parsed
        }
        val fat = when (val parsed = parsePlanMacro(fatText, IntakeError.PLAN_FAT_FORMAT, IntakeError.PLAN_FAT_OUT_OF_RANGE)) {
            is IntakeResult.Valid -> parsed.value
            is IntakeResult.Invalid -> return parsed
        }
        return IntakeResult.Valid(DailyPlan(kcal = kcal, proteinG = protein, carbsG = carbs, fatG = fat))
    }

    /**
     * Validates a custom food. Name is trimmed and must be 1..[FOOD_NAME_MAX] chars;
     * serving is trimmed and must be 1..[FOOD_SERVING_MAX] chars. Kcal is 0..[FOOD_KCAL_MAX]
     * (0 is allowed, e.g. water) and each macro is 0..[FOOD_MACRO_MAX] grams, with at most
     * [VALUE_DECIMALS] decimals. The first error in the argument order is returned.
     * On success the value is a new custom [Food] with id 0 and a null builtInKey.
     */
    fun validateCustomFood(
        name: String,
        serving: String,
        kcalText: String,
        proteinText: String,
        carbsText: String,
        fatText: String,
        sodiumText: String = "0"
    ): IntakeResult<Food> {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return IntakeResult.Invalid(IntakeError.FOOD_NAME_BLANK)
        if (cleanName.length > FOOD_NAME_MAX) return IntakeResult.Invalid(IntakeError.FOOD_NAME_TOO_LONG)

        val cleanServing = serving.trim()
        if (cleanServing.isEmpty()) return IntakeResult.Invalid(IntakeError.FOOD_SERVING_BLANK)
        if (cleanServing.length > FOOD_SERVING_MAX) return IntakeResult.Invalid(IntakeError.FOOD_SERVING_TOO_LONG)

        val kcal = when (
            val parsed = parseRangedDecimal(
                kcalText, FOOD_KCAL_MIN, FOOD_KCAL_MAX,
                IntakeError.FOOD_KCAL_FORMAT, IntakeError.FOOD_KCAL_OUT_OF_RANGE
            )
        ) {
            is IntakeResult.Valid -> parsed.value
            is IntakeResult.Invalid -> return parsed
        }
        val protein = when (
            val parsed = parseRangedDecimal(
                proteinText, FOOD_MACRO_MIN, FOOD_MACRO_MAX,
                IntakeError.FOOD_PROTEIN_FORMAT, IntakeError.FOOD_PROTEIN_OUT_OF_RANGE
            )
        ) {
            is IntakeResult.Valid -> parsed.value
            is IntakeResult.Invalid -> return parsed
        }
        val carbs = when (
            val parsed = parseRangedDecimal(
                carbsText, FOOD_MACRO_MIN, FOOD_MACRO_MAX,
                IntakeError.FOOD_CARBS_FORMAT, IntakeError.FOOD_CARBS_OUT_OF_RANGE
            )
        ) {
            is IntakeResult.Valid -> parsed.value
            is IntakeResult.Invalid -> return parsed
        }
        val fat = when (
            val parsed = parseRangedDecimal(
                fatText, FOOD_MACRO_MIN, FOOD_MACRO_MAX,
                IntakeError.FOOD_FAT_FORMAT, IntakeError.FOOD_FAT_OUT_OF_RANGE
            )
        ) {
            is IntakeResult.Valid -> parsed.value
            is IntakeResult.Invalid -> return parsed
        }
        val sodium = when (
            val parsed = parseRangedDecimal(
                sodiumText, FOOD_SODIUM_MIN, FOOD_SODIUM_MAX,
                IntakeError.FOOD_SODIUM_FORMAT, IntakeError.FOOD_SODIUM_OUT_OF_RANGE
            )
        ) {
            is IntakeResult.Valid -> parsed.value
            is IntakeResult.Invalid -> return parsed
        }

        return IntakeResult.Valid(
            Food(
                id = 0,
                builtInKey = null,
                name = cleanName,
                serving = cleanServing,
                unit = Nutrition(
                    kcal = kcal, proteinG = protein, carbsG = carbs, fatG = fat,
                    sodiumMg = sodium
                )
            )
        )
    }

    private fun parsePlanKcal(text: String): IntakeResult<Int> {
        val normalized = normalizeNumber(text)
        if (!INTEGER_PATTERN.matches(normalized)) return IntakeResult.Invalid(IntakeError.PLAN_KCAL_FORMAT)
        val value = normalized.toLongOrNull() ?: return IntakeResult.Invalid(IntakeError.PLAN_KCAL_OUT_OF_RANGE)
        if (value < PLAN_KCAL_MIN || value > PLAN_KCAL_MAX) {
            return IntakeResult.Invalid(IntakeError.PLAN_KCAL_OUT_OF_RANGE)
        }
        return IntakeResult.Valid(value.toInt())
    }

    private fun parsePlanMacro(text: String, formatError: IntakeError, rangeError: IntakeError): IntakeResult<Double> =
        parseRangedDecimal(text, PLAN_MACRO_MIN, PLAN_MACRO_MAX, formatError, rangeError, PLAN_MACRO_DECIMALS)

    private fun parseRangedDecimal(
        text: String,
        min: Double,
        max: Double,
        formatError: IntakeError,
        rangeError: IntakeError,
        maxDecimals: Int = VALUE_DECIMALS
    ): IntakeResult<Double> {
        val value = parseDecimal(text, maxDecimals) ?: return IntakeResult.Invalid(formatError)
        if (value < min || value > max) return IntakeResult.Invalid(rangeError)
        return IntakeResult.Valid(value)
    }

    /** Null when the text is not a finite decimal with at most [maxDecimals] decimal places. */
    private fun parseDecimal(text: String, maxDecimals: Int): Double? {
        val normalized = normalizeNumber(text)
        if (!DECIMAL_PATTERN.matches(normalized)) return null
        val dot = normalized.indexOf('.')
        if (dot >= 0 && normalized.length - dot - 1 > maxDecimals) return null
        val value = normalized.toDoubleOrNull() ?: return null
        if (!value.isFinite()) return null
        return if (value == 0.0) 0.0 else value
    }

    /** Trims and folds full-width digits, full-width period, plus and minus to ASCII. */
    private fun normalizeNumber(text: String): String {
        val trimmed = text.trim()
        val out = StringBuilder(trimmed.length)
        for (ch in trimmed) {
            out.append(
                when (ch) {
                    in '０'..'９' -> '0' + (ch - '０')
                    '．' -> '.'
                    '＋' -> '+'
                    '－' -> '-'
                    else -> ch
                }
            )
        }
        return out.toString()
    }
}

/** Pure math over logged entries and targets. */
object IntakeMath {
    /** Sum of every entry's [IntakeEntry.total]; empty input yields [Nutrition.ZERO]. */
    fun summarize(entries: Iterable<IntakeEntry>): Nutrition {
        var kcal = 0.0
        var proteinG = 0.0
        var carbsG = 0.0
        var fatG = 0.0
        var sodiumMg = 0.0
        for (entry in entries) {
            val total = entry.total
            kcal += total.kcal
            proteinG += total.proteinG
            carbsG += total.carbsG
            fatG += total.fatG
            sodiumMg += total.sodiumMg
        }
        return Nutrition(kcal, proteinG, carbsG, fatG, sodiumMg)
    }

    /**
     * Totals for every [Meal] in declaration order. Meals without entries map to
     * [Nutrition.ZERO], so the result always has four keys.
     */
    fun totalsByMeal(entries: Iterable<IntakeEntry>): Map<Meal, Nutrition> {
        val totals = LinkedHashMap<Meal, Nutrition>()
        for (meal in Meal.entries) totals[meal] = Nutrition.ZERO
        for (entry in entries) {
            totals[entry.meal] = totals.getValue(entry.meal) + entry.total
        }
        return totals
    }

    /** Target minus total per field; negative values mean the total exceeds the target. */
    fun remaining(target: Nutrition, total: Nutrition): Nutrition = target - total

    /** [DailyPlan] convenience overload of [remaining]. */
    fun remaining(target: DailyPlan, total: Nutrition): Nutrition = remaining(target.toNutrition(), total)

    /**
     * Fraction of [target] reached, clamped to 0..1. A zero, negative or NaN target,
     * and a NaN or non-positive value, all yield 0.0.
     */
    fun progress(value: Double, target: Double): Double {
        if (!(target > 0.0) || value.isNaN() || value <= 0.0) return 0.0
        if (value >= target) return 1.0
        return value / target
    }

    /** Amount above [target], or 0.0 when value is at or below the target. */
    fun overAmount(value: Double, target: Double): Double = if (value > target) value - target else 0.0
}

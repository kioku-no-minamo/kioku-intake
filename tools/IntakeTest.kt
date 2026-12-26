package com.kiokunominamo.intake

import kotlin.math.abs
import kotlin.system.exitProcess
import java.time.LocalDate

/**
 * Pure-JVM assertions for the intake domain. No Android, no Gradle:
 * `tools/test_intake.ps1` compiles this together with the domain sources and runs it.
 */

private var passed = 0
private var failed = 0

private fun check(name: String, condition: Boolean, detail: String = "") {
    if (condition) {
        passed++
        println("  PASS  $name")
    } else {
        failed++
        println("  FAIL  $name" + if (detail.isEmpty()) "" else "  [$detail]")
    }
}

private const val EPS = 1e-9

private fun close(a: Double, b: Double, eps: Double = EPS): Boolean = abs(a - b) <= eps

private fun close(a: Nutrition, b: Nutrition, eps: Double = EPS): Boolean =
    close(a.kcal, b.kcal, eps) && close(a.proteinG, b.proteinG, eps) &&
        close(a.carbsG, b.carbsG, eps) && close(a.fatG, b.fatG, eps) &&
        close(a.sodiumMg, b.sodiumMg, eps)

private val unitA = Nutrition(kcal = 100.0, proteinG = 10.0, carbsG = 20.0, fatG = 5.0)
private val unitB = Nutrition(kcal = 50.0, proteinG = 4.0, carbsG = 8.0, fatG = 1.0)

private fun entry(
    meal: Meal,
    quantity: Double = 1.0,
    unit: Nutrition = unitA,
    day: Long = 20_000L,
    createdAt: Long = 0L
): IntakeEntry = IntakeEntry(
    epochDay = day,
    meal = meal,
    foodKey = "test_food",
    foodName = "测试食物",
    serving = "1 份",
    quantity = quantity,
    unit = unit,
    createdAt = createdAt
)

private fun planError(
    kcal: String = "2000",
    protein: String = "100",
    carbs: String = "250",
    fat: String = "65",
    sodium: String = ""
): IntakeError? = IntakeRules.validatePlan(kcal, protein, carbs, fat, sodium).errorOrNull

private fun foodError(
    name: String = "燕麦碗",
    serving: String = "1 碗",
    kcal: String = "300",
    protein: String = "10",
    carbs: String = "50",
    fat: String = "8",
    sodium: String = "0"
): IntakeError? = IntakeRules.validateCustomFood(name, serving, kcal, protein, carbs, fat, sodium).errorOrNull

fun main() {
    println("intake domain tests")

    // ---- Meal, plan defaults, nutrition math ----

    check(
        "Meal keys are ordered breakfast, lunch, dinner, snack",
        Meal.entries.map { it.key } == listOf("breakfast", "lunch", "dinner", "snack") &&
            Meal.fromKey("lunch") == Meal.LUNCH && Meal.fromKey("brunch") == null
    )
    check(
        "DailyPlan.DEFAULT is the editable reference starting point",
        DailyPlan.DEFAULT == DailyPlan(2000, 100.0, 250.0, 65.0) &&
            DailyPlan.DEFAULT.copy(proteinG = 120.0).proteinG == 120.0
    )

    val perServing = Nutrition(174.0, 9.0, 38.4, 0.5)
    check(
        "Nutrition.scaled multiplies every field",
        close(perServing.scaled(1.5), Nutrition(261.0, 13.5, 57.6, 0.75))
    )
    check(
        "Zero scaling and Nutrition.ZERO are zero; real food is not",
        perServing.scaled(0.0).isZero() && Nutrition.ZERO.isZero() && !perServing.isZero()
    )
    check(
        "Nutrition.plus adds component-wise",
        close(unitA + unitB, Nutrition(150.0, 14.0, 28.0, 6.0))
    )
    check(
        "Nutrition.minus subtracts component-wise",
        close(unitA - unitB, Nutrition(50.0, 6.0, 12.0, 4.0))
    )
    val sodiumUnit = Nutrition(kcal = 100.0, proteinG = 10.0, carbsG = 20.0, fatG = 5.0, sodiumMg = 120.0)
    check(
        "Nutrition sodium scales/adds/subtracts component-wise",
        close(sodiumUnit.scaled(1.5), Nutrition(150.0, 15.0, 30.0, 7.5, 180.0)) &&
            close(sodiumUnit + sodiumUnit, Nutrition(200.0, 20.0, 40.0, 10.0, 240.0)) &&
            close(sodiumUnit - sodiumUnit, Nutrition.ZERO)
    )
    check("sodium-only nutrition is not zero", !Nutrition(0.0, 0.0, 0.0, 0.0, 120.0).isZero())
    val sodiumEntries = listOf(
        entry(meal = Meal.LUNCH, quantity = 1.5, unit = sodiumUnit),
        entry(meal = Meal.SNACK, quantity = 0.5, unit = sodiumUnit)
    )
    check(
        "summarize and totalsByMeal include sodium mg",
        close(IntakeMath.summarize(sodiumEntries), Nutrition(200.0, 20.0, 40.0, 10.0, 240.0)) &&
            close(IntakeMath.totalsByMeal(sodiumEntries).getValue(Meal.LUNCH), Nutrition(150.0, 15.0, 30.0, 7.5, 180.0))
    )

    val bowl = entry(meal = Meal.LUNCH, quantity = 1.5, unit = unitA)
    check(
        "IntakeEntry.total scales unit by quantity",
        bowl.quantity == 1.5 && close(bowl.total, Nutrition(150.0, 15.0, 30.0, 7.5)) &&
            bowl.foodId == null && bowl.foodKey == "test_food" && bowl.createdAt == 0L
    )
    check(
        "IntakeEntry.copy recomputes total",
        close(bowl.copy(quantity = 2.0).total, Nutrition(200.0, 20.0, 40.0, 10.0))
    )

    // ---- Summaries and meal totals ----

    check("summarize(empty) is zero", IntakeMath.summarize(emptyList()).isZero())

    val dayEntries = listOf(
        entry(meal = Meal.BREAKFAST, quantity = 2.0, unit = unitA),
        entry(meal = Meal.BREAKFAST, quantity = 0.5, unit = unitB),
        entry(meal = Meal.LUNCH, quantity = 1.0, unit = unitA),
        entry(meal = Meal.SNACK, quantity = 1.0, unit = unitB)
    )
    val dayTotal = IntakeMath.summarize(dayEntries)
    check(
        "summarize adds all entry totals",
        close(dayTotal, Nutrition(375.0, 36.0, 72.0, 16.5)),
        dayTotal.toString()
    )

    val emptyMeals = IntakeMath.totalsByMeal(emptyList())
    check(
        "totalsByMeal(empty) keeps all four meals in order at zero",
        emptyMeals.keys.toList() == Meal.entries.toList() && emptyMeals.size == 4 &&
            emptyMeals.values.all { it.isZero() }
    )

    val meals = IntakeMath.totalsByMeal(dayEntries)
    check(
        "totalsByMeal groups and sums entries per meal",
        meals.size == 4 &&
            close(meals.getValue(Meal.BREAKFAST), Nutrition(225.0, 22.0, 44.0, 10.5)) &&
            close(meals.getValue(Meal.LUNCH), Nutrition(100.0, 10.0, 20.0, 5.0)) &&
            close(meals.getValue(Meal.SNACK), Nutrition(50.0, 4.0, 8.0, 1.0)),
        meals.toString()
    )
    check("totalsByMeal leaves meals without entries at zero", meals.getValue(Meal.DINNER).isZero())

    // ---- Remaining, progress, over amount ----

    val plan = DailyPlan.DEFAULT
    val eaten = Nutrition(500.0, 25.0, 50.0, 10.0)
    check(
        "remaining subtracts total from target",
        close(IntakeMath.remaining(plan.toNutrition(), eaten), Nutrition(1500.0, 75.0, 200.0, 55.0))
    )
    check(
        "remaining accepts a DailyPlan target",
        close(IntakeMath.remaining(plan, eaten), Nutrition(1500.0, 75.0, 200.0, 55.0))
    )
    check(
        "remaining goes negative when the total exceeds the target",
        close(
            IntakeMath.remaining(Nutrition(100.0, 10.0, 10.0, 10.0), Nutrition(130.0, 10.0, 10.0, 15.0)),
            Nutrition(-30.0, 0.0, 0.0, -5.0)
        )
    )
    check(
        "overAmount reports only positive excess",
        close(IntakeMath.overAmount(125.0, 100.0), 25.0) &&
            close(IntakeMath.overAmount(100.0, 100.0), 0.0) &&
            close(IntakeMath.overAmount(80.0, 100.0), 0.0)
    )
    check(
        "progress reports fractional and complete progress",
        close(IntakeMath.progress(50.0, 200.0), 0.25) &&
            close(IntakeMath.progress(0.0, 200.0), 0.0) &&
            close(IntakeMath.progress(200.0, 200.0), 1.0)
    )
    check(
        "progress clamps values above the target to 1",
        close(IntakeMath.progress(250.0, 200.0), 1.0) && close(IntakeMath.progress(1e9, 200.0), 1.0)
    )
    check("progress clamps negative values to 0", close(IntakeMath.progress(-5.0, 200.0), 0.0))
    check(
        "progress returns 0 for zero, negative or NaN targets and NaN values",
        close(IntakeMath.progress(100.0, 0.0), 0.0) && close(IntakeMath.progress(0.0, 0.0), 0.0) &&
            close(IntakeMath.progress(100.0, -10.0), 0.0) && close(IntakeMath.progress(Double.NaN, 200.0), 0.0)
    )

    // ---- Quantity parsing and stepping ----

    check(
        "parseQuantity accepts trimmed decimals with up to four places",
        IntakeRules.parseQuantity("1")?.let { close(it, 1.0) } == true &&
            IntakeRules.parseQuantity(" 2.5 ")?.let { close(it, 2.5) } == true &&
            IntakeRules.parseQuantity("0.25")?.let { close(it, 0.25) } == true &&
            IntakeRules.parseQuantity("50.00")?.let { close(it, 50.0) } == true &&
            IntakeRules.parseQuantity("12.34")?.let { close(it, 12.34) } == true &&
            IntakeRules.parseQuantity(".5")?.let { close(it, 0.5) } == true &&
            IntakeRules.parseQuantity("1.234")?.let { close(it, 1.234) } == true &&
            IntakeRules.parseQuantity("0.3333")?.let { close(it, 0.3333) } == true &&
            IntakeRules.parseQuantity("0.2333")?.let { close(it, 0.2333) } == true &&
            IntakeRules.parseQuantity("0.01")?.let { close(it, 0.01) } == true,
        listOf("1", " 2.5 ", "0.25", "50.00", "12.34", ".5", "1.234", "0.3333", "0.2333", "0.01")
            .joinToString { "$it→${IntakeRules.parseQuantity(it)}" }
    )
    check(
        "parseQuantity accepts full-width digits and decimal point",
        IntakeRules.parseQuantity("１２．５") == 12.5 && IntakeRules.parseQuantity("０．２５") == 0.25 &&
            IntakeRules.parseQuantity("　３　") == 3.0
    )
    check(
        "parseQuantity rejects values outside 0.01..50",
        IntakeRules.parseQuantity("0.009") == null && IntakeRules.parseQuantity("50.01") == null &&
            IntakeRules.parseQuantity("-1") == null && IntakeRules.parseQuantity("0") == null
    )
    val malformedQuantities = listOf(
        "", "   ", "abc", "1,5", "1e2", "NaN", "Infinity", "-Infinity", "1.23456", "1.2.3", "1.", "--1"
    )
    check(
        "parseQuantity rejects malformed numbers",
        malformedQuantities.all { IntakeRules.parseQuantity(it) == null },
        malformedQuantities.filter { IntakeRules.parseQuantity(it) != null }.toString()
    )
    check(
        "parseQuantityResult distinguishes format, range and valid values",
        IntakeRules.parseQuantityResult("abc").errorOrNull == IntakeError.QUANTITY_FORMAT &&
            IntakeRules.parseQuantityResult("-1").errorOrNull == IntakeError.QUANTITY_OUT_OF_RANGE &&
            IntakeRules.parseQuantityResult("50.01").errorOrNull == IntakeError.QUANTITY_OUT_OF_RANGE &&
            IntakeRules.parseQuantityResult(" 1.5 ").valueOrNull == 1.5
    )
    check(
        "adjustQuantity steps by 0.5, rounds and clamps",
        close(IntakeRules.adjustQuantity(1.0, 1), 1.5) && close(IntakeRules.adjustQuantity(0.1, 1), 0.6) &&
            close(IntakeRules.adjustQuantity(0.25, -1), 0.01) && close(IntakeRules.adjustQuantity(49.8, 10), 50.0) &&
            close(IntakeRules.adjustQuantity(1.0, -10), 0.01)
    )
    check(
        "quantityForAmount reverses target grams into a four-place multiplier",
        IntakeRules.quantityForAmount("35", 100.0)?.let { close(it, 0.35) } == true &&
            IntakeRules.quantityForAmount("45", 150.0)?.let { close(it, 0.3) } == true &&
            IntakeRules.quantityForAmount("35", 150.0)?.let { close(it, 0.2333) } == true &&
            IntakeRules.quantityForAmount("1,000", 100.0) == null &&
            IntakeRules.quantityForAmount("0", 100.0) == null &&
            IntakeRules.quantityForAmount("abc", 100.0) == null &&
            IntakeRules.quantityForAmount("9999", 100.0) == null,
        listOf("35/100", "45/150", "35/150").joinToString { "${IntakeRules.quantityForAmount(it.substringBefore('/'), it.substringAfter('/').toDouble())}" }
    )

    // ---- Daily plan validation ----

    check(
        "validatePlan accepts the DEFAULT texts",
        IntakeRules.validatePlan("2000", "100", "250", "65").valueOrNull == DailyPlan.DEFAULT
    )
    check(
        "validatePlan trims and accepts full-width digits and one macro decimal",
        IntakeRules.validatePlan(" 1800 ", "９０.５", "２５０．０", "65.2").valueOrNull ==
            DailyPlan(1800, 90.5, 250.0, 65.2)
    )
    check(
        "validatePlan allows zero macros",
        IntakeRules.validatePlan("2000", "0", "0.0", "0").valueOrNull == DailyPlan(2000, 0.0, 0.0, 0.0)
    )
    check(
        "validatePlan rejects malformed kcal",
        planError(kcal = "abc") == IntakeError.PLAN_KCAL_FORMAT &&
            planError(kcal = "2000.5") == IntakeError.PLAN_KCAL_FORMAT &&
            planError(kcal = "2000.0") == IntakeError.PLAN_KCAL_FORMAT &&
            planError(kcal = "2,000") == IntakeError.PLAN_KCAL_FORMAT &&
            planError(kcal = "NaN") == IntakeError.PLAN_KCAL_FORMAT
    )
    check(
        "validatePlan enforces kcal bounds 1..20000",
        planError(kcal = "0") == IntakeError.PLAN_KCAL_OUT_OF_RANGE &&
            planError(kcal = "-1") == IntakeError.PLAN_KCAL_OUT_OF_RANGE &&
            planError(kcal = "20001") == IntakeError.PLAN_KCAL_OUT_OF_RANGE &&
            planError(kcal = "1") == null && planError(kcal = "20000") == null
    )
    check(
        "validatePlan rejects malformed macros and more than one decimal",
        planError(protein = "abc") == IntakeError.PLAN_PROTEIN_FORMAT &&
            planError(carbs = "1e2") == IntakeError.PLAN_CARBS_FORMAT &&
            planError(fat = "1.234") == IntakeError.PLAN_FAT_FORMAT &&
            planError(fat = "65.55") == IntakeError.PLAN_FAT_FORMAT &&
            planError(carbs = "250.50") == IntakeError.PLAN_CARBS_FORMAT &&
            planError(fat = "NaN") == IntakeError.PLAN_FAT_FORMAT &&
            planError(carbs = "250.5") == null
    )
    check(
        "validatePlan reports per-macro range errors",
        planError(protein = "-0.1") == IntakeError.PLAN_PROTEIN_OUT_OF_RANGE &&
            planError(carbs = "2000.1") == IntakeError.PLAN_CARBS_OUT_OF_RANGE &&
            planError(fat = "2000.1") == IntakeError.PLAN_FAT_OUT_OF_RANGE &&
            planError(protein = "2000") == null && planError(carbs = "0") == null && planError(fat = "2000.0") == null
    )
    check(
        "validatePlan accepts all macros at the upper bound",
        IntakeRules.validatePlan("2000", "2000", "2000.0", "2000").valueOrNull ==
            DailyPlan(2000, 2000.0, 2000.0, 2000.0)
    )
    check(
        "validatePlan keeps optional sodium limit null or stores 1..50000 mg",
        IntakeRules.validatePlan("2000", "100", "250", "65", "").valueOrNull?.sodiumLimitMg == null &&
            IntakeRules.validatePlan("2000", "100", "250", "65", "1500.5").valueOrNull ==
            DailyPlan(2000, 100.0, 250.0, 65.0, 1500.5) &&
            planError(sodium = "abc") == IntakeError.PLAN_SODIUM_FORMAT &&
            planError(sodium = "1.234") == IntakeError.PLAN_SODIUM_FORMAT &&
            planError(sodium = "0") == IntakeError.PLAN_SODIUM_OUT_OF_RANGE &&
            planError(sodium = "50000.01") == IntakeError.PLAN_SODIUM_OUT_OF_RANGE &&
            planError(sodium = "1") == null && planError(sodium = "50000") == null
    )

    // ---- Custom food validation ----

    val custom = IntakeRules.validateCustomFood(
        name = "  鸡胸肉沙拉  ",
        serving = " 1 碗（约 200 g） ",
        kcalText = " 320.5 ",
        proteinText = "30.0",
        carbsText = "20.25",
        fatText = "12.1"
    )
    check(
        "validateCustomFood returns trimmed text as a new custom Food",
        custom.valueOrNull == Food(
            id = 0,
            builtInKey = null,
            name = "鸡胸肉沙拉",
            serving = "1 碗（约 200 g）",
            unit = Nutrition(320.5, 30.0, 20.25, 12.1)
        ) && custom.valueOrNull?.isBuiltIn == false,
        custom.toString()
    )
    val water = IntakeRules.validateCustomFood("水", "1 杯（250 mL）", "0", "0", "0.0", "0")
    check(
        "validateCustomFood accepts zero-kcal water",
        water.valueOrNull?.unit?.isZero() == true && water.valueOrNull?.name == "水"
    )
    val fullWidthFood = IntakeRules.validateCustomFood("牛奶咖啡", "1 杯", "５０００.００", "1000", "0.25", "0.00")
    check(
        "validateCustomFood accepts full-width digits and inclusive bounds",
        fullWidthFood.valueOrNull?.unit == Nutrition(5000.0, 1000.0, 0.25, 0.0),
        fullWidthFood.toString()
    )
    val sodiumFood = IntakeRules.validateCustomFood(
        "海苔", "1 包（5 g）", "25", "1.2", "3.1", "0.8", "86.5"
    )
    check(
        "validateCustomFood stores sodium mg separately",
        sodiumFood.valueOrNull?.unit?.sodiumMg == 86.5
    )
    check(
        "validateCustomFood validates sodium mg bounds and format",
        foodError(sodium = "abc") == IntakeError.FOOD_SODIUM_FORMAT &&
            foodError(sodium = "1.234") == IntakeError.FOOD_SODIUM_FORMAT &&
            foodError(sodium = "-0.1") == IntakeError.FOOD_SODIUM_OUT_OF_RANGE &&
            foodError(sodium = "50000.01") == IntakeError.FOOD_SODIUM_OUT_OF_RANGE &&
            foodError(sodium = "0") == null && foodError(sodium = "50000") == null
    )
    val unit = IntakeRules.validateFoodUnit(1L, " 1片 ", " 35 ", "g").valueOrNull
    check(
        "validateFoodUnit builds trimmed common-unit aliases",
        unit == FoodUnit(id = 0, foodId = 1L, label = "1片", amount = 35.0, unit = "g")
    )
    check(
        "validateFoodUnit validates label length, amount precision and g/ml unit",
        IntakeRules.validateFoodUnit(1L, "", "35", "g").errorOrNull == IntakeError.FOOD_UNIT_LABEL &&
            IntakeRules.validateFoodUnit(1L, "a".repeat(21), "35", "g").errorOrNull == IntakeError.FOOD_UNIT_LABEL &&
            IntakeRules.validateFoodUnit(1L, "1片", "abc", "g").errorOrNull == IntakeError.FOOD_UNIT_AMOUNT_FORMAT &&
            IntakeRules.validateFoodUnit(1L, "1片", "1.234", "g").errorOrNull == IntakeError.FOOD_UNIT_AMOUNT_FORMAT &&
            IntakeRules.validateFoodUnit(1L, "1片", "0", "g").errorOrNull == IntakeError.FOOD_UNIT_AMOUNT_OUT_OF_RANGE &&
            IntakeRules.validateFoodUnit(1L, "1片", "10000.01", "g").errorOrNull == IntakeError.FOOD_UNIT_AMOUNT_OUT_OF_RANGE &&
            IntakeRules.validateFoodUnit(1L, "1瓶", "250", "ml").valueOrNull?.unit == "ml" &&
            IntakeRules.validateFoodUnit(1L, "1杯", "250", "L").errorOrNull == IntakeError.FOOD_UNIT_AMOUNT_FORMAT
    )
    check(
        "Food archived defaults false; DailyPlan sodium defaults null",
        Food(name = "x", serving = "1", unit = Nutrition.ZERO).archived == false &&
            DailyPlan.DEFAULT.sodiumLimitMg == null
    )
    check(
        "validateCustomFood trims and bounds the name at 1..60 chars",
        foodError(name = "") == IntakeError.FOOD_NAME_BLANK &&
            foodError(name = " \t ") == IntakeError.FOOD_NAME_BLANK &&
            foodError(name = "a".repeat(61)) == IntakeError.FOOD_NAME_TOO_LONG &&
            foodError(name = "a".repeat(60)) == null &&
            foodError(name = "  " + "a".repeat(60) + "  ") == null
    )
    check(
        "validateCustomFood trims and bounds the serving at 1..30 chars",
        foodError(serving = "   ") == IntakeError.FOOD_SERVING_BLANK &&
            foodError(serving = "a".repeat(31)) == IntakeError.FOOD_SERVING_TOO_LONG &&
            foodError(serving = "a".repeat(30)) == null
    )
    check(
        "validateCustomFood rejects malformed or over-precise values",
        foodError(kcal = "abc") == IntakeError.FOOD_KCAL_FORMAT &&
            foodError(kcal = "1e3") == IntakeError.FOOD_KCAL_FORMAT &&
            foodError(kcal = "1.234") == IntakeError.FOOD_KCAL_FORMAT &&
            foodError(protein = "1.234") == IntakeError.FOOD_PROTEIN_FORMAT &&
            foodError(carbs = "Infinity") == IntakeError.FOOD_CARBS_FORMAT &&
            foodError(fat = "NaN") == IntakeError.FOOD_FAT_FORMAT
    )
    check(
        "validateCustomFood keeps kcal within 0..5000",
        foodError(kcal = "-0.01") == IntakeError.FOOD_KCAL_OUT_OF_RANGE &&
            foodError(kcal = "5000.01") == IntakeError.FOOD_KCAL_OUT_OF_RANGE &&
            foodError(kcal = "0") == null && foodError(kcal = "5000") == null
    )
    check(
        "validateCustomFood keeps each macro within 0..1000 g",
        foodError(protein = "-0.1") == IntakeError.FOOD_PROTEIN_OUT_OF_RANGE &&
            foodError(protein = "1000.01") == IntakeError.FOOD_PROTEIN_OUT_OF_RANGE &&
            foodError(carbs = "-1") == IntakeError.FOOD_CARBS_OUT_OF_RANGE &&
            foodError(carbs = "1000.01") == IntakeError.FOOD_CARBS_OUT_OF_RANGE &&
            foodError(fat = "-1") == IntakeError.FOOD_FAT_OUT_OF_RANGE &&
            foodError(fat = "1000.01") == IntakeError.FOOD_FAT_OUT_OF_RANGE &&
            foodError(protein = "1000", carbs = "0", fat = "1000") == null
    )

    // ---- Seed foods ----

    val expectedKeys = listOf(
        "rice", "egg", "oats", "bread", "milk", "soy_milk", "chicken_breast", "salmon",
        "beef", "tofu", "broccoli", "tomato", "apple", "banana", "orange", "potato",
        "sweet_potato", "noodles", "congee", "yogurt", "peanuts", "walnuts", "olive_oil", "latte"
    )
    check(
        "SeedFoods.all exposes the 24 expected keys in order",
        SeedFoods.all.size == 24 && SeedFoods.all.map { it.builtInKey } == expectedKeys
    )
    check(
        "SeedFoods are built-ins with id 0 and unique non-blank keys",
        SeedFoods.all.all {
            it.id == 0L && it.isBuiltIn && !it.builtInKey.isNullOrBlank() && it.builtInKey == it.builtInKey!!.trim()
        } && SeedFoods.all.map { it.builtInKey }.distinct().size == SeedFoods.all.size
    )
    val cjk = Regex("[\\u4e00-\\u9fff]")
    check(
        "SeedFoods carry trimmed Chinese fallback names and non-blank servings with amounts",
        SeedFoods.all.all {
            it.name == it.name.trim() && it.serving == it.serving.trim() &&
                it.name.isNotEmpty() && it.name.length <= IntakeRules.FOOD_NAME_MAX &&
                it.serving.isNotEmpty() && it.serving.length <= IntakeRules.FOOD_SERVING_MAX &&
                cjk.containsMatchIn(it.name) && it.serving.any { ch -> ch.isDigit() }
        }
    )
    check(
        "SeedFoods have finite, positive energy and non-negative macros in sane ranges",
        SeedFoods.all.all { food ->
            val u = food.unit
            u.kcal > 0.0 && u.kcal <= 900.0 && u.kcal.isFinite() &&
                u.proteinG in 0.0..100.0 && u.carbsG in 0.0..100.0 && u.fatG in 0.0..100.0 &&
                u.sodiumMg in 0.0..1000.0 && u.sodiumMg.isFinite()
        }
    )
    check("SeedFoods include sodium estimates", SeedFoods.all.any { it.unit.sodiumMg > 0.0 } &&
        SeedFoods.byKey["egg"]?.unit?.sodiumMg == 71.0)
    check(
        "SeedFoods energy is roughly 4/4/9 from their macros",
        SeedFoods.all.all { food ->
            val u = food.unit
            val fromMacros = 4.0 * u.proteinG + 4.0 * u.carbsG + 9.0 * u.fatG
            abs(u.kcal - fromMacros) <= maxOf(1.0, u.kcal * 0.04)
        },
        SeedFoods.all.joinToString { "${it.builtInKey}: kcal=${it.unit.kcal} macros=${it.unit}" }
    )
    check(
        "SeedFoods.byKey resolves built-ins and rejects unknown keys",
        SeedFoods.byKey.size == SeedFoods.all.size && SeedFoods.byKey["rice"]?.name == "米饭" &&
            SeedFoods.byKey["bread"]?.serving == "1 片（35 g）" && SeedFoods.byKey["olive_oil"]?.serving == "1 汤匙（15 g）" &&
            SeedFoods.byKey["latte"]?.builtInKey == "latte" && SeedFoods.byKey["not_a_food"] == null
    )

    // ---- Home readout polish: fixed decimals, scaled serving amount, sodium ceiling ----
    check(
        "fmtOneDecimal pads whole numbers and rounds to one place",
        fmtOneDecimal(0.0) == "0.0" && fmtOneDecimal(2.8) == "2.8" &&
            fmtOneDecimal(100.0) == "100.0" && fmtOneDecimal(3.85) == "3.9" &&
            fmtOneDecimal(21.38) == "21.4" && fmtOneDecimal(11.0 * 0.35) == "3.9" &&
            fmtOneDecimal(61.1 * 0.35) == "21.4" && fmtOneDecimal(8.0 * 0.35) == "2.8"
    )
    val scaledGrams = IntakeRules.scaledServingAmount("100 g", 0.35)
    check(
        "scaledServingAmount: printed 100 g × 0.35 becomes 35 g",
        scaledGrams == ScaledServingAmount(35.0, "g")
    )
    check(
        "scaledServingAmount: parenthesised grams, Chinese 克, ml and commas",
        IntakeRules.scaledServingAmount("1 碗（150 g）", 0.5) == ScaledServingAmount(75.0, "g") &&
            IntakeRules.scaledServingAmount("1 个（50g）", 0.3) == ScaledServingAmount(15.0, "g") &&
            IntakeRules.scaledServingAmount("150 克", 0.5) == ScaledServingAmount(75.0, "g") &&
            IntakeRules.scaledServingAmount("1 杯（300 ml）", 0.35) == ScaledServingAmount(105.0, "ml") &&
            IntakeRules.scaledServingAmount("1,000 g", 0.1) == ScaledServingAmount(100.0, "g")
    )
    check(
        "scaledServingAmount: no unit, mg and kg are not treated as grams",
        IntakeRules.scaledServingAmount("1 份", 0.5) == null &&
            IntakeRules.scaledServingAmount("5 mg", 1.0) == null &&
            IntakeRules.scaledServingAmount("1 kg", 1.0) == null &&
            IntakeRules.scaledServingAmount("100 g", 0.0) == null
    )
    check(
        "Home sodium reference is a non-personalized 2000 mg ceiling",
        IntakeRules.SODIUM_DAILY_REFERENCE_MG == 2000.0 &&
            IntakeMath.progress(1000.0, IntakeRules.SODIUM_DAILY_REFERENCE_MG) == 0.5 &&
            IntakeMath.progress(2500.0, IntakeRules.SODIUM_DAILY_REFERENCE_MG) == 1.0
    )

    // ---- AI intake import: pure protocol, validation, editing, duplicates, prompt ----
    val aiRaw = """
        这是外部模型的说明，不是 JSON。
        ```json
        {
          "schema_version": 1,
          "source": "  meal photo  ",
          "expected_kcal": "459.50",
          "records": [
            {
              "date": "2026-12-25", "meal": "BREAKFAST", "food": " 燕麦拿铁 ",
              "serving": "1杯（300ml）", "servings": "1", "kcal": 180,
              "protein_g": "9", "carbs_g": "18", "fat_g": 7, "sodium_mg": "110",
              "unexpected": "extra"
            },
            {
              "date": "2026-12-25", "meal": "lunch", "food": "鸡蛋",
              "serving": "1个（50g）", "servings": "2", "kcal": "70",
              "protein_g": "6.3", "carbs_g": "0.4", "fat_g": "4.8", "sodium_mg": "71"
            },
            {
              "date": "2026-12-25", "meal": "snack", "food": "苹果",
              "serving": "1个（180g）", "servings": "1.5", "kcal": "93",
              "protein_g": "0.5", "carbs_g": "22", "fat_g": "0.3", "sodium_mg": "2"
            }
          ]
        }
        ```
        文字结束
    """.trimIndent()
    val aiHappy = (AiImport.parse(aiRaw) as? AiParseResult.Success)?.envelope
    check("AI: fenced/prose envelope parses", aiHappy != null)
    check(
        "AI: source trimmed, mixed JSON strings/numbers accepted, all rows valid",
        aiHappy?.source == "meal photo" && aiHappy.records.size == 3 &&
            aiHappy.validCount == 3 && aiHappy.rejectedCount == 0
    )
    val aiLatte = aiHappy?.records?.getOrNull(0)
    check(
        "AI: food/meal/date/serving normalized and unknown extras reported",
        aiLatte?.food == "燕麦拿铁" && aiLatte.meal == Meal.BREAKFAST &&
            aiLatte.epochDay == LocalDate.of(2026, 12, 25).toEpochDay() &&
            aiLatte.serving == "1杯（300ml）" && aiLatte.ignored.map { it.field } == listOf("unexpected")
    )
    check(
        "AI: per-serving nutrition is retained and totals scale by servings",
        close(aiLatte?.unit ?: Nutrition.ZERO, Nutrition(180.0, 9.0, 18.0, 7.0, 110.0)) &&
            close(aiHappy!!.records[1].total!!, Nutrition(140.0, 12.6, 0.8, 9.6, 142.0)) &&
            close(aiHappy.records[2].total!!, Nutrition(139.5, 0.75, 33.0, 0.45, 3.0)) &&
            close(aiHappy.totalKcal, 459.5)
    )
    check("AI: expected_kcal matching uses kcal × servings", aiHappy?.expectedMismatch == false)
    val aiEntry = aiHappy?.records?.get(1)?.toEntry()
    check(
        "AI: valid row converts to snapshot IntakeEntry with no linked food",
        aiEntry != null && aiEntry.foodId == null && aiEntry.foodKey == null &&
            aiEntry.epochDay == LocalDate.of(2026, 12, 25).toEpochDay() &&
            aiEntry.meal == Meal.LUNCH && aiEntry.foodName == "鸡蛋" &&
            aiEntry.serving == "1个（50g）" && aiEntry.quantity == 2.0 &&
            close(aiEntry.total, Nutrition(140.0, 12.6, 0.8, 9.6, 142.0))
    )

    val aiBad = """
        {"schema_version":1,"expected_kcal":500,"records":[
          {"date":"2026-02-30","meal":"brunch","food":"","serving":"1份","servings":"0.001",
           "kcal":"5001","protein_g":"abc","carbs_g":"-1","fat_g":"12.345","sodium_mg":null,
           "note":"bad row"},
          {"date":"2026-12-25","meal":"snack","food":"酸奶","serving":"1杯","servings":"1",
           "kcal":"120","protein_g":"5","carbs_g":"7","fat_g":"5","sodium_mg":"60"},
          {"date":"2026-12-25","meal":"dinner","food":"汤","serving":"1碗","servings":"1",
           "kcal":"100","protein_g":"2","carbs_g":"10","fat_g":"5"},
          42
        ]}
    """.trimIndent()
    val aiMixed = (AiImport.parse(aiBad) as? AiParseResult.Success)?.envelope
    val aiRejected = aiMixed?.records?.getOrNull(0)
    val badFields = aiRejected?.reasons?.map { it.field }?.toSet() ?: emptySet()
    check(
        "AI: one bad row does not discard valid siblings",
        aiMixed != null && aiMixed.validCount == 1 && aiMixed.rejectedCount == 3
    )
    check(
        "AI: invalid row collects every bad/missing field in one pass",
        badFields == setOf("date", "meal", "food", "servings", "kcal", "protein_g", "carbs_g", "fat_g", "sodium_mg") &&
            aiRejected?.reasons?.firstOrNull { it.field == "meal" }?.code == AiIssueCode.UNSUPPORTED_MEAL &&
            aiRejected?.reasons?.firstOrNull { it.field == "sodium_mg" }?.code == AiIssueCode.MISSING
    )
    check(
        "AI: non-object row becomes a NOT_OBJECT rejection",
        aiMixed?.records?.getOrNull(3)?.reasons?.singleOrNull()?.code == AiIssueCode.NOT_OBJECT
    )
    check(
        "AI: rejected row keeps parseable fields for manual editing",
        aiRejected?.kcalRaw == "5001" && aiRejected.proteinRaw == "abc" &&
            aiRejected.servingsRaw == "0.001" && aiRejected.sodiumRaw == "" &&
            aiRejected.kcal == null && aiRejected.quantity == null && aiRejected.unit == null
    )
    check(
        "AI: expected_kcal mismatch includes parseable rejected kcal and is non-blocking",
        aiMixed?.expectedMismatch == true && close(aiMixed.totalKcal, 220.0) &&
            aiMixed.records[2].reasons.any { it.code == AiIssueCode.MISSING && it.field == "sodium_mg" }
    )
    val aiFixed = AiImport.recordFromText(
        0,
        mapOf(
            "date" to "2026-12-25", "meal" to "snack", "food" to "蛋糕",
            "serving" to "1块（80g）", "servings" to "0.5", "kcal" to "250",
            "protein_g" to "3", "carbs_g" to "35", "fat_g" to "12", "sodium_mg" to "90"
        )
    )
    check(
        "AI: editing a rejected row can make it valid and scale totals",
        aiFixed.valid && aiFixed.index == 0 && aiFixed.meal == Meal.SNACK &&
            close(aiFixed.total!!, Nutrition(125.0, 1.5, 17.5, 6.0, 45.0))
    )
    val aiPatched = AiImport.replaceRecord(aiMixed!!, aiFixed, emptyList())
    check(
        "AI: replaceRecord updates the row and recount",
        aiPatched.validCount == 2 && aiPatched.rejectedCount == 2 && aiPatched.records[0].valid
    )
    val aiStillBad = AiImport.recordFromText(0, mapOf("date" to "2026-12-25", "meal" to "snack"))
    check(
        "AI: blank editor fields are missing, not silently defaulted",
        !aiStillBad.valid && aiStillBad.reasons.any { it.code == AiIssueCode.MISSING && it.field == "food" }
    )

    val eggExisting = IntakeEntry(
        epochDay = LocalDate.of(2026, 12, 25).toEpochDay(),
        meal = Meal.LUNCH,
        foodKey = "egg",
        foodName = "鸡蛋",
        serving = "1个（50g）",
        quantity = 2.0,
        unit = Nutrition(70.0, 6.3, 0.4, 4.8, 71.0)
    )
    val aiExisting = AiImport.existingRecords(listOf(eggExisting))
    val aiDup = (AiImport.parse(aiRaw, aiExisting) as? AiParseResult.Success)?.envelope
    check(
        "AI: suspected duplicate matches date/meal/food/servings/kcal without blocking",
        aiDup?.records?.get(1)?.suspectedDuplicate == true &&
            aiDup.records[0].suspectedDuplicate == false && aiDup.records[1].valid
    )
    val aiRenamed = AiImport.recordFromText(
        1,
        mapOf(
            "date" to "2026-12-25", "meal" to "lunch", "food" to " 鸡蛋 ",
            "serving" to "1个（50g）", "servings" to "2", "kcal" to "70",
            "protein_g" to "6.3", "carbs_g" to "0.4", "fat_g" to "4.8", "sodium_mg" to "71"
        ),
        aiExisting
    )
    check("AI: edit revalidation refreshes duplicate hint", aiRenamed.suspectedDuplicate && aiRenamed.valid)

    fun aiFailureCode(raw: String): AiParseCode? = (AiImport.parse(raw) as? AiParseResult.Failure)?.code
    check("AI: empty input rejected", aiFailureCode("  ") == AiParseCode.EMPTY)
    check("AI: overlong input rejected", aiFailureCode("x".repeat(AiImport.MAX_INPUT_CHARS + 1)) == AiParseCode.TOO_LARGE)
    check("AI: prose without JSON rejected", aiFailureCode("no object here") == AiParseCode.NO_JSON)
    check(
        "AI: strict JSON rejects trailing comma instead of repairing syntax",
        aiFailureCode("""{"schema_version":1,"records":[{"date":"2026-12-25",}]}""") == AiParseCode.NO_JSON
    )
    check(
        "AI: strict JSON rejects single-quoted keys",
        aiFailureCode("{'schema_version':1,'records':[]}") == AiParseCode.NO_JSON
    )
    check("AI: missing schema rejected", aiFailureCode("""{"records":[]}""") == AiParseCode.SCHEMA_MISSING)
    check("AI: unsupported schema rejected", aiFailureCode("""{"schema_version":3,"records":[]}""") == AiParseCode.SCHEMA_UNSUPPORTED)
    check("AI: non-integer schema rejected", aiFailureCode("""{"schema_version":"1","records":[]}""") == AiParseCode.SCHEMA_UNSUPPORTED)
    check("AI: missing records rejected", aiFailureCode("""{"schema_version":1}""") == AiParseCode.RECORDS_MISSING)
    check("AI: records object rejected", aiFailureCode("""{"schema_version":1,"records":{}}""") == AiParseCode.RECORDS_NOT_ARRAY)
    check("AI: empty records rejected", aiFailureCode("""{"schema_version":1,"records":[]}""") == AiParseCode.RECORDS_EMPTY)
    check(
        "AI: plain unfenced JSON object is also located",
        (AiImport.parse("""{"schema_version":1,"records":[{"date":"2026-12-25","meal":"snack","food":"水","serving":"1杯","servings":"1","kcal":"0","protein_g":"0","carbs_g":"0","fat_g":"0","sodium_mg":"0"}]}""") as? AiParseResult.Success)?.envelope?.validCount == 1
    )

    val zhPrompt = AiPrompt.build(
        AiPromptContext("2026-12-25", SeedFoods.all, listOf(Food(name = "私人蛋糕", serving = "1块", unit = Nutrition(300.0, 4.0, 40.0, 15.0, 90.0))))
    )
    check(
        "AI prompt zh: schema, date and built-in foods included by default; custom food omitted",
        zhPrompt.contains("\"schema_version\": 1") && zhPrompt.contains("2026-12-25") &&
            zhPrompt.contains("米饭") && zhPrompt.contains("sodium_mg") && !zhPrompt.contains("私人蛋糕")
    )
    val customPrompt = AiPrompt.build(
        AiPromptContext("2026-12-25", SeedFoods.all, listOf(Food(name = "私人蛋糕", serving = "1块", unit = Nutrition(300.0, 4.0, 40.0, 15.0, 90.0)))),
        AiPromptSelection(currentDate = false, builtInFoods = false, customFoods = true)
    )
    check(
        "AI prompt: context toggles inject only selected local data",
        customPrompt.contains("私人蛋糕") && !customPrompt.contains("- 米饭｜") && !customPrompt.contains("- 当前日期: 2026-12-25")
    )
    L.setLanguage("en")
    val enPrompt = AiPrompt.build(AiPromptContext("2026-12-25", SeedFoods.all, emptyList()))
    L.setLanguage("zh")
    check(
        "AI prompt en: follows app language and uses English field contract",
        enPrompt.contains("[Output]") && enPrompt.contains("sodium_mg") && enPrompt.contains("Rice") &&
            !enPrompt.contains("【输出要求】")
    )
    val estZhPrompt = AiPrompt.build(
        AiPromptContext("2026-12-25", SeedFoods.all, emptyList()),
        AiPromptSelection(mode = AiPromptMode.ESTIMATE)
    )
    L.setLanguage("en")
    val estEnPrompt = AiPrompt.build(
        AiPromptContext("2026-12-25", SeedFoods.all, emptyList()),
        AiPromptSelection(mode = AiPromptMode.ESTIMATE)
    )
    L.setLanguage("zh")
    check(
        "AI estimate prompt (zh/en) uses schema 2, confidence, assumptions, time and optional sodium",
        estZhPrompt.contains("\"schema_version\": 2") && estZhPrompt.contains("\"estimated\"") &&
            estZhPrompt.contains("\"confidence\"") && estZhPrompt.contains("\"note\"") &&
            estZhPrompt.contains("\"time\"") && estZhPrompt.contains("钠未知时填 null") &&
            estZhPrompt.contains("不要自行拆原料") &&
            estEnPrompt.contains("\"schema_version\": 2") && estEnPrompt.contains("[Estimation rules]") &&
            estEnPrompt.contains("Never use 0 to mean unknown") &&
            !estEnPrompt.contains("label-transcription mode")
    )
    check(
        "AI label prompt is strict transcription and does not invite estimation",
        zhPrompt.contains("标签抄录模式") && zhPrompt.contains("\"schema_version\": 1") &&
            enPrompt.contains("label-transcription mode") && !enPrompt.contains("\"schema_version\": 2")
    )

    // ---- AI v2: restaurant estimate rows, optional sodium, metadata and local revalidation ----
    val aiEstimateRaw = """
        {"schema_version":2,"source":"restaurant-estimate","expected_kcal":null,"records":[
          {"date":"2026-12-25","meal":"lunch","food":"红烧牛肉面","serving":"1份（堂食标准份，约650g）",
           "servings":"1","kcal":"780","protein_g":"32","carbs_g":"95","fat_g":"28",
           "sodium_mg":null,"estimated":true,"confidence":"low",
           "note":"按常见牛肉面配方估算，含烹调油和汤底；钠未估算","time":"12:30"},
          {"date":"2026-12-25","meal":"dinner","food":"清炒时蔬","serving":"1盘（约300g）",
           "servings":"1","kcal":"180","protein_g":"5","carbs_g":"12","fat_g":"12",
           "estimated":true,"confidence":"medium"}
        ]}
    """.trimIndent()
    val aiEstEnv = (AiImport.parse(aiEstimateRaw) as? AiParseResult.Success)?.envelope
    val aiEst = aiEstEnv?.records?.getOrNull(0)
    check(
        "AI v2: estimate row with null sodium is valid and keeps provenance/assumptions/time",
        aiEstEnv != null && aiEstEnv.schemaVersion == 2 && aiEstEnv.validCount == 2 &&
            aiEst != null && aiEst.estimated && aiEst.confidence == "low" && !aiEst.sodiumKnown &&
            aiEst.note.contains("汤底") && aiEst.eatenMinute == 750 &&
            aiEst.unit == Nutrition(780.0, 32.0, 95.0, 28.0, 0.0) &&
            aiEst.total?.kcal == 780.0 && aiEstEnv.records[1].sodiumKnown == false
    )
    val aiEstEntry = aiEst?.toEntry()
    check(
        "AI v2: estimate row converts to snapshot with estimated/note/time and unknown sodium",
        aiEstEntry != null && aiEstEntry.estimated && !aiEstEntry.sodiumKnown &&
            aiEstEntry.note.contains("汤底") && aiEstEntry.eatenMinute == 750 &&
            aiEstEntry.foodId == null && aiEstEntry.foodName == "红烧牛肉面"
    )
    val aiMetaBad = AiImport.parse(
        """{"schema_version":2,"records":[{"date":"2026-12-25","meal":"lunch","food":"面","serving":"1碗","servings":"1","kcal":"500","protein_g":"20","carbs_g":"60","fat_g":"20","sodium_mg":null,"estimated":true,"confidence":"certain","note":"${"x".repeat(281)}","time":"24:00"}]}"""
    ) as? AiParseResult.Success
    val aiMetaReasons = aiMetaBad?.envelope?.records?.getOrNull(0)?.reasons?.map { it.field }?.toSet() ?: emptySet()
    check(
        "AI v2: invalid confidence, overlong note and impossible time are rejected per field",
        aiMetaReasons == setOf("confidence", "note", "time")
    )
    val baseV2Map = mapOf(
        "date" to "2026-12-25", "meal" to "snack", "food" to "外食小食",
        "serving" to "1份（约120g）", "servings" to "1", "kcal" to "260",
        "protein_g" to "10", "carbs_g" to "30", "fat_g" to "11",
        "estimated" to "true", "confidence" to "high", "note" to "估算"
    )
    val aiV1NoSodium = AiImport.recordFromText(0, baseV2Map, emptyList(), 1)
    val aiV2NoSodium = AiImport.recordFromText(0, baseV2Map, emptyList(), 2)
    check(
        "AI schema 1 still requires sodium while schema 2 accepts unknown sodium",
        !aiV1NoSodium.valid && aiV1NoSodium.reasons.any { it.field == "sodium_mg" && it.code == AiIssueCode.MISSING } &&
            aiV2NoSodium.valid && !aiV2NoSodium.sodiumKnown && aiV2NoSodium.estimated &&
            aiV2NoSodium.confidence == "high" && aiV2NoSodium.note == "估算"
    )

    // ---- Local JSON backup / CSV analysis codec ----
    val backupDay = LocalDate.of(2026, 12, 25).toEpochDay()
    val backupFoods = listOf(
        SeedFoods.byKey.getValue("rice").copy(id = 1L),
        Food(
            id = 2L, builtInKey = null, name = "旧蛋糕", serving = "1块（80 g）",
            unit = Nutrition(300.0, 4.0, 40.0, 15.0, 90.0), archived = true
        )
    )
    val backupBarcode = FoodBarcode(1L, 2L, "6973431860182", "EAN-13", 111L)
    val backupUnit = FoodUnit(1L, 2L, "1块", 80.0, "g", 1)
    val backupEntry = entry(
        Meal.BREAKFAST, quantity = 0.35,
        unit = Nutrition(100.0, 10.0, 20.0, 5.0, 10.0),
        day = backupDay, createdAt = 1234L
    ).copy(foodId = 2L, foodName = "燕麦, \"招牌\"", serving = "1碗（150 g）")
    val metaEntry = backupEntry.copy(
        id = 2L, epochDay = backupDay + 1, meal = Meal.LUNCH,
        foodName = "外食炒饭", note = "外食估算，含烹调油", eatenMinute = 750,
        estimated = true, sodiumKnown = false, unit = Nutrition(600.0, 18.0, 75.0, 22.0, 0.0)
    )
    val backupTemplate = MealTemplate(
        id = 1L, name = "早餐组合",
        items = listOf(MealTemplateItem(id = 1L, templateId = 1L, foodId = 1L, quantity = 0.5, sortOrder = 1)),
        createdAt = 123L, updatedAt = 456L
    )
    val backupPayload = BackupPayload(
        exportedAt = "2026-12-25T12:00:00+08:00",
        appVersion = "0.8.0",
        plan = DailyPlan(2000, 100.0, 250.0, 65.0, 1500.5),
        foods = backupFoods,
        barcodes = listOf(backupBarcode),
        units = listOf(backupUnit),
        entries = listOf(backupEntry, metaEntry),
        templates = listOf(backupTemplate),
        bodyLogs = listOf(BodyLog(epochDay = backupDay, weightKg = 70.5, waterMl = 1500.0))
    )
    val backupJson = BackupCodec.encodeJson(backupPayload)
    val decodedBackup = BackupCodec.decodeJson(backupJson)
    check(
        "backup JSON round-trips foods (including archived), barcodes, units, plan and entries",
        decodedBackup is BackupDecodeResult.Success && decodedBackup.payload == backupPayload,
        backupJson.take(240)
    )
    check(
        "backup JSON carries archived flag, optional sodium limit, barcode and common unit",
        backupJson.contains("\"archived\":true") && backupJson.contains("\"sodium_limit_mg\":1500.5") &&
            backupJson.contains("\"code\":\"6973431860182\"") && backupJson.contains("\"label\":\"1块\"") &&
            backupJson.contains("\"templates\":[") && backupJson.contains("\"body_logs\":[") &&
            backupJson.contains("\"weight_kg\":70.5") &&
            backupJson.contains("\"note\":\"外食估算，含烹调油\"") &&
            backupJson.contains("\"eaten_minute\":750") &&
            backupJson.contains("\"estimated\":true") && backupJson.contains("\"sodium_known\":false")
    )
    check(
        "backup JSON rejects wrong schema, invalid JSON, dangling barcode and bad meal",
        BackupCodec.decodeJson("not json") == BackupDecodeResult.Failure &&
            BackupCodec.decodeJson(backupJson.replace("\"schema_version\":1", "\"schema_version\":2")) == BackupDecodeResult.Failure &&
            BackupCodec.decodeJson(backupJson.replace("\"food_id\":2,\"code\"", "\"food_id\":99,\"code\"")) == BackupDecodeResult.Failure &&
            BackupCodec.decodeJson(backupJson.replace("\"meal\":\"breakfast\"", "\"meal\":\"brunch\"")) == BackupDecodeResult.Failure
    )
    val legacyBackupJson = backupJson.replace(
        Regex(",\"note\":\"[^\"]*\",\"eaten_minute\":(?:null|[0-9]+),\"estimated\":(?:true|false),\"sodium_known\":(?:true|false)"),
        ""
    )
    val legacyDecoded = BackupCodec.decodeJson(legacyBackupJson)
    check(
        "backup JSON missing v0.10 entry metadata stays importable with safe defaults",
        legacyDecoded is BackupDecodeResult.Success &&
            legacyDecoded.payload.entries.size == 2 &&
            legacyDecoded.payload.entries.all {
                it.note == "" && it.eatenMinute == null && !it.estimated && it.sodiumKnown
            },
        "stillHasNote=${legacyBackupJson.contains("\"note\":")} decoded=${legacyDecoded::class.simpleName} " +
            "entries=${(legacyDecoded as? BackupDecodeResult.Success)?.payload?.entries?.joinToString { "${it.note}|${it.eatenMinute}|${it.estimated}|${it.sodiumKnown}" }}"
    )
    val backupCsv = BackupCodec.encodeCsv(listOf(backupEntry))
    check(
        "CSV export has BOM, header, one daily summary and one consumed-total entry",
        backupCsv.startsWith("\uFEFFrecord_type,date,meal,food,serving,quantity,kcal,protein_g,carbs_g,fat_g,sodium_mg,created_at,entries,eaten_time,note,estimated,sodium_known\r\n") &&
            backupCsv.contains("daily,2026-12-25,,,,,35,3.5,7,1.75,3.5,,1,,,0,1\r\n") &&
            backupCsv.contains("entry,2026-12-25,breakfast,\"燕麦, \"\"招牌\"\"\",1碗（150 g）,0.35,35,3.5,7,1.75,3.5,1234,,,,0,1\r\n")
    )
    check(
        "CSV export for empty history still has the header",
        BackupCodec.encodeCsv(emptyList()).trimEnd().endsWith(",sodium_known")
    )
    val metaCsv = BackupCodec.encodeCsv(listOf(metaEntry))
    check(
        "CSV export carries time, note, estimated and unknown-sodium flags; daily sodium excludes unknown",
        metaCsv.contains("daily,2026-12-26,,,,,210,6.3,26.25,7.7,0,,1,,,1,0\r\n") &&
            metaCsv.contains("entry,2026-12-26,lunch,外食炒饭,1碗（150 g）,0.35,210,6.3,26.25,7.7,0,1234,,12:30,外食估算，含烹调油,1,0\r\n")
    )

    // ---- v0.10 note/time validation, unknown sodium and snapshot metadata ----
    check(
        "validateNote trims and enforces max length; empty is allowed",
        IntakeRules.validateNote("  外食估算  ").valueOrNull == "外食估算" &&
            IntakeRules.validateNote("").valueOrNull == "" &&
            IntakeRules.validateNote("x".repeat(281)).errorOrNull == IntakeError.NOTE_TOO_LONG &&
            IntakeRules.validateNote("x".repeat(280)).isValid
    )
    check(
        "parseEatenMinute accepts optional 24h times and rejects impossible values",
        IntakeRules.parseEatenMinute("").valueOrNull == null &&
            IntakeRules.parseEatenMinute("9:05").valueOrNull == 545 &&
            IntakeRules.parseEatenMinute("23:59").valueOrNull == 1439 &&
            IntakeRules.parseEatenMinute("24:00").errorOrNull == IntakeError.TIME_FORMAT &&
            IntakeRules.parseEatenMinute("12:60").errorOrNull == IntakeError.TIME_FORMAT &&
            IntakeRules.parseEatenMinute("abc").errorOrNull == IntakeError.TIME_FORMAT
    )
    val knownEntry = entry(Meal.BREAKFAST, day = backupDay, unit = Nutrition(100.0, 5.0, 10.0, 2.0, 120.0))
    val unknownEntry = entry(Meal.LUNCH, day = backupDay, unit = Nutrition(200.0, 8.0, 20.0, 8.0, 0.0))
        .copy(sodiumKnown = false)
    val sodiumSum = IntakeMath.summarize(listOf(knownEntry, unknownEntry))
    val sodiumByMeal = IntakeMath.totalsByMeal(listOf(knownEntry, unknownEntry))
    check(
        "unknown sodium is excluded from day/meal totals but still leaves kcal/macros",
        close(sodiumSum.kcal, 300.0) && close(sodiumSum.sodiumMg, 120.0) &&
            close(sodiumByMeal.getValue(Meal.LUNCH).kcal, 200.0) &&
            close(sodiumByMeal.getValue(Meal.LUNCH).sodiumMg, 0.0) &&
            IntakeMath.unknownSodiumCount(listOf(knownEntry, unknownEntry)) == 1
    )
    val unknownTrend = TrendMath.build(listOf(knownEntry, unknownEntry), backupDay, 7)
    check(
        "trend sodium average uses days with known sodium and reports the denominator",
        unknownTrend.sodiumLoggedDays == 1 && close(unknownTrend.sodiumAverageMg ?: -1.0, 120.0)
    )

    // ---- Meal templates, body logs and native trend math ----
    val templateResult = IntakeRules.validateTemplate(
        " 早餐组合 ", listOf(MealTemplateItem(foodId = 1L, quantity = 0.5))
    )
    check(
        "validateTemplate trims name and requires valid ingredients",
        templateResult.valueOrNull?.name == "早餐组合" &&
            IntakeRules.validateTemplate("", listOf(MealTemplateItem(foodId = 1L))).errorOrNull == IntakeError.TEMPLATE_NAME_BLANK &&
            IntakeRules.validateTemplate("a".repeat(61), listOf(MealTemplateItem(foodId = 1L))).errorOrNull == IntakeError.TEMPLATE_NAME_TOO_LONG &&
            IntakeRules.validateTemplate("x", emptyList()).errorOrNull == IntakeError.TEMPLATE_ITEMS_EMPTY &&
            IntakeRules.validateTemplate("x", listOf(MealTemplateItem(foodId = 1L, quantity = 0.001))).errorOrNull == IntakeError.TEMPLATE_ITEM_INVALID
    )
    val templateTotal = backupTemplate.totalNutrition { id ->
        backupFoods.firstOrNull { it.id == id }
    }
    check(
        "template total sums current food nutrition × ingredient quantity",
        close(templateTotal, backupFoods[0].unit.scaled(0.5))
    )
    check(
        "validateBodyLog accepts optional weight/water, both blank clears, and enforces bounds",
        IntakeRules.validateBodyLog(backupDay, "70.5", "1500").valueOrNull ==
            BodyLog(backupDay, 70.5, 1500.0) &&
            IntakeRules.validateBodyLog(backupDay, "", "").valueOrNull == BodyLog(backupDay, null, null) &&
            IntakeRules.validateBodyLog(backupDay, "abc", "").errorOrNull == IntakeError.BODY_WEIGHT_FORMAT &&
            IntakeRules.validateBodyLog(backupDay, "19.9", "").errorOrNull == IntakeError.BODY_WEIGHT_OUT_OF_RANGE &&
            IntakeRules.validateBodyLog(backupDay, "", "0").errorOrNull == IntakeError.BODY_WATER_OUT_OF_RANGE &&
            IntakeRules.validateBodyLog(backupDay, "", "1500.5").valueOrNull?.waterMl == 1500.5
    )
    val dayToday = LocalDate.of(2026, 12, 26).toEpochDay()
    val trendDay = dayToday - 2
    val trendEntries = listOf(
        entry(Meal.BREAKFAST, day = trendDay, unit = Nutrition(100.0, 10.0, 20.0, 5.0, 12.0)),
        entry(Meal.DINNER, day = dayToday, quantity = 2.0, unit = Nutrition(100.0, 10.0, 20.0, 5.0, 12.0))
    )
    val trend = TrendMath.build(trendEntries, dayToday, 7)
    check(
        "TrendMath fills 7 daily points and averages only logged days",
        trend.points.size == 7 && trend.loggedDays == 2 &&
            close(trend.points[4].kcal, 100.0) && close(trend.points[6].kcal, 200.0) &&
            trend.points[0].logged == false && close(trend.averageKcal, 150.0) &&
            close(trend.sodiumAverageMg ?: -1.0, 18.0)
    )
    val shares = trend.macroShares
    check(
        "TrendMath macro shares are energy-based and sum to 100",
        shares.proteinPct > 0.0 && shares.carbsPct > shares.proteinPct &&
            shares.fatPct > shares.proteinPct &&
            abs(shares.proteinPct + shares.carbsPct + shares.fatPct - 100.0) < 1e-6
    )
    val bodySeries = TrendMath.weightSeries(
        listOf(
            BodyLog(dayToday - 2, weightKg = 70.5, waterMl = 1000.0),
            BodyLog(dayToday - 1, waterMl = 1500.0),
            BodyLog(dayToday, weightKg = 70.1, waterMl = 2000.0)
        )
    )
    check(
        "TrendMath weight series ignores missing weights and reports change/water average",
        bodySeries.size == 2 && close(bodySeries.last().second, 70.1) &&
            close(TrendMath.weightChange(bodySeries) ?: 0.0, -0.4) &&
            close(TrendMath.waterAverage(listOf(BodyLog(1, waterMl = 1000.0), BodyLog(2, waterMl = 1500.0))) ?: 0.0, 1250.0)
    )

    println()
    println("$passed passed, $failed failed")
    if (failed > 0) exitProcess(1)
}

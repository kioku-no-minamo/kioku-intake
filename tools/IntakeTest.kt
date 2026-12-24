package com.kiokunominamo.intake

import kotlin.math.abs
import kotlin.system.exitProcess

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
    fat: String = "65"
): IntakeError? = IntakeRules.validatePlan(kcal, protein, carbs, fat).errorOrNull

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
        "parseQuantity accepts trimmed decimals with up to two places",
        IntakeRules.parseQuantity("1") == 1.0 && IntakeRules.parseQuantity(" 2.5 ") == 2.5 &&
            IntakeRules.parseQuantity("0.25") == 0.25 && IntakeRules.parseQuantity("50.00") == 50.0 &&
            IntakeRules.parseQuantity("12.34") == 12.34 && IntakeRules.parseQuantity(".5") == 0.5
    )
    check(
        "parseQuantity accepts full-width digits and decimal point",
        IntakeRules.parseQuantity("１２．５") == 12.5 && IntakeRules.parseQuantity("０．２５") == 0.25 &&
            IntakeRules.parseQuantity("　３　") == 3.0
    )
    check(
        "parseQuantity rejects values outside 0.25..50",
        IntakeRules.parseQuantity("0.24") == null && IntakeRules.parseQuantity("50.01") == null &&
            IntakeRules.parseQuantity("-1") == null && IntakeRules.parseQuantity("0") == null
    )
    val malformedQuantities = listOf(
        "", "   ", "abc", "1,5", "1e2", "NaN", "Infinity", "-Infinity", "1.234", "1.2.3", "1.", "--1"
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
            close(IntakeRules.adjustQuantity(0.25, -1), 0.25) && close(IntakeRules.adjustQuantity(49.8, 10), 50.0) &&
            close(IntakeRules.adjustQuantity(1.0, -10), 0.25)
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

    println()
    println("$passed passed, $failed failed")
    if (failed > 0) exitProcess(1)
}

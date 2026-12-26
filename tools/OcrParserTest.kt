package com.kiokunominamo.intake

import kotlin.system.exitProcess

/**
 * Pure-JVM assertions for OcrParser. No Android, no Gradle:
 * `tools/test_ocr_parser.ps1` compiles OcrParser.kt + this file and runs it.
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

private fun expect(label: String, actual: String, expected: String) {
    check(label, actual == expected, "expected '$expected' but was '$actual'")
}

private fun expectInt(label: String, actual: Int, expected: Int) {
    check(label, actual == expected, "expected $expected but was $actual")
}

/** English language energy label with a per-serving basis. */
private fun englishEnergy(line: String): OcrDraft = OcrParser.parse(
    listOf(
        OcrTextLine("Test Crackers"),
        OcrTextLine("Nutrition Facts"),
        OcrTextLine("Serving size 1 cup"),
        OcrTextLine(line)
    )
)

/** Chinese label with a per-100-g header and a single energy line. */
private fun chineseEnergy(line: String): OcrDraft = OcrParser.parse(
    listOf(
        OcrTextLine("测试饼干"),
        OcrTextLine("营养成分表"),
        OcrTextLine("项目 每100克 NRV%"),
        OcrTextLine(line)
    )
)

private fun allBlank(label: String, draft: OcrDraft) {
    check(
        "$label: six fields are blank",
        draft.name.isEmpty() && draft.serving.isEmpty() && draft.kcal.isEmpty() &&
            draft.protein.isEmpty() && draft.carbs.isEmpty() && draft.fat.isEmpty()
    )
    check(
        "$label: all confidences are 0",
        draft.nameConfidence == 0 && draft.servingConfidence == 0 && draft.kcalConfidence == 0 &&
            draft.proteinConfidence == 0 && draft.carbsConfidence == 0 && draft.fatConfidence == 0
    )
    check("$label: basis is UNKNOWN", draft.basis == OcrBasis.UNKNOWN)
    expectInt("$label: presentCount is 0", draft.presentCount(), 0)
    expectInt("$label: needsReviewCount is 7", draft.needsReviewCount(), 7)
}

fun main() {
    println("ocr parser tests")

    // ---- 1. Chinese label: title, kJ conversion, grams, trailing NRV%, per 100 g ----
    val zh = OcrParser.parse(
        listOf(
            OcrTextLine("  香浓燕麦饼干  "),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("能量 1800千焦 21%"),
            OcrTextLine("蛋白质 12.5克 21%"),
            OcrTextLine("脂肪 8.2克 14%"),
            OcrTextLine("碳水化合物 56克 19%"),
            OcrTextLine("钠 200毫克 10%")
        )
    )
    expect("zh kJ label: name", zh.name, "香浓燕麦饼干")
    expect("zh kJ label: basis PER_100_G", zh.basis.name, "PER_100_G")
    expect("zh kJ label: serving 100 g", zh.serving, "100 g")
    expectInt("zh kJ label: servingConfidence from basis line", zh.servingConfidence, 100)
    expect("zh kJ label: 1800 kJ -> 430.21 kcal", zh.kcal, "430.21")
    expect("zh kJ label: protein", zh.protein, "12.5")
    expect("zh kJ label: fat (not a sodium/other row)", zh.fat, "8.2")
    expect("zh kJ label: carbs", zh.carbs, "56")
    expectInt("zh kJ label: nameConfidence", zh.nameConfidence, 100)
    expectInt("zh kJ label: kcalConfidence", zh.kcalConfidence, 100)
    expectInt("zh kJ label: proteinConfidence", zh.proteinConfidence, 100)
    expectInt("zh kJ label: carbsConfidence", zh.carbsConfidence, 100)
    expectInt("zh kJ label: fatConfidence", zh.fatConfidence, 100)
    expect("zh kJ label: sodium mg", zh.sodiumMg, "200")
    expectInt("zh kJ label: sodium confidence", zh.sodiumConfidence, 100)
    expectInt("zh kJ label: presentCount", zh.presentCount(), 7)
    expectInt("zh kJ label: needsReviewCount", zh.needsReviewCount(), 0)

    // ---- 2. Chinese label: direct kcal, per-serving, split serving phrase ----
    val zhDirect = OcrParser.parse(
        listOf(
            OcrTextLine("红枣夹心饼干"),
            OcrTextLine("每份 30克"),
            OcrTextLine("能量 520千卡"),
            OcrTextLine("蛋白质 6.5克"),
            OcrTextLine("脂肪 24克"),
            OcrTextLine("碳水化合物 66克")
        )
    )
    expect("zh per-serving: name", zhDirect.name, "红枣夹心饼干")
    check("zh per-serving: basis PER_SERVING", zhDirect.basis == OcrBasis.PER_SERVING)
    expect("zh per-serving: serving phrase kept", zhDirect.serving, "每份 30克")
    expectInt("zh per-serving: servingConfidence", zhDirect.servingConfidence, 100)
    expect("zh per-serving: 千卡 used directly (not /4.184)", zhDirect.kcal, "520")
    expect("zh per-serving: protein", zhDirect.protein, "6.5")
    expect("zh per-serving: fat", zhDirect.fat, "24")
    expect("zh per-serving: carbs", zhDirect.carbs, "66")
    expectInt("zh per-serving: presentCount", zhDirect.presentCount(), 6)
    expectInt("zh per-serving: missing sodium counted for review", zhDirect.needsReviewCount(), 1)

    val zhSplit = OcrParser.parse(
        "黑芝麻糊\n热量 180大卡\n每份\n30克\n蛋白质 5克\n脂肪 3克\n碳水 40克"
    )
    expect("zh split serving: name", zhSplit.name, "黑芝麻糊")
    check("zh split serving: basis PER_SERVING", zhSplit.basis == OcrBasis.PER_SERVING)
    expect("zh split serving: phrase joined across two lines", zhSplit.serving, "每份 30克")
    expectInt("zh split serving: servingConfidence from 每份 line", zhSplit.servingConfidence, 100)
    expect("zh split serving: 大卡 used directly", zhSplit.kcal, "180")
    expect("zh split serving: protein", zhSplit.protein, "5")
    expect("zh split serving: fat", zhSplit.fat, "3")
    expect("zh split serving: 碳水 alias", zhSplit.carbs, "40")

    // ---- 3. English FDA-style label: sub-rows must not be borrowed ----
    val fda = OcrParser.parse(
        listOf(
            OcrTextLine("Oatmeal Raisin Cookies"),
            OcrTextLine("Nutrition Facts"),
            OcrTextLine("Serving size 2/3 cup (55g)"),
            OcrTextLine("Calories 230"),
            OcrTextLine("Total Fat 8g 10%"),
            OcrTextLine("Saturated Fat 1g 5%"),
            OcrTextLine("Trans Fat 0g"),
            OcrTextLine("Cholesterol 0mg 0%"),
            OcrTextLine("Sodium 160mg 7%"),
            OcrTextLine("Total Carbohydrate 37g 13%"),
            OcrTextLine("Dietary Fiber 4g 15%"),
            OcrTextLine("Total Sugars 12g"),
            OcrTextLine("Includes 10g Added Sugars 20%"),
            OcrTextLine("Protein 4g"),
            OcrTextLine("Vitamin D 0mcg 0%"),
            OcrTextLine("Calcium 20mg 2%"),
            OcrTextLine("Iron 1.8mg 10%"),
            OcrTextLine("Potassium 200mg 4%")
        )
    )
    expect("fda: name before Nutrition Facts", fda.name, "Oatmeal Raisin Cookies")
    check("fda: basis PER_SERVING", fda.basis == OcrBasis.PER_SERVING)
    expect("fda: serving phrase", fda.serving, "Serving size 2/3 cup (55g)")
    expectInt("fda: servingConfidence", fda.servingConfidence, 100)
    expect("fda: Calories 230 prefilled as kcal", fda.kcal, "230")
    expect("fda: Total Fat 8g (not saturated/trans)", fda.fat, "8")
    expect("fda: Total Carbohydrate 37g (not fiber/sugars)", fda.carbs, "37")
    expect("fda: Protein 4g", fda.protein, "4")
    expectInt("fda: presentCount", fda.presentCount(), 7)
    expectInt("fda: needsReviewCount", fda.needsReviewCount(), 0)

    // ---- 4. Energy sources, units and "Calories from Fat" ----
    expect("energy: kJ converted", chineseEnergy("能量 418.4千焦").kcal, "100")
    expect("energy: 热量 alias", chineseEnergy("热量 418.4千焦").kcal, "100")
    expect("energy: 千卡 is direct", chineseEnergy("能量 123千卡").kcal, "123")
    expect("energy: 大卡 is direct", chineseEnergy("能量 123大卡").kcal, "123")
    expect("energy: 千焦 converted, not read as 千卡", chineseEnergy("能量 1000千焦").kcal, "239.01")
    expect("energy: 4.184 kJ is exactly 1 kcal", chineseEnergy("能量 4.184kJ").kcal, "1")
    expect("energy: zero kJ stays zero", chineseEnergy("能量 0千焦").kcal, "0")
    expect("energy: explicit kcal wins over earlier kJ", chineseEnergy("能量 2000千焦（480千卡）").kcal, "480")
    expect("energy: header-unit kcal line", chineseEnergy("能量（kcal）123 6%").kcal, "123")
    expect("energy: header-unit kJ line", chineseEnergy("能量(kJ) 1000 12%").kcal, "239.01")
    check("energy: Chinese 能量 without a unit is blank", chineseEnergy("能量 1800").kcal.isEmpty())
    check("energy: Chinese 热量 without a unit is blank", chineseEnergy("热量 1800 21%").kcal.isEmpty())
    expect("energy: English kJ converted", englishEnergy("Energy 500 kJ").kcal, "119.5")
    expect("energy: English kJ + kcal uses explicit kcal", englishEnergy("Energy 500kJ 120kcal").kcal, "120")
    expect("energy: English kcal abbreviation direct", englishEnergy("Calories 230 kcal").kcal, "230")
    expect("energy: Calories with no unit is kcal by label convention", englishEnergy("Calories 230").kcal, "230")
    check("energy: Energy without any unit is blank", englishEnergy("Energy 1800").kcal.isEmpty())
    check("energy: Energy with only a percentage is blank", englishEnergy("Energy 1800 21%").kcal.isEmpty())
    expect("energy: calories from fat line alone is not total kcal", englishEnergy("Calories from Fat 30").kcal, "")
    expect("energy: Calories from Fat before Calories is skipped", englishEnergy("Calories from Fat 30 Calories 120").kcal, "120")
    expect("energy: Calories from Fat after Calories is ignored", englishEnergy("Calories 120 Calories from Fat 30").kcal, "120")
    expect("energy: explicit kcal chosen after a bare number", englishEnergy("Energy 1800 21% 430 kcal").kcal, "430")
    expect("energy: single-line English kJ", englishEnergy("Energy 418.4 kJ").kcal, "100")

    // ---- 5. Low confidence: prefill but flag; missing is blank; thresholds ----
    val flagged = OcrParser.parse(
        listOf(
            OcrTextLine("燕麦饼干", 95),
            OcrTextLine("营养成分表", 100),
            OcrTextLine("项目 每100克 NRV%", 80),
            OcrTextLine("能量 1800千焦 21%", 40),
            OcrTextLine("蛋白质 12.5克 21%", 40),
            OcrTextLine("脂肪 8克", 90)
        )
    )
    expect("low-confidence: name prefilled", flagged.name, "燕麦饼干")
    expectInt("low-confidence: name confidence", flagged.nameConfidence, 95)
    expect("low-confidence: serving prefilled", flagged.serving, "100 g")
    expectInt("low-confidence: serving confidence", flagged.servingConfidence, 80)
    expect("low-confidence: kcal prefilled", flagged.kcal, "430.21")
    expectInt("low-confidence: kcal confidence", flagged.kcalConfidence, 40)
    expect("low-confidence: protein prefilled", flagged.protein, "12.5")
    expectInt("low-confidence: protein confidence", flagged.proteinConfidence, 40)
    expect("low-confidence: fat prefilled", flagged.fat, "8")
    expectInt("low-confidence: fat confidence", flagged.fatConfidence, 90)
    check("low-confidence: missing carbs blank", flagged.carbs.isEmpty())
    expectInt("low-confidence: missing carbs confidence 0", flagged.carbsConfidence, 0)
    expectInt("low-confidence: presentCount", flagged.presentCount(), 5)
    expectInt("low-confidence: whole default draft flagged (kcal, protein, carbs, sodium)", flagged.needsReviewCount(), 4)
    expectInt("low-confidence: threshold 40 excludes confidence == 40", flagged.needsReviewCount(40), 2)
    expectInt("low-confidence: threshold 41 flags 40s too", flagged.needsReviewCount(41), 4)
    expectInt("low-confidence: threshold 0 counts blank only", flagged.needsReviewCount(0), 2)
    expectInt("low-confidence: threshold 101 counts all seven", flagged.needsReviewCount(101), 7)
    expectInt("public CONFIDENCE_REVIEW is 65", OcrParser.CONFIDENCE_REVIEW, 65)

    val boundary = OcrParser.parse(
        listOf(
            OcrTextLine("燕麦饼干", 65),
            OcrTextLine("营养成分表", 100),
            OcrTextLine("项目 每100克 NRV%", 65),
            OcrTextLine("能量 418.4千焦", 65),
            OcrTextLine("蛋白质 10克", 64),
            OcrTextLine("脂肪 2克", 100),
            OcrTextLine("碳水化合物 20克", 100)
        )
    )
    expectInt("threshold: confidence 64 is flagged", boundary.needsReviewCount(), 2)
    expectInt("threshold: confidence 65 is not flagged", boundary.needsReviewCount(65), 2)
    expectInt("threshold: 64 is not below 64", boundary.needsReviewCount(64), 1)
    expectInt("threshold: 66 flags the 65s too", boundary.needsReviewCount(66), 5)
    expectInt("threshold: presentCount includes low-confidence prefills", boundary.presentCount(), 6)

    val manual = OcrDraft(
        name = "A", serving = "1", kcal = "10", protein = "", carbs = "20", fat = "3",
        nameConfidence = 100, servingConfidence = 100, kcalConfidence = 65, proteinConfidence = 0,
        carbsConfidence = 64, fatConfidence = 100
    )
    expectInt("manual draft: presentCount", manual.presentCount(), 5)
    expectInt("manual draft: needsReview default counts blank + 64", manual.needsReviewCount(), 3)
    expectInt("manual draft: confidence 65 not flagged at default", manual.needsReviewCount(65), 3)
    expectInt("manual draft: confidence 65 flagged at 66", manual.needsReviewCount(66), 4)
    expectInt("manual draft: blank always flagged even at threshold 0", manual.needsReviewCount(0), 2)
    expectInt("manual draft: blank counted at negative threshold", manual.needsReviewCount(-5), 2)
    check("manual draft: default basis UNKNOWN", manual.basis == OcrBasis.UNKNOWN)
    val copied = manual.copy(kcal = "11")
    check("manual draft: data-class copy keeps confidence/basis", copied.kcal == "11" && copied.kcalConfidence == 65 &&
        copied.basis == OcrBasis.UNKNOWN)

    // ---- 6. Zero values, commas, decimals, no-space OCR, signs, rejected units ----
    val numeric = OcrParser.parse(
        listOf(
            OcrTextLine("营养燕麦饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("能量 1,800.0 kJ 21%"),
            OcrTextLine("蛋白质 0 g 0%"),
            OcrTextLine("脂肪 1,234.50克 10%"),
            OcrTextLine("碳水化合物 0.00克 0%")
        )
    )
    expect("numeric: comma+decimal kJ -> kcal", numeric.kcal, "430.21")
    expect("numeric: zero grams -> 0", numeric.protein, "0")
    expect("numeric: thousands comma + trailing zero", numeric.fat, "1234.5")
    expect("numeric: 0.00 -> 0", numeric.carbs, "0")

    val compactOcr = OcrParser.parse(
        listOf(
            OcrTextLine("营养燕麦饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目每100克NRV%"),
            OcrTextLine("能量1800千焦21%"),
            OcrTextLine("蛋白质+12.5克21%"),
            OcrTextLine("脂肪0g10%"),
            OcrTextLine("碳水化合物56.00克19%")
        )
    )
    expect("no-space OCR: kJ converted", compactOcr.kcal, "430.21")
    expect("no-space OCR: plus sign accepted", compactOcr.protein, "12.5")
    expect("no-space OCR: 0g", compactOcr.fat, "0")
    expect("no-space OCR: trailing zeros normalized", compactOcr.carbs, "56")

    val leadingDot = OcrParser.parse(
        listOf(
            OcrTextLine("测试饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("脂肪 .5克 3%")
        )
    )
    expect("leading-dot decimal .5克 -> 0.5", leadingDot.fat, "0.5")
    check("leading-dot label: kcal missing", leadingDot.kcal.isEmpty())
    expectInt("leading-dot label: presentCount", leadingDot.presentCount(), 3)
    expectInt("leading-dot label: needsReviewCount", leadingDot.needsReviewCount(), 4)

    val badComma = OcrParser.parse(
        listOf(
            OcrTextLine("测试饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("蛋白质 1,23.5克 10%"),
            OcrTextLine("脂肪 12,5克")
        )
    )
    check("malformed thousands grouping: protein not guessed", badComma.protein.isEmpty())
    check("decimal comma is not a decimal separator: fat blank", badComma.fat.isEmpty())
    expectInt("decimal comma: protein confidence 0", badComma.proteinConfidence, 0)
    expectInt("decimal comma: fat confidence 0", badComma.fatConfidence, 0)

    val rejected = OcrParser.parse(
        listOf(
            OcrTextLine("测试饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("蛋白质 -2.5克 21%"),
            OcrTextLine("脂肪 250mg 20%"),
            OcrTextLine("碳水化合物 0.5毫克 4%")
        )
    )
    check("negative protein is rejected", rejected.protein.isEmpty())
    check("mg fat is rejected", rejected.fat.isEmpty())
    check("毫克 carbs are rejected", rejected.carbs.isEmpty())
    check("rejected values: kcal stays blank", rejected.kcal.isEmpty())
    expectInt("rejected values: presentCount is name+serving", rejected.presentCount(), 2)
    expectInt("rejected values: needsReviewCount is the five missing fields", rejected.needsReviewCount(), 5)
    expectInt("rejected values: protein confidence 0", rejected.proteinConfidence, 0)
    expectInt("rejected values: fat confidence 0", rejected.fatConfidence, 0)
    expectInt("rejected values: carbs confidence 0", rejected.carbsConfidence, 0)

    val negativeEnergy = OcrParser.parse(
        listOf(
            OcrTextLine("测试饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("能量 -100千焦"),
            OcrTextLine("蛋白质 10克")
        )
    )
    check("negative energy is rejected", negativeEnergy.kcal.isEmpty())
    expectInt("negative energy: kcal confidence 0", negativeEnergy.kcalConfidence, 0)
    expect("negative energy: other fields still parse", negativeEnergy.protein, "10")
    expectInt("negative energy: presentCount", negativeEnergy.presentCount(), 3)

    val badThenGood = OcrParser.parse(
        listOf(
            OcrTextLine("测试饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("蛋白质 250mg 20%"),
            OcrTextLine("蛋白质 10g 20%")
        )
    )
    expect("a later valid gram row is used after a rejected mg row", badThenGood.protein, "10")

    // ---- 7. Header units in a gap like 蛋白质(g) 12.5 21% ----
    val headerUnits = OcrParser.parse(
        listOf(
            OcrTextLine("燕麦饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("能量（kJ）1800 21%"),
            OcrTextLine("蛋白质(g) 12.5 21%"),
            OcrTextLine("脂肪（克） 8 14%"),
            OcrTextLine("碳水化合物(g) 56 19%")
        )
    )
    expect("header unit: energy kJ converted", headerUnits.kcal, "430.21")
    expect("header unit: protein grams", headerUnits.protein, "12.5")
    expect("header unit: fat grams (full-width brackets)", headerUnits.fat, "8")
    expect("header unit: carbs grams", headerUnits.carbs, "56")
    check("header unit: other fields did not disturb basis", headerUnits.basis == OcrBasis.PER_100_G)

    val headerRejected = OcrParser.parse(
        listOf(
            OcrTextLine("燕麦饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("蛋白质(g) 250mg 20%"),
            OcrTextLine("脂肪(g) 21%"),
            OcrTextLine("碳水化合物(g) 250 milligrams 8%")
        )
    )
    check("header unit: attached mg still rejected", headerRejected.protein.isEmpty())
    check("header unit: a lone percentage is not taken as grams", headerRejected.fat.isEmpty())
    check("header unit: spelled-out milligrams still rejected", headerRejected.carbs.isEmpty())

    // ---- 8. Basis detection variants and confidence ----
    val per100Variants = listOf("Per 100 g", "per100g", "每100克", "每 100 克", "每100g", "每100公克", "per 100 grams")
    for (variant in per100Variants) {
        val draft = OcrParser.parse(
            listOf(
                OcrTextLine("Test Food"),
                OcrTextLine("Nutrition Facts"),
                OcrTextLine(variant),
                OcrTextLine("Calories 100"),
                OcrTextLine("Protein 1g")
            )
        )
        check("basis variant '$variant' -> PER_100_G", draft.basis == OcrBasis.PER_100_G)
        expect("basis variant '$variant' -> serving 100 g", draft.serving, "100 g")
        expect("basis variant '$variant' -> Calories parsed", draft.kcal, "100")
    }

    val perServingVariants = listOf("每份", "每一份", "Serving size 1 cup", "Per serving", "per serving", "each serving")
    for (variant in perServingVariants) {
        val draft = OcrParser.parse(
            listOf(
                OcrTextLine("Test Food"),
                OcrTextLine("Nutrition Facts"),
                OcrTextLine(variant),
                OcrTextLine("Calories 100")
            )
        )
        check("per-serving variant '$variant' -> PER_SERVING", draft.basis == OcrBasis.PER_SERVING)
        check("per-serving variant '$variant' -> serving phrase captured", draft.serving.isNotEmpty())
        expectInt("per-serving variant '$variant' -> servingConfidence", draft.servingConfidence, 100)
    }

    val mlLabel = OcrParser.parse(
        listOf(
            OcrTextLine("鲜榨橙汁饮料"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100毫升 NRV%"),
            OcrTextLine("能量 180千焦 2%"),
            OcrTextLine("蛋白质 0克"),
            OcrTextLine("脂肪 0克"),
            OcrTextLine("碳水化合物 10.5克")
        )
    )
    check("per 100 ml: basis PER_100_ML", mlLabel.basis == OcrBasis.PER_100_ML)
    expect("per 100 ml: serving 100 ml", mlLabel.serving, "100 ml")
    expectInt("per 100 ml: servingConfidence", mlLabel.servingConfidence, 100)
    expect("per 100 ml: kJ conversion", mlLabel.kcal, "43.02")
    expect("per 100 ml: zero protein -> 0", mlLabel.protein, "0")
    expect("per 100 ml: zero fat -> 0", mlLabel.fat, "0")
    expect("per 100 ml: carbs", mlLabel.carbs, "10.5")

    val mlEnglish = OcrParser.parse(
        "Orange Juice\nNutrition Facts\nPer 100 ml\nEnergy 180 kJ\nTotal Fat 0g\nTotal Carbohydrate 10g\nProtein 1g"
    )
    check("English per 100 ml: basis PER_100_ML", mlEnglish.basis == OcrBasis.PER_100_ML)
    expect("English per 100 ml: serving 100 ml", mlEnglish.serving, "100 ml")
    expect("English per 100 ml: kJ conversion", mlEnglish.kcal, "43.02")
    expect("English per 100 ml: protein", mlEnglish.protein, "1")

    val splitServing = OcrParser.parse("燕麦饼干\nServing size\n1 cup (240 ml)\nCalories 230")
    check("split serving: basis PER_SERVING", splitServing.basis == OcrBasis.PER_SERVING)
    expect("split serving: phrase joined", splitServing.serving, "Serving size 1 cup (240 ml)")
    expectInt("split serving: phrase fits in 30 chars", splitServing.serving.length, 27)
    expectInt("split serving: confidence from basis line", splitServing.servingConfidence, 100)
    expect("split serving: energy still parsed", splitServing.kcal, "230")

    val noSizeServing = OcrParser.parse("燕麦饼干\nServing size\nCalories 230\nTotal Fat 8g")
    check("split serving without a size: basis PER_SERVING", noSizeServing.basis == OcrBasis.PER_SERVING)
    expect("split serving without a size: does not swallow Calories line", noSizeServing.serving, "Serving size")
    expect("split serving without a size: Calories still parsed", noSizeServing.kcal, "230")
    expect("split serving without a size: fat still parsed", noSizeServing.fat, "8")

    val longServing = OcrParser.parse(
        "燕麦饼干\nServing size 1 extra large family bowl (480 ml)\nCalories 300"
    )
    check("long serving: truncated to at most 30 chars", longServing.serving.length == 30)
    check("long serving: keeps the beginning of the phrase", longServing.serving.startsWith("Serving size 1 extra large"))
    expect("long serving: energy still parsed", longServing.kcal, "300")

    val weakServing = OcrParser.parse(
        "燕麦饼干\n份量 30克\n能量 120千卡\n蛋白质 2克"
    )
    check("weak serving phrase: basis stays UNKNOWN", weakServing.basis == OcrBasis.UNKNOWN)
    expect("weak serving phrase: serving captured", weakServing.serving, "份量 30克")
    expectInt("weak serving phrase: confidence from phrase line", weakServing.servingConfidence, 100)
    expect("weak serving phrase: kcal still parsed", weakServing.kcal, "120")
    expect("weak serving phrase: protein still parsed", weakServing.protein, "2")

    val lowBasis = OcrParser.parse(
        listOf(
            OcrTextLine("燕麦饼干", 90),
            OcrTextLine("项目 每100克 NRV%", 40),
            OcrTextLine("能量 418.4千焦", 90),
            OcrTextLine("蛋白质 10克", 90)
        )
    )
    check("low-confidence basis line: PER_100_G still set", lowBasis.basis == OcrBasis.PER_100_G)
    expect("low-confidence basis line: serving 100 g", lowBasis.serving, "100 g")
    expectInt("low-confidence basis line: servingConfidence is 40", lowBasis.servingConfidence, 40)
    expectInt("low-confidence basis line: low serving flagged with missing fields", lowBasis.needsReviewCount(), 4)

    val bothBases = OcrParser.parse(
        "燕麦饼干\n每份 30克\n营养成分表\n项目 每100克 NRV%\n能量 418.4千焦\n蛋白质 10克"
    )
    check("explicit per-100 marker wins over per-serving marker", bothBases.basis == OcrBasis.PER_100_G)
    expect("explicit per-100 marker: serving 100 g", bothBases.serving, "100 g")
    expect("explicit per-100 marker: title still found", bothBases.name, "燕麦饼干")
    expect("explicit per-100 marker: energy parsed", bothBases.kcal, "100")

    val onlyMetaNoBasis = OcrParser.parse(
        "燕麦饼干\n营养成分表\n能量 418.4千焦\n蛋白质 10克\n脂肪 1克\n碳水化合物 20克"
    )
    check("no basis marker: UNKNOWN", onlyMetaNoBasis.basis == OcrBasis.UNKNOWN)
    check("no basis marker: serving blank", onlyMetaNoBasis.serving.isEmpty())
    expectInt("no basis marker: servingConfidence 0", onlyMetaNoBasis.servingConfidence, 0)
    expectInt("no basis marker: presentCount is name + four values", onlyMetaNoBasis.presentCount(), 5)
    expectInt("no basis marker: needsReviewCount is serving and sodium", onlyMetaNoBasis.needsReviewCount(), 2)

    // ---- 9. Whitespace, form feeds, pipes, blank lines, raw text not mutated ----
    val ff = OcrParser.parse(
        "\n   \n燕麦饼干\r\n\u000C\n营养成分表\u000C\n项目 每100克 NRV%\u000C\n能量\u000C1800千焦 21%\u000C\n" +
            "蛋白质\u000C12.5克 21%\u000C\n脂肪 8\u000C克\n碳水化合物 56克\n\n\n"
    )
    expect("form feeds/blank lines: name", ff.name, "燕麦饼干")
    check("form feeds/blank lines: basis PER_100_G", ff.basis == OcrBasis.PER_100_G)
    expect("form feeds/blank lines: kcal", ff.kcal, "430.21")
    expect("form feeds/blank lines: protein split by form feed", ff.protein, "12.5")
    expect("form feeds/blank lines: fat split by form feed", ff.fat, "8")
    expect("form feeds/blank lines: carbs", ff.carbs, "56")

    val piped = OcrParser.parse(
        "| 全麦苏打饼干 |\n| 营养成分表 |\n| 项目 每100克 NRV% |\n| 能量 418.4千焦 |\n" +
            "| 蛋白质 10克 |\n| 脂肪 2克 |\n| 碳水化合物 20克 |"
    )
    expect("stray pipes: name", piped.name, "全麦苏打饼干")
    expect("stray pipes: kcal", piped.kcal, "100")
    expect("stray pipes: protein", piped.protein, "10")
    expect("stray pipes: fat", piped.fat, "2")
    expect("stray pipes: carbs", piped.carbs, "20")
    check("stray pipes: basis PER_100_G", piped.basis == OcrBasis.PER_100_G)

    val rawLines = listOf(
        OcrTextLine("  燕麦饼干  "),
        OcrTextLine(" 营养成分表 "),
        OcrTextLine(" 项目 每100克 NRV% "),
        OcrTextLine(" 能量 418.4千焦 10% ")
    )
    val snapshot = rawLines.map { it.text }
    val fromRaw = OcrParser.parse(rawLines)
    check("input OcrTextLine list/text is not mutated", rawLines.map { it.text } == snapshot &&
        rawLines[0].text == "  燕麦饼干  ")
    expect("input list still parses name", fromRaw.name, "燕麦饼干")
    expect("input list still parses kcal", fromRaw.kcal, "100")

    // ---- 10. Empty / garbage / very long input ----
    allBlank("empty string", OcrParser.parse(""))
    allBlank("whitespace/newline/form-feed only", OcrParser.parse("   \n\t\n\u000C\n\r\n   "))
    allBlank("symbol/number garbage", OcrParser.parse("@@@ ### %%% 12345\n!!!\n****\n||||\n"))
    allBlank("table-free word garbage", OcrParser.parse("random garbage words only\nno nutrition data here"))
    allBlank("empty line list", OcrParser.parse(emptyList()))
    allBlank("blank OcrTextLine list", OcrParser.parse(listOf(OcrTextLine("   "), OcrTextLine("\u000C"), OcrTextLine("|||"))))

    val huge = "x".repeat(200_000) + "\n" + "9,".repeat(20_000) + "\n" + "a b c ".repeat(40_000)
    val hugeDraft = OcrParser.parse(huge)
    allBlank("very long garbage text", hugeDraft)

    val longPrefix = OcrParser.parse(
        "x".repeat(50_000) + "\n燕麦饼干\n营养成分表\n项目 每100克 NRV%\n蛋白质 12.5克"
    )
    expect("very long line skipped, later title still found", longPrefix.name, "燕麦饼干")
    expect("very long line skipped, later protein still found", longPrefix.protein, "12.5")

    var hugeNumberOk = true
    try {
        val hugeNumber = chineseEnergy("能量 " + "9".repeat(2_000) + "千焦")
        hugeNumberOk = hugeNumber.kcal.isEmpty()
        val hugeDecimal = OcrParser.parse(
            listOf(
                OcrTextLine("测试饼干"),
                OcrTextLine("营养成分表"),
                OcrTextLine("项目 每100克 NRV%"),
                OcrTextLine("蛋白质 " + "1".repeat(2_000) + "g")
            )
        )
        hugeNumberOk = hugeNumberOk && hugeDecimal.protein.isEmpty()
    } catch (e: Exception) {
        hugeNumberOk = false
    }
    check("overlong numeric tokens are rejected without crashing", hugeNumberOk)

    // ---- 11. Name selection: noise, metadata, none, length, punctuation ----
    val titleAfterNoise = OcrParser.parse(
        "100 g\n25%\n燕麦饼干\n营养成分表\n项目 每100克 NRV%\n能量 418.4千焦"
    )
    expect("name: pure number/percent lines are skipped", titleAfterNoise.name, "燕麦饼干")

    val noTitle = OcrParser.parse(
        "营养成分表\n项目 每100克 NRV%\n能量 418.4千焦\n蛋白质 10克\n脂肪 2克\n碳水化合物 20克"
    )
    check("name: no plausible title -> blank", noTitle.name.isEmpty())
    expectInt("name: no plausible title -> confidence 0", noTitle.nameConfidence, 0)
    expectInt("name: missing title counted for review", noTitle.needsReviewCount(), 2)
    expectInt("name: other fields still present", noTitle.presentCount(), 5)

    val noTitleServing = OcrParser.parse(
        "100 g\n25%\nServing size 1 cup\nCalories 230\nTotal Fat 8g"
    )
    check("name: number/percent/serving lines never become the name", noTitleServing.name.isEmpty())
    expectInt("name: fallback confidence stays 0", noTitleServing.nameConfidence, 0)

    val longThenShort = OcrParser.parse(
        "a".repeat(61) + "\n燕麦饼干\nNutrition Facts\nServing size 1 cup\nCalories 100"
    )
    expect("name: 61-char line rejected, next plausible title used", longThenShort.name, "燕麦饼干")

    val onlyLong = OcrParser.parse("a".repeat(61) + "\nNutrition Facts\nServing size 1 cup\nCalories 100")
    check("name: overlong only candidate -> blank", onlyLong.name.isEmpty())
    expectInt("name: overlong only candidate -> confidence 0", onlyLong.nameConfidence, 0)

    val noisy = OcrParser.parse("  ★ 燕麦饼干 ★  \nNutrition Facts\nServing size 1 cup\nCalories 100")
    expect("name: leading/trailing punctuation noise trimmed", noisy.name, "燕麦饼干")

    val meta = OcrParser.parse(
        "配料：小麦粉、白砂糖\n燕麦饼干\n营养成分表\n项目 每100克 NRV%\n能量 418.4千焦"
    )
    expect("name: ingredient line skipped", meta.name, "燕麦饼干")

    val company = OcrParser.parse(
        "XX食品有限公司\n燕麦饼干\n营养成分表\n项目 每100克 NRV%\n能量 418.4千焦"
    )
    expect("name: company line skipped", company.name, "燕麦饼干")

    val noDefault = OcrParser.parse("---\n123\n%%%\nServing size 1 cup\nCalories 100")
    check("name: never invents a default product name", noDefault.name.isEmpty())
    expectInt("name: no invented name confidence", noDefault.nameConfidence, 0)

    // ---- 12. Merge/borrowing resistance and keyword aliases ----
    val merged = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\n" +
            "能量 500kJ 蛋白质 6g 脂肪 3g 碳水化合物 20g\n"
    )
    expect("merged row: energy", merged.kcal, "119.5")
    expect("merged row: protein", merged.protein, "6")
    expect("merged row: fat", merged.fat, "3")
    expect("merged row: carbs", merged.carbs, "20")

    val missingProtein = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\n蛋白质 脂肪 5g\n碳水化合物 20g"
    )
    check("merged line: protein does not borrow fat's grams", missingProtein.protein.isEmpty())
    expect("merged line: fat still parsed from its own keyword", missingProtein.fat, "5")
    expect("merged line: carbs still parsed", missingProtein.carbs, "20")

    val missingCarbs = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\n碳水化合物 膳食纤维 5g\n蛋白质 10g"
    )
    check("merged line: carbs does not borrow fiber's grams", missingCarbs.carbs.isEmpty())
    expect("merged line: protein after carbs still parsed", missingCarbs.protein, "10")

    val aliases = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\n" +
            "Protein 10 g 20%\nTotal Fat 4 g 6%\nTotal Carbohydrate 25 g 8%\n"
    )
    expect("alias: singular Protein", aliases.protein, "10")
    expect("alias: Total Fat", aliases.fat, "4")
    expect("alias: Total Carbohydrate", aliases.carbs, "25")

    val aliases2 = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\n" +
            "Proteins 9 g\nFat 3 g\nCarbohydrates 21 g\nEnergy 418.4 kJ\n"
    )
    expect("alias: Proteins", aliases2.protein, "9")
    expect("alias: Fat", aliases2.fat, "3")
    expect("alias: Carbohydrates", aliases2.carbs, "21")
    expect("alias: Energy kJ", aliases2.kcal, "100")

    val chineseShort = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\n能量 418.4千焦\n蛋白 9克\n脂肪 3克\n碳水 21克"
    )
    expect("alias: bare 蛋白 fallback", chineseShort.protein, "9")
    expect("alias: bare 碳水", chineseShort.carbs, "21")
    expect("alias: 脂肪", chineseShort.fat, "3")

    val qualifiers = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\n" +
            "蛋白质含量约为12.5克 21%\n脂肪 about 8 grams 10%\n碳水化合物 content: 56 g 19%"
    )
    expect("connector/qualifier: 蛋白质含量约为", qualifiers.protein, "12.5")
    expect("connector/qualifier: about ... grams", qualifiers.fat, "8")
    expect("connector/qualifier: content: ... g", qualifiers.carbs, "56")

    val claim = OcrParser.parse(
        "高蛋白燕麦饼干\nNutrition Facts\nServing size 30g\nCalories 120\nProtein 8g"
    )
    expect("claim word 高蛋白 is not treated as a protein row", claim.protein, "8")
    expect("name survives a protein claim in the title", claim.name, "高蛋白燕麦饼干")

    // ---- 13. Full-width typography and merged sub-row text ----
    val fullWidth = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\n能量 １８００千焦 ２１％\n蛋白质 １２．５克 ２１％\n" +
            "脂肪 ８．２克 １４％\n碳水化合物 ５６克 １９％"
    )
    expect("full-width digits/period: kJ energy converted", fullWidth.kcal, "430.21")
    expect("full-width digits/period: protein", fullWidth.protein, "12.5")
    expect("full-width digits/period: fat", fullWidth.fat, "8.2")
    expect("full-width digits: carbs", fullWidth.carbs, "56")
    check("full-width header still establishes PER_100_G", fullWidth.basis == OcrBasis.PER_100_G)

    val mergedSubRows = OcrParser.parse(
        listOf(
            OcrTextLine("燕麦饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("Total Fat 8g Saturated Fat 1g Trans Fat 0g"),
            OcrTextLine("Total Carbohydrate 37g Dietary Fiber 4g Total Sugars 12g"),
            OcrTextLine("Protein 4g")
        )
    )
    expect("merged sub-rows: total fat 8g (not the sub-row values)", mergedSubRows.fat, "8")
    expect("merged sub-rows: total carbohydrate 37g (not fiber/sugars)", mergedSubRows.carbs, "37")
    expect("merged sub-rows: protein 4g", mergedSubRows.protein, "4")

    val transThenTotal = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\nTrans Fat 0g Total Fat 8g"
    )
    expect("merged sub-rows: Trans Fat skipped, following Total Fat used", transThenTotal.fat, "8")

    val onlySubFats = OcrParser.parse(
        listOf(
            OcrTextLine("燕麦饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("Saturated Fat 1g"),
            OcrTextLine("Trans Fat 0g"),
            OcrTextLine("Polyunsaturated Fat 1g"),
            OcrTextLine("Monounsaturated Fat 1g"),
            OcrTextLine("饱和脂肪 1克"),
            OcrTextLine("反式脂肪 0克"),
            OcrTextLine("蛋白质 4g")
        )
    )
    check("only saturated/trans/poly/mono fat rows: total fat stays blank", onlySubFats.fat.isEmpty())
    expectInt("only sub-fat rows: fat confidence 0", onlySubFats.fatConfidence, 0)
    expect("only sub-fat rows: protein still parsed", onlySubFats.protein, "4")

    val onlySugarsAndFiber = OcrParser.parse(
        listOf(
            OcrTextLine("燕麦饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("Dietary Fiber 4g"),
            OcrTextLine("Total Sugars 12g"),
            OcrTextLine("Includes 10g Added Sugars 20%"),
            OcrTextLine("脂肪 2克")
        )
    )
    check("only fiber/sugars rows: total carbs stays blank", onlySugarsAndFiber.carbs.isEmpty())
    expectInt("only fiber/sugars rows: carbs confidence 0", onlySugarsAndFiber.carbsConfidence, 0)
    expect("only fiber/sugars rows: fat still parsed", onlySugarsAndFiber.fat, "2")

    // ---- common Tesseract glyph confusion in kJ/kcal units (observed on a clean label) ----
    val confusedKj = chineseEnergy("能量 1620干焦 19%")
    expect("OCR 干焦 variant is matched as 千焦", confusedKj.kcal, "387.19")
    val confusedKcal = chineseEnergy("能量 120干卡 6%")
    expect("OCR 干卡 variant is matched as 千卡", confusedKcal.kcal, "120")

    // ---- RapidOCR box geometry on the real bottle label (coordinates observed on device) ----
    fun piece(text: String, confidence: Int, left: Float, top: Float, right: Float, bottom: Float) =
        OcrPiece(text, confidence, left, top, right, bottom)
    val realLabelPieces = listOf(
        piece("圆乐", 44, 1025f, -50f, 2375f, 404f),
        piece("锁鲜·冷榨批", 86, 1768f, 1462f, 2365f, 1627f),
        piece("营养成分表", 80, 1194f, 1716f, 1709f, 1820f),
        piece("项目", 57, 841f, 1797f, 963f, 1863f),
        piece("每100mLNRV%", 82, 981f, 1797f, 1431f, 1891f),
        piece("项目", 68, 1420f, 1818f, 1601f, 1912f),
        piece("每100mLNRV%", 81, 1755f, 1845f, 2147f, 1945f),
        piece("能量", 83, 832f, 1885f, 904f, 1957f),
        piece("119kJ", 86, 1035f, 1888f, 1212f, 1973f),
        piece("1%", 81, 1322f, 1908f, 1428f, 1988f),
        piece("碳水化合物", 85, 1472f, 1930f, 1792f, 2017f),
        piece("7.0g", 71, 1857f, 1948f, 1972f, 2030f),
        piece("蛋白质", 86, 816f, 1961f, 932f, 2041f),
        piece("2%", 82, 2067f, 1964f, 2148f, 2041f),
        piece("0g", 58, 1129f, 1982f, 1210f, 2084f),
        piece("0%", 84, 1319f, 1987f, 1427f, 2074f),
        piece("696", 49, 1830f, 1990f, 2024f, 2159f),
        piece("—糖", 77, 1458f, 2007f, 1654f, 2097f),
        piece("脂肪", 82, 801f, 2036f, 885f, 2114f),
        piece("0%", 84, 1317f, 2070f, 1424f, 2155f),
        piece("bo", 58, 1151f, 2073f, 1203f, 2169f),
        piece("24mg", 57, 1801f, 2086f, 2013f, 2232f),
        piece("钠", 76, 1458f, 2090f, 1540f, 2173f),
        piece("1%", 83, 2078f, 2116f, 2157f, 2192f),
        piece("一饱和脂肪", 80, 814f, 2119f, 1045f, 2206f),
        piece("0", 54, 1129f, 2150f, 1163f, 2207f),
        piece("0%", 84, 1308f, 2153f, 1420f, 2241f),
        piece("b0", 62, 1143f, 2154f, 1197f, 2239f),
        piece("维生素C", 87, 1459f, 2177f, 1704f, 2258f),
        piece("8.0mg", 80, 1801f, 2182f, 1991f, 2283f),
        piece("8%", 82, 2075f, 2194f, 2158f, 2275f)
    )
    val realRows = RapidOcrRows.assemble(realLabelPieces)
    val energyRow = realRows.firstOrNull { it.text.startsWith("能量") }
    check("real bottle: energy row keeps label and 119kJ", energyRow?.text?.contains("119kJ") == true, energyRow?.text ?: "missing")
    val proteinRow = realRows.firstOrNull { it.text.startsWith("蛋白质") }
    check("real bottle: protein 0g stays its own row", proteinRow?.text?.startsWith("蛋白质 0g") == true, proteinRow?.text ?: "missing")
    val fatRow = realRows.firstOrNull { it.text.startsWith("脂肪") }
    expect("real bottle: OCR bo normalized to 0g for fat", fatRow?.text?.split(" ")?.getOrNull(1) ?: "", "0g")
    val carbsRow = realRows.firstOrNull { it.text.startsWith("碳水化合物") }
    check("real bottle: carbs 7.0g stays with carbohydrates", carbsRow?.text?.contains("7.0g") == true, carbsRow?.text ?: "missing")
    val realDraft = OcrParser.parse(realRows)
    expect("real bottle parse: serving", realDraft.serving, "100 ml")
    expect("real bottle parse: 119kJ -> kcal", realDraft.kcal, "28.44")
    expect("real bottle parse: protein 0g", realDraft.protein, "0")
    expect("real bottle parse: carbs 7.0g", realDraft.carbs, "7")
    expect("real bottle parse: fat normalized 0g", realDraft.fat, "0")
    check("real bottle parse: protein low confidence flagged", realDraft.proteinConfidence < OcrParser.CONFIDENCE_REVIEW)
    check("real bottle parse: fat low confidence flagged", realDraft.fatConfidence < OcrParser.CONFIDENCE_REVIEW)
    check("real bottle parse: energy confidently found", realDraft.kcalConfidence >= OcrParser.CONFIDENCE_REVIEW)
    check("real bottle parse: carbs confidently found", realDraft.carbsConfidence >= OcrParser.CONFIDENCE_REVIEW)
    check("promotional logo not attached to any nutrient row", realRows.none { it.text.contains("119kJ") && it.text.contains("圆乐") })

    // A small English row assembled from separate anchor/value boxes behaves the same way.
    val englishRows = RapidOcrRows.assemble(
        listOf(
            piece("Nutrition Facts", 96, 20f, 10f, 300f, 50f),
            piece("Protein", 94, 20f, 100f, 140f, 140f),
            piece("8g", 92, 220f, 104f, 280f, 138f)
        )
    )
    expect("English anchor+value row parsed", OcrParser.parse(englishRows).protein, "8")

    // ---- v0.4.0: two-table isolation, explicit names, repairs and review policy ----
    val oneTableLayout = RapidOcrRows.analyze(realLabelPieces)
    expectInt("two-column bottle is still one table", oneTableLayout.tableCount, 1)
    check("two-column bottle is not marked ambiguous", !oneTableLayout.ambiguous)

    val twoTables = listOf(
        piece("能量", 90, 20f, 100f, 100f, 140f),
        piece("100kJ", 92, 180f, 104f, 280f, 140f),
        piece("蛋白质", 90, 20f, 160f, 120f, 200f),
        piece("10g", 92, 180f, 164f, 260f, 200f),
        piece("能量", 91, 500f, 100f, 580f, 140f),
        piece("200kJ", 93, 680f, 104f, 780f, 140f),
        piece("蛋白质", 91, 500f, 160f, 600f, 200f),
        piece("20g", 93, 680f, 164f, 760f, 200f)
    )
    val twoLayout = RapidOcrRows.analyze(twoTables)
    expectInt("two separate energy anchors => tableCount 2", twoLayout.tableCount, 2)
    check("two-table page is ambiguous", twoLayout.ambiguous)
    check("primary lines keep only left table energy", twoLayout.lines.any { it.text.contains("100kJ") } && twoLayout.lines.none { it.text.contains("200kJ") })
    check("raw viewer still includes both tables", twoLayout.allLines.any { it.text.contains("100kJ") } && twoLayout.allLines.any { it.text.contains("200kJ") })
    expect("selected table parses one consistent kcal", OcrParser.parse(twoLayout.lines).kcal, "23.9")

    val explicitNameLines = listOf(
        OcrTextLine("滇二娃", 88),
        OcrTextLine("■食品名称：玫瑰有机红糖配料表：有机红糖（添加量", 72),
        OcrTextLine("能量 1581kJ 19%", 85),
        OcrTextLine("蛋白质 2.4g 4%", 82),
        OcrTextLine("脂肪 0g 0%", 82),
        OcrTextLine("碳水化合物 90.6g 30%", 80)
    )
    val explicitName = OcrParser.parse(explicitNameLines)
    expect("explicit food name is preferred over brand logo", explicitName.name, "玫瑰有机红糖")
    check("explicit name flag is set", explicitName.nameExplicit)
    val explicitUi = OcrResultPolicy.apply(explicitName, false, 0)
    expect("explicit confident name survives UI policy", explicitUi.name, "玫瑰有机红糖")
    val branded = explicitName.copy(name = "滇二娃", nameConfidence = 88, nameExplicit = false)
    expect("heuristic brand-only name is cleared in UI policy", OcrResultPolicy.apply(branded, false, 0).name, "")
    val ambiguousUi = OcrResultPolicy.apply(explicitName, true, 0)
    check("ambiguous tables add notice", OcrNotice.MULTIPLE_TABLES in ambiguousUi.notices)
    check("ambiguous table caps every visible confidence below review", listOf(
        ambiguousUi.nameConfidence, ambiguousUi.servingConfidence, ambiguousUi.kcalConfidence,
        ambiguousUi.proteinConfidence, ambiguousUi.carbsConfidence, ambiguousUi.fatConfidence
    ).filter { it > 0 }.all { it < OcrParser.CONFIDENCE_REVIEW })

    val repairFat = OcrLineRepair.apply(listOf(OcrTextLine("脂肪 4.69 8%", 85)))
    check("unit repair changes 4.69 to 4.6g", repairFat.lines[0].text.contains("4.6g"))
    check("repaired line is capped below review", repairFat.lines[0].confidence < OcrParser.CONFIDENCE_REVIEW)
    val repairedFatDraft = OcrParser.parse(repairFat.lines)
    expect("repaired fat parsed", repairedFatDraft.fat, "4.6")
    expect("repaired fat is flagged", if (repairedFatDraft.fatConfidence < 65) "review" else "confident", "review")
    expect("zero gram 08 repaired", OcrParser.parse(OcrLineRepair.apply(listOf(OcrTextLine("脂肪 08 0%", 82))).lines).fat, "0")
    expect("stray glyph before carb value repaired", OcrParser.parse(OcrLineRepair.apply(listOf(OcrTextLine("碳水化合物 刃57.3克(g) 19%", 83))).lines).carbs, "57.3")
    expect("hand-radical joule repaired", OcrParser.parse(OcrLineRepair.apply(listOf(OcrTextLine("能量 1197手焦（kJ）14%", 80))).lines).kcal, "286.09")
    expect("OkJ repaired as 0kJ", OcrParser.parse(OcrLineRepair.apply(listOf(OcrTextLine("能量 0% OkJ", 82))).lines).kcal, "0")

    val r008Lines = listOf(
        OcrTextLine("能量 2438kJ 29%", 88),
        OcrTextLine("蛋白质 27.3g 47.1g 46% 79% 1", 75),
        OcrTextLine("一饱和脂肪 5.8g 29%", 82),
        OcrTextLine("碳水化合物 8.6g 3%", 80)
    )
    val r008Base = OcrParser.parse(r008Lines)
    check("R008 fat starts missing", r008Base.fat.isEmpty())
    val r008Recovered = OcrValueRecovery.apply(r008Base, r008Lines)
    expect("R008 fat recovered from second gram value", r008Recovered.fat, "47.1")
    check("inferred fat capped below review", r008Recovered.fatConfidence < OcrParser.CONFIDENCE_REVIEW)
    check("inferred fat carries notice", OcrNotice.INFERRED_FROM_ROW in r008Recovered.notices)
    check("inference is skipped on ambiguous multi-table", OcrValueRecovery.apply(r008Base.copy(notices = setOf(OcrNotice.MULTIPLE_TABLES)), r008Lines).fat.isEmpty())
    check("rotated-label gibberish gets no numeric evidence", OcrResultPolicy.numericEvidence(listOf(OcrTextLine("(6)草668",65),OcrTextLine("（6）草0",69),OcrTextLine("%6L",74))) == 0)
    check("rotated-label gibberish triggers rotation retry", OcrResultPolicy.shouldTryRotation(listOf(OcrTextLine("(6)草668",65),OcrTextLine("（6）草0",69),OcrTextLine("%6L",74))))

    // ---- v0.6: sodium (Na) is a separate mg-valued nutrient ----
    val sodiumLabel = OcrParser.parse(
        "每100mL\n能量 119kJ\n钠 24毫克 1%\n蛋白质 0g\n脂肪 0g\n碳水化合物 7.0g"
    )
    expect("sodium: Chinese mg parsed", sodiumLabel.sodiumMg, "24")
    expectInt("sodium: confidence carried", sodiumLabel.sodiumConfidence, 100)
    expect("sodium: English mg parsed", OcrParser.parse("Sodium 160mg 8%").sodiumMg, "160")
    expect("sodium: header unit accepted", OcrParser.parse("钠(mg) 120 6%").sodiumMg, "120")
    expect("sodium: zero normalizes", OcrParser.parse("钠 0毫克 0%").sodiumMg, "0")
    expect("sodium: ㎎ symbol accepted", OcrParser.parse("钠 15㎎ 1%").sodiumMg, "15")
    check("sodium: gram unit rejected", OcrParser.parse("钠 2g 1%").sodiumMg.isEmpty())
    check("sodium: negative rejected", OcrParser.parse("钠 -5mg 1%").sodiumMg.isEmpty())
    val sodiumAmbiguous = OcrResultPolicy.apply(sodiumLabel.copy(sodiumConfidence = 95), true, 0)
    check("sodium: ambiguous table caps sodium confidence", sodiumAmbiguous.sodiumConfidence == 64)
    check("sodium: ambiguous table retains value for review", sodiumAmbiguous.sodiumMg == "24")

    // Real IMG20261225185647: RapidOCR returned all six vertical mineral labels as one
    // 473px-tall box, which used to be mistaken for a duplicate fiber anchor and lose 8mg Na.
    val stackedMinerals = listOf(
        piece("膳食纤维", 88, 555f, 1270f, 794f, 1351f),
        piece("10.0(g)", 79, 930f, 1288f, 1155f, 1380f),
        piece("40%", 87, 1555f, 1291f, 1699f, 1359f),
        piece("钠磷钾镁铁锌", 78, 558f, 1352f, 638f, 1825f),
        piece("8毫克(mg)", 81, 928f, 1379f, 1256f, 1461f),
        piece("0%", 87, 1582f, 1375f, 1698f, 1446f),
        piece("228毫克(mg)", 76, 934f, 1463f, 1320f, 1545f),
        piece("33%", 86, 1549f, 1461f, 1692f, 1529f),
        piece("294毫克(mg)", 80, 936f, 1544f, 1319f, 1625f),
        piece("15%", 82, 1547f, 1544f, 1689f, 1611f),
        piece("106毫克(mg)", 78, 942f, 1628f, 1315f, 1707f),
        piece("35%", 86, 1541f, 1626f, 1684f, 1692f),
        piece("2.8毫克(mg)", 76, 938f, 1708f, 1294f, 1788f),
        piece("19%", 84, 1543f, 1705f, 1681f, 1771f),
        piece("2.25毫克(mg)", 77, 939f, 1789f, 1329f, 1868f),
        piece("20%", 87, 1536f, 1786f, 1677f, 1852f)
    )
    val mineralLayout = RapidOcrRows.analyze(stackedMinerals)
    val sodiumMineralLine = mineralLayout.lines.firstOrNull { it.text.startsWith("钠 ") }
    check("stacked minerals: 钠 split into its own row", sodiumMineralLine != null, mineralLayout.lines.joinToString { it.text })
    check("stacked minerals: sodium owns 8mg not phosphorus 228mg", sodiumMineralLine?.text?.contains("8毫克(mg)") == true && sodiumMineralLine.text.contains("228") == false, sodiumMineralLine?.text ?: "")
    val fiberMineralLine = mineralLayout.lines.firstOrNull { it.text.startsWith("膳食纤维") }
    check("stacked minerals: fiber keeps 10g but not sodium 8mg", fiberMineralLine?.text?.contains("10.0(g)") == true && fiberMineralLine?.text?.contains("8毫克") == false, fiberMineralLine?.text ?: "")
    val mineralDraft = OcrParser.parse(mineralLayout.lines)
    expect("stacked minerals: OCR draft sodium 8mg", mineralDraft.sodiumMg, "8")
    check("stacked minerals: confident sodium is not Review", mineralDraft.sodiumConfidence >= OcrParser.CONFIDENCE_REVIEW)
    expect("stacked minerals: fiber still not sodium", mineralDraft.carbs, "")

    // ---- v0.9.0: conversion helpers — parsed energy form, serving amount and NRV% ----
    expect("convert: zh kJ label keeps printed kJ", zh.energyKj, "1800")
    expect("convert: zh kJ label has no printed kcal", zh.energyKcal, "")
    expect("convert: zh direct kcal label keeps printed kcal", zhDirect.energyKcal, "520")
    expect("convert: zh direct kcal label has no printed kJ", zhDirect.energyKj, "")
    expect("convert: zh direct serving amount", zhDirect.servingAmount, "30")
    check("convert: zh direct serving unit is g", zhDirect.servingUnit == OcrServingUnit.GRAM)
    expect("convert: split serving amount", zhSplit.servingAmount, "30")
    expect("convert: FDA parenthesised serving grams", fda.servingAmount, "55")
    check("convert: FDA serving unit is g", fda.servingUnit == OcrServingUnit.GRAM)
    expect("convert: split English serving ml", splitServing.servingAmount, "240")
    check("convert: split English serving unit is ml", splitServing.servingUnit == OcrServingUnit.MILLILITER)
    expect("convert: long serving parses amount before truncation", longServing.servingAmount, "480")
    check("convert: long serving unit is ml", longServing.servingUnit == OcrServingUnit.MILLILITER)
    expect("convert: per-100 label with separate serving phrase", bothBases.servingAmount, "30")
    expect("convert: per-100 g has no serving amount by itself", zh.servingAmount, "")
    check("convert: per-100 g exposes the basis unit", zh.servingUnit == OcrServingUnit.GRAM)
    expect("convert: per-100 ml has no serving amount by itself", mlLabel.servingAmount, "")
    check("convert: per-100 ml exposes the basis unit", mlLabel.servingUnit == OcrServingUnit.MILLILITER)
    expect("convert: weak serving phrase still yields amount", weakServing.servingAmount, "30")
    expect("convert: no-size serving leaves amount blank", noSizeServing.servingAmount, "")
    check("convert: no-size serving leaves unit unknown", noSizeServing.servingUnit == OcrServingUnit.UNKNOWN)
    expect("convert: weak serving unit is g", weakServing.servingUnit.name, "GRAM")

    val mlWithServing = OcrParser.parse(
        "鲜榨橙汁饮料\n营养成分表\n项目 每100毫升 NRV%\n每份 250毫升\n能量 180千焦 2%\n" +
            "蛋白质 0克\n脂肪 0克\n碳水化合物 10.5克"
    )
    check("convert: per-100 mL basis with serving phrase", mlWithServing.basis == OcrBasis.PER_100_ML)
    expect("convert: per-100 mL serving amount", mlWithServing.servingAmount, "250")
    check("convert: per-100 mL serving unit", mlWithServing.servingUnit == OcrServingUnit.MILLILITER)
    expect("convert: per-100 mL serving description stays 100 ml", mlWithServing.serving, "100 ml")

    val perServingMl = OcrParser.parse("橙汁饮料\n每份 250毫升\n能量 180千焦\n蛋白质 2克")
    check("convert: per-serving mL basis", perServingMl.basis == OcrBasis.PER_SERVING)
    expect("convert: per-serving mL amount", perServingMl.servingAmount, "250")
    check("convert: per-serving mL unit", perServingMl.servingUnit == OcrServingUnit.MILLILITER)

    val splitOneServing = OcrParser.parse("燕麦饼干\n一份\n30克\n能量 100千卡")
    expect("convert: 一份 split serving amount", splitOneServing.servingAmount, "30")
    check("convert: 一份 split serving unit", splitOneServing.servingUnit == OcrServingUnit.GRAM)

    val servingNextLine = OcrParser.parse(
        "Oatmeal\nNutrition Facts\nServing size 1 cup\n(240 ml)\nCalories 230"
    )
    expect("convert: serving ml on the following line", servingNextLine.servingAmount, "240")
    check("convert: following-line serving unit is ml", servingNextLine.servingUnit == OcrServingUnit.MILLILITER)

    val bothUnits = OcrParser.parse(
        "测试饼干\n营养成分表\n项目 每100克 NRV%\n能量 1800千焦 430千卡 21%\n蛋白质 12.5克 21%"
    )
    expect("convert: both energy units keep kcal as canonical", bothUnits.kcal, "430")
    expect("convert: both energy units keep printed kJ", bothUnits.energyKj, "1800")
    expect("convert: both energy units keep printed kcal", bothUnits.energyKcal, "430")
    expectInt("convert: both energy units keep confidence", bothUnits.kcalConfidence, 100)
    expect("convert: both energy units keep energy NRV", bothUnits.energyNrvPercent, "21")
    expect("convert: header-unit kJ prints kJ", headerUnits.energyKj, "1800")
    expect("convert: header-unit kJ has no printed kcal", headerUnits.energyKcal, "")
    expect("convert: header-unit kcal prints kcal", chineseEnergy("能量（kcal）123 6%").energyKcal, "123")
    expect("convert: bare Calories is printed kcal", englishEnergy("Calories 230").energyKcal, "230")
    expect("convert: kJ-only line prints kJ", chineseEnergy("能量 418.4千焦").energyKj, "418.4")
    expect("convert: kJ+kcal line keeps printed kcal", chineseEnergy("能量 2000千焦（480千卡）").energyKcal, "480")
    val fullWidthEnergy = OcrParser.parse(
        "测试饼干\n营养成分表\n项目 每100克 NRV%\n能量 １８００千焦 ２１％\n蛋白质 １２．５克 ２１％"
    )
    expect("convert: full-width kJ prints normalized kJ", fullWidthEnergy.energyKj, "1800")
    expect("convert: full-width NRV normalizes", fullWidthEnergy.energyNrvPercent, "21")

    expect("convert: zh energy NRV", zh.energyNrvPercent, "21")
    expect("convert: zh protein NRV", zh.proteinNrvPercent, "21")
    expect("convert: zh fat NRV", zh.fatNrvPercent, "14")
    expect("convert: zh carbs NRV", zh.carbsNrvPercent, "19")
    expect("convert: zh sodium NRV", zh.sodiumNrvPercent, "10")
    check(
        "convert: FDA % Daily Value is not GB NRV",
        fda.energyNrvPercent.isEmpty() && fda.proteinNrvPercent.isEmpty() &&
            fda.fatNrvPercent.isEmpty() && fda.carbsNrvPercent.isEmpty() &&
            fda.sodiumNrvPercent.isEmpty()
    )
    val headerNoNrv = OcrParser.parse("燕麦饼干\n营养成分表\n项目 每100克\n蛋白质 21%\n钠 10%")
    check(
        "convert: no NRV header -> no NRV captured",
        headerNoNrv.proteinNrvPercent.isEmpty() && headerNoNrv.sodiumNrvPercent.isEmpty()
    )
    check(
        "convert: no NRV header -> no backfill",
        OcrConversions.fillMissingFromNrv(headerNoNrv).filled.isEmpty()
    )
    val nrvOnlyLabel = OcrParser.parse(
        "燕麦饼干\n营养成分表\n项目 每100克 NRV%\n能量 21%\n蛋白质 21%\n脂肪 14%\n碳水化合物 19%\n钠 10%"
    )
    check(
        "NRV: percent-only rows leave all amounts blank",
        nrvOnlyLabel.kcal.isEmpty() && nrvOnlyLabel.protein.isEmpty() && nrvOnlyLabel.carbs.isEmpty() &&
            nrvOnlyLabel.fat.isEmpty() && nrvOnlyLabel.sodiumMg.isEmpty()
    )
    check("NRV: parsing alone never marks the draft backfilled", OcrNotice.NRV_BACKFILLED !in nrvOnlyLabel.notices)
    expect("NRV: printed energy NRV kept for a missing amount", nrvOnlyLabel.energyNrvPercent, "21")
    val ambiguousNrv = OcrParser.parse(
        "测试饼干\n营养成分表\n项目 每100克 NRV%\n蛋白质 20% 30%\n脂肪 5g 8%\n钠 10%"
    )
    check("convert: two percentages on a row are ambiguous", ambiguousNrv.proteinNrvPercent.isEmpty())
    check(
        "convert: ambiguous row is not backfilled",
        OcrConversions.fillMissingFromNrv(ambiguousNrv).filled == setOf(OcrNutrient.SODIUM)
    )
    val sodiumOnlyNrv = OcrParser.parse("测试饼干\n营养成分表\n项目 每100克 NRV%\n钠 10%")
    check(
        "convert: sodium NRV stays on sodium",
        sodiumOnlyNrv.sodiumNrvPercent == "10" && sodiumOnlyNrv.energyNrvPercent.isEmpty() &&
            sodiumOnlyNrv.proteinNrvPercent.isEmpty() && sodiumOnlyNrv.fatNrvPercent.isEmpty() &&
            sodiumOnlyNrv.carbsNrvPercent.isEmpty()
    )
    val sodiumOnlyFill = OcrConversions.fillMissingFromNrv(sodiumOnlyNrv)
    check("convert: sodium-only NRV fills sodium only", sodiumOnlyFill.filled == setOf(OcrNutrient.SODIUM))
    expect("convert: sodium 10% -> 200 mg", sodiumOnlyFill.draft.sodiumMg, "200")
    check(
        "convert: sodium NRV does not touch other fields",
        sodiumOnlyFill.draft.protein.isEmpty() && sodiumOnlyFill.draft.proteinConfidence == 0 &&
            sodiumOnlyFill.draft.fat.isEmpty() && sodiumOnlyFill.draft.carbs.isEmpty() &&
            sodiumOnlyFill.draft.kcal.isEmpty()
    )
    val subRowNrv = OcrParser.parse(
        "测试饼干\n营养成分表\n项目 每100克 NRV%\n饱和脂肪 5%\n膳食纤维 20%\n钠 10%"
    )
    check("convert: saturated fat NRV is not total fat", subRowNrv.fatNrvPercent.isEmpty() && subRowNrv.fat.isEmpty())
    check("convert: fiber NRV is not total carbs", subRowNrv.carbsNrvPercent.isEmpty() && subRowNrv.carbs.isEmpty())
    check(
        "convert: sub-row NRVs never fill fat/carbs",
        OcrConversions.fillMissingFromNrv(subRowNrv).filled == setOf(OcrNutrient.SODIUM)
    )

    // ---- v0.9.0: kJ <-> kcal and per-100 <-> per-serving pure math ----
    expect("convert: 1800 kJ -> 430.21 kcal", OcrConversions.kjToKcal("1800"), "430.21")
    expect("convert: 430.21 kcal -> 1800 kJ", OcrConversions.kcalToKj("430.21"), "1800")
    expect("convert: 1000 kJ -> 239.01 kcal", OcrConversions.kjToKcal("1000"), "239.01")
    expect("convert: 100 kcal -> 418.4 kJ", OcrConversions.kcalToKj("100"), "418.4")
    expect("convert: 4.184 kJ -> 1 kcal", OcrConversions.kjToKcal("4.184"), "1")
    expect("convert: 1 kcal -> 4.18 kJ (HALF_UP)", OcrConversions.kcalToKj("1"), "4.18")
    expect(
        "convert: kJ -> kcal -> kJ round trip keeps 430.21",
        OcrConversions.kjToKcal(OcrConversions.kcalToKj("430.21")),
        "430.21"
    )
    expect("convert: 5000 kcal -> 20920 kJ plain", OcrConversions.kcalToKj("5000"), "20920")
    expect("convert: 20920 kJ -> 5000 kcal", OcrConversions.kjToKcal("20920"), "5000")
    expect("convert: kJ->kcal HALF_UP at half a cent", OcrConversions.kjToKcal("0.06276"), "0.02")
    expect("convert: kcal->kJ HALF_UP at half a cent", OcrConversions.kcalToKj("0.01"), "0.04")
    expect("convert: zero kJ stays 0", OcrConversions.kjToKcal("0"), "0")
    expect("convert: zero kcal stays 0", OcrConversions.kcalToKj("0"), "0")
    expect("convert: blank kJ -> blank", OcrConversions.kjToKcal("  "), "")
    expect("convert: negative kJ -> blank", OcrConversions.kjToKcal("-5"), "")
    expect("convert: invalid kcal -> blank", OcrConversions.kcalToKj("abc"), "")
    expect(
        "convert: convertEnergy kcal->kJ",
        OcrConversions.convertEnergy("1000", OcrEnergyUnit.KCAL, OcrEnergyUnit.KJ) ?: "",
        "4184"
    )
    expect(
        "convert: convertEnergy kJ->kcal",
        OcrConversions.convertEnergy("4184", OcrEnergyUnit.KJ, OcrEnergyUnit.KCAL) ?: "",
        "1000"
    )
    expect(
        "convert: convertEnergy same unit",
        OcrConversions.convertEnergy("1000", OcrEnergyUnit.KJ, OcrEnergyUnit.KJ) ?: "",
        "1000"
    )
    check(
        "convert: convertEnergy rejects invalid",
        OcrConversions.convertEnergy("abc", OcrEnergyUnit.KCAL, OcrEnergyUnit.KJ) == null
    )
    check(
        "convert: convertEnergy rejects blank",
        OcrConversions.convertEnergy("", OcrEnergyUnit.KCAL, OcrEnergyUnit.KJ) == null
    )

    val per100Vals = OcrFormValues(energy = "430.21", protein = "12.5", carbs = "56", fat = "8.2", sodiumMg = "200")
    val per30 = OcrConversions.convertBasis(per100Vals, OcrBasis.PER_100_G, OcrBasis.PER_SERVING, "30")
    check("convert: per-100 -> per-serving returns values", per30 != null)
    if (per30 != null) {
        expect("convert: 30 g energy", per30.energy, "129.06")
        expect("convert: 30 g protein", per30.protein, "3.75")
        expect("convert: 30 g carbs", per30.carbs, "16.8")
        expect("convert: 30 g fat", per30.fat, "2.46")
        expect("convert: 30 g sodium", per30.sodiumMg, "60")
    }
    val roundTrip = OcrConversions.convertBasis(
        OcrFormValues("100", "10", "20", "5", "50"), OcrBasis.PER_100_G, OcrBasis.PER_SERVING, "30"
    )
    val roundTripBack = roundTrip?.let {
        OcrConversions.convertBasis(it, OcrBasis.PER_SERVING, OcrBasis.PER_100_G, "30")
    }
    check(
        "convert: 100 -> 30 -> 100 round trip",
        roundTripBack == OcrFormValues("100", "10", "20", "5", "50"),
        roundTripBack.toString()
    )
    val halfUpServ = OcrConversions.convertBasis(
        OcrFormValues("100", "12.5", "20", "5", "50"), OcrBasis.PER_100_G, OcrBasis.PER_SERVING, "45"
    )
    expect("convert: 45 g energy", halfUpServ?.energy ?: "", "45")
    expect("convert: 45 g protein HALF_UP", halfUpServ?.protein ?: "", "5.63")
    expect("convert: 45 g carbs", halfUpServ?.carbs ?: "", "9")
    expect("convert: 45 g fat", halfUpServ?.fat ?: "", "2.25")
    expect("convert: 45 g sodium", halfUpServ?.sodiumMg ?: "", "22.5")
    val servingTo100 = OcrConversions.convertBasis(
        OcrFormValues("30", "3", "6", "1.5", "15"), OcrBasis.PER_SERVING, OcrBasis.PER_100_G, "30"
    )
    expect("convert: per-serving -> per-100 energy", servingTo100?.energy ?: "", "100")
    expect("convert: per-serving -> per-100 protein", servingTo100?.protein ?: "", "10")
    expect("convert: per-serving -> per-100 sodium", servingTo100?.sodiumMg ?: "", "50")
    val mlVals = OcrConversions.convertBasis(
        OcrFormValues("180", "2", "10.5", "0", ""), OcrBasis.PER_100_ML, OcrBasis.PER_SERVING, "250"
    )
    check("convert: per-100 mL -> 250 mL serving", mlVals != null)
    expect("convert: 250 mL energy", mlVals?.energy ?: "", "450")
    expect("convert: 250 mL protein", mlVals?.protein ?: "", "5")
    expect("convert: 250 mL carbs", mlVals?.carbs ?: "", "26.25")
    expect("convert: blank sodium stays blank after scaling", mlVals?.sodiumMg ?: "x", "")
    val mlBack = mlVals?.let {
        OcrConversions.convertBasis(it, OcrBasis.PER_SERVING, OcrBasis.PER_100_ML, "250")
    }
    expect("convert: 250 mL back to per 100 mL energy", mlBack?.energy ?: "", "180")
    expect("convert: 250 mL back to per 100 mL carbs", mlBack?.carbs ?: "", "10.5")
    check(
        "convert: zero serving amount blocks conversion",
        OcrConversions.convertBasis(per100Vals, OcrBasis.PER_100_G, OcrBasis.PER_SERVING, "0") == null
    )
    check(
        "convert: blank serving amount blocks conversion",
        OcrConversions.convertBasis(per100Vals, OcrBasis.PER_100_G, OcrBasis.PER_SERVING, "") == null
    )
    check(
        "convert: non-numeric serving amount blocks conversion",
        OcrConversions.convertBasis(per100Vals, OcrBasis.PER_100_G, OcrBasis.PER_SERVING, "abc") == null
    )
    check("convert: negative serving amount invalid", !OcrConversions.validServingAmount("-5"))
    check("convert: zero serving amount invalid", !OcrConversions.validServingAmount("0"))
    check("convert: positive serving amount valid", OcrConversions.validServingAmount("30.5"))
    check(
        "convert: unknown basis cannot convert",
        OcrConversions.convertBasis(per100Vals, OcrBasis.UNKNOWN, OcrBasis.PER_SERVING, "30") == null
    )
    check(
        "convert: per100 g -> per100 mL is not a serving conversion",
        OcrConversions.convertBasis(per100Vals, OcrBasis.PER_100_G, OcrBasis.PER_100_ML, "30") == null
    )
    check(
        "convert: invalid nutrient value blocks conversion",
        OcrConversions.convertBasis(
            OcrFormValues("100", "abc", "1", "1", "1"), OcrBasis.PER_100_G, OcrBasis.PER_SERVING, "30"
        ) == null
    )
    check("convert: value scaling HALF_UP", OcrConversions.scale("12.5", "45", "100") == "5.63")
    check("convert: value scaling 1/3", OcrConversions.scale("1", "1", "3") == "0.33")
    check("convert: value scaling 2/3", OcrConversions.scale("2", "1", "3") == "0.67")
    check("convert: zero stays zero when scaled", OcrConversions.scale("0", "30", "100") == "0")
    check("convert: serving description g", OcrConversions.servingDescription("30", OcrServingUnit.GRAM) == "30 g")
    check("convert: serving description ml", OcrConversions.servingDescription("240", OcrServingUnit.MILLILITER) == "240 ml")
    check("convert: serving description normalizes decimals", OcrConversions.servingDescription("30.0", OcrServingUnit.GRAM) == "30 g")
    check("convert: serving description unknown unit blank", OcrConversions.servingDescription("30", OcrServingUnit.UNKNOWN) == "")
    check("convert: serving description zero blank", OcrConversions.servingDescription("0", OcrServingUnit.GRAM) == "")

    // ---- v0.9.0: GB 28050 NRV backfill is explicit, blank-only and always Review ----
    val nrvFilled = OcrConversions.fillMissingFromNrv(nrvOnlyLabel)
    check(
        "NRV: fills exactly the five blank fields with NRV%",
        nrvFilled.filled == setOf(
            OcrNutrient.ENERGY, OcrNutrient.PROTEIN, OcrNutrient.CARBS,
            OcrNutrient.FAT, OcrNutrient.SODIUM
        ),
        nrvFilled.filled.toString()
    )
    check("NRV: changed is true when fields were filled", nrvFilled.changed)
    expect("NRV: 21% energy -> 421.61 kcal", nrvFilled.draft.kcal, "421.61")
    expect("NRV: recovered energy keeps computed kJ", nrvFilled.draft.energyKj, "1764")
    expect("NRV: 21% protein -> 12.6 g", nrvFilled.draft.protein, "12.6")
    expect("NRV: 19% carbs -> 57 g", nrvFilled.draft.carbs, "57")
    expect("NRV: 14% fat -> 8.4 g", nrvFilled.draft.fat, "8.4")
    expect("NRV: 10% sodium -> 200 mg", nrvFilled.draft.sodiumMg, "200")
    check(
        "NRV: every recovered field is flagged Review",
        nrvFilled.draft.kcalConfidence == OcrConversions.REVIEW_CONFIDENCE &&
            nrvFilled.draft.proteinConfidence == OcrConversions.REVIEW_CONFIDENCE &&
            nrvFilled.draft.carbsConfidence == OcrConversions.REVIEW_CONFIDENCE &&
            nrvFilled.draft.fatConfidence == OcrConversions.REVIEW_CONFIDENCE &&
            nrvFilled.draft.sodiumConfidence == OcrConversions.REVIEW_CONFIDENCE
    )
    check("NRV: review confidence is below the review threshold", OcrConversions.REVIEW_CONFIDENCE < OcrParser.CONFIDENCE_REVIEW)
    check("NRV: backfill adds the visible notice marker", OcrNotice.NRV_BACKFILLED in nrvFilled.draft.notices)
    expectInt("NRV: backfilled fields still count as needing review", nrvFilled.draft.needsReviewCount(), 5)
    expectInt("NRV: backfilled fields are all present", nrvFilled.draft.presentCount(), 7)
    check("NRV: existing confident draft is untouched", OcrConversions.fillMissingFromNrv(zh).draft == zh)
    check("NRV: confident draft gets no notice", OcrNotice.NRV_BACKFILLED !in OcrConversions.fillMissingFromNrv(zh).draft.notices)
    check("NRV: confident draft reports no change", !OcrConversions.fillMissingFromNrv(zh).changed)

    val nrvLow = OcrParser.parse(
        listOf(
            OcrTextLine("燕麦饼干"),
            OcrTextLine("营养成分表"),
            OcrTextLine("项目 每100克 NRV%"),
            OcrTextLine("能量 1800千焦 21%"),
            OcrTextLine("蛋白质 12.5克 21%", 40),
            OcrTextLine("脂肪 14%"),
            OcrTextLine("钠 10%", 40)
        )
    )
    val nrvLowFill = OcrConversions.fillMissingFromNrv(nrvLow)
    check(
        "NRV: low-confidence existing protein is not overwritten",
        OcrNutrient.PROTEIN !in nrvLowFill.filled && nrvLowFill.draft.protein == "12.5" &&
            nrvLowFill.draft.proteinConfidence == 40
    )
    check(
        "NRV: only blank fat and sodium are filled in the low-confidence draft",
        nrvLowFill.filled == setOf(OcrNutrient.FAT, OcrNutrient.SODIUM),
        nrvLowFill.filled.toString()
    )
    expect("NRV: low-confidence draft fat filled", nrvLowFill.draft.fat, "8.4")
    expect("NRV: low-confidence draft sodium filled", nrvLowFill.draft.sodiumMg, "200")
    check(
        "NRV: low-confidence draft keeps confident energy",
        nrvLowFill.draft.kcal == "430.21" && nrvLowFill.draft.kcalConfidence == 100 &&
            OcrNutrient.ENERGY !in nrvLowFill.filled
    )
    check(
        "NRV: blank carbs without an NRV% stays blank",
        nrvLowFill.draft.carbs.isEmpty() && nrvLowFill.draft.carbsConfidence == 0 &&
            OcrNutrient.CARBS !in nrvLowFill.filled
    )
    expectInt("NRV: low-confidence draft still needs review for the same fields", nrvLowFill.draft.needsReviewCount(), 4)

    val nrvKj = OcrParser.parse("测试饼干\n营养成分表\n项目 每100克 NRV%\n能量 840千焦 21%")
    expect("NRV: energy NRV captured next to printed kJ", nrvKj.energyNrvPercent, "21")
    val preferKj = OcrConversions.fillMissingFromNrv(nrvKj.copy(kcal = ""))
    expect("NRV: printed kJ wins over NRV-derived energy", preferKj.draft.kcal, "200.76")
    expect("NRV: printed kJ stays the printed value", preferKj.draft.energyKj, "840")
    check(
        "NRV: printed-kJ energy fill is Review",
        OcrNutrient.ENERGY in preferKj.filled && preferKj.draft.kcalConfidence == OcrConversions.REVIEW_CONFIDENCE
    )

    val nrvKcal = OcrParser.parse("测试饼干\n营养成分表\n项目 每100克 NRV%\n能量 840千卡 21%")
    expect("NRV: kcal-only label captures no printed kJ", nrvKcal.energyKj, "")
    expect("NRV: kcal-only label keeps printed kcal", nrvKcal.energyKcal, "840")
    val kcalFallback = OcrConversions.fillMissingFromNrv(nrvKcal.copy(kcal = ""))
    expect("NRV: kcal-only printed energy fills kcal", kcalFallback.draft.kcal, "840")
    expect("NRV: kcal-only printed energy converts to kJ", kcalFallback.draft.energyKj, "3514.56")
    check("NRV: kcal-only energy fill is Review", OcrNutrient.ENERGY in kcalFallback.filled)

    val nrvEnergy17 = OcrConversions.fillMissingFromNrv(
        OcrParser.parse("测试饼干\n营养成分表\n项目 每100克 NRV%\n能量 17%")
    )
    expect("NRV: 17% energy -> 1428 kJ", nrvEnergy17.draft.energyKj, "1428")
    expect("NRV: 17% energy -> 341.3 kcal", nrvEnergy17.draft.kcal, "341.3")

    val nrvEnergyMax = OcrConversions.fillMissingFromNrv(
        OcrParser.parse("测试饼干\n营养成分表\n项目 每100克 NRV%\n能量 100%")
    )
    expect("NRV: 100% energy -> 2007.65 kcal", nrvEnergyMax.draft.kcal, "2007.65")
    check("NRV: 100% energy fills", OcrNutrient.ENERGY in nrvEnergyMax.filled)
    val nrvEnergyOver = OcrConversions.fillMissingFromNrv(
        OcrParser.parse("测试饼干\n营养成分表\n项目 每100克 NRV%\n能量 1000%")
    )
    check(
        "NRV: energy above the 5000 kcal bound is not filled",
        nrvEnergyOver.filled.isEmpty() && nrvEnergyOver.draft.kcal.isEmpty()
    )
    check("NRV: over-bound fill adds no notice", OcrNotice.NRV_BACKFILLED !in nrvEnergyOver.draft.notices)
    val nrvProteinOver = OcrParser.parse(
        "测试饼干\n营养成分表\n项目 每100克 NRV%\n蛋白质 2000%\n钠 10%"
    )
    val proteinOverFill = OcrConversions.fillMissingFromNrv(nrvProteinOver)
    check(
        "NRV: protein above the 1000 g bound is skipped",
        proteinOverFill.filled == setOf(OcrNutrient.SODIUM) && proteinOverFill.draft.protein.isEmpty()
    )
    val nrvSodiumOver = OcrParser.parse("测试饼干\n营养成分表\n项目 每100克 NRV%\n钠 3000%")
    val sodiumOverFill = OcrConversions.fillMissingFromNrv(nrvSodiumOver)
    check(
        "NRV: sodium above the 50000 mg bound is skipped",
        sodiumOverFill.filled.isEmpty() && sodiumOverFill.draft.sodiumMg.isEmpty()
    )
    val nrvFractional = OcrConversions.fillMissingFromNrv(
        OcrParser.parse(
            "测试饼干\n营养成分表\n项目 每100克 NRV%\n蛋白质 7%\n脂肪 0.5%\n碳水化合物 7%\n钠 7%"
        )
    )
    expect("NRV: 7% protein -> 4.2", nrvFractional.draft.protein, "4.2")
    expect("NRV: 0.5% fat -> 0.3", nrvFractional.draft.fat, "0.3")
    expect("NRV: 7% carbs -> 21", nrvFractional.draft.carbs, "21")
    expect("NRV: 7% sodium -> 140", nrvFractional.draft.sodiumMg, "140")
    check(
        "NRV: recovered values stay plain two-decimal text",
        listOf(
            nrvFractional.draft.protein, nrvFractional.draft.fat,
            nrvFractional.draft.carbs, nrvFractional.draft.sodiumMg
        ).all { Regex("""^[0-9]+(?:\.[0-9]{1,2})?$""").matches(it) }
    )

    // ---- summary ----
    println()
    println("ocr parser: $passed passed, $failed failed")
    if (failed > 0) {
        println("OCR PARSER TESTS FAILED")
        exitProcess(1)
    }
    println("OCR PARSER TESTS PASSED")
}

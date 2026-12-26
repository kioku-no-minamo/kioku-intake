package com.kiokunominamo.intake

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * One line of OCR text and its Tesseract confidence (0..100 by convention).
 * [text] is never modified by the parser.
 */
data class OcrTextLine(val text: String, val confidence: Int = 100)

/** The reference basis printed on the label. */
enum class OcrBasis { PER_100_G, PER_100_ML, PER_SERVING, UNKNOWN }

/** The unit of a serving amount (or of the label's per-100 basis when no serving is printed). */
enum class OcrServingUnit { GRAM, MILLILITER, UNKNOWN }

/**
 * Conservative, editable draft produced from a nutrition-label OCR pass.
 *
 * Every value is a normalized, unsigned decimal string (or blank when the parser could not
 * establish it). A nonblank value can still have a low confidence: the UI should prefill it
 * and let [needsReviewCount] drive the "found X, Y need review" message.
 */
data class OcrDraft(
    val name: String,
    val serving: String,
    val kcal: String,
    val protein: String,
    val carbs: String,
    val fat: String,
    val nameConfidence: Int,
    val servingConfidence: Int,
    val kcalConfidence: Int,
    val proteinConfidence: Int,
    val carbsConfidence: Int,
    val fatConfidence: Int,
    val basis: OcrBasis = OcrBasis.UNKNOWN,
    val notices: Set<OcrNotice> = emptySet(),
    /** True only when the text followed an explicit product/food-name field label. */
    val nameExplicit: Boolean = false,
    /** Sodium in milligrams per label basis, normalized decimal text; blank when absent. */
    val sodiumMg: String = "",
    val sodiumConfidence: Int = 0,
    /** Printed kJ energy per label basis, normalized decimal text; blank when the label has no kJ. */
    val energyKj: String = "",
    /** Printed kcal energy per label basis, normalized decimal text; blank when the label has no kcal. */
    val energyKcal: String = "",
    /** Numeric grams/millilitres of one serving when the label states it; blank otherwise. */
    val servingAmount: String = "",
    /**
     * Unit of [servingAmount]. For a per-100 label without a serving phrase this is the basis
     * unit (grams for PER_100_G, millilitres for PER_100_ML); otherwise UNKNOWN when no clear
     * g/ml serving amount was recognized.
     */
    val servingUnit: OcrServingUnit = OcrServingUnit.UNKNOWN,
    /**
     * GB 28050 NRV% recognized on that nutrient's own row. These stay blank unless the label
     * shows an NRV column/header, and only a single unambiguous percentage on the row is kept.
     * The parser never converts an NRV% into an amount; [OcrConversions.fillMissingFromNrv]
     * does that only when the user asks, and only for blank fields.
     */
    val energyNrvPercent: String = "",
    val proteinNrvPercent: String = "",
    val carbsNrvPercent: String = "",
    val fatNrvPercent: String = "",
    val sodiumNrvPercent: String = ""
) {
    /** Number of nonblank fields among the seven editable fields (name, serving, kcal, protein, carbs, fat, sodium). */
    fun presentCount(): Int =
        listOf(name, serving, kcal, protein, carbs, fat, sodiumMg).count { it.isNotBlank() }

    /**
     * Number of the seven fields that are blank OR whose source-line confidence is below
     * [threshold]. A blank field always needs review, regardless of its zero confidence.
     */
    fun needsReviewCount(threshold: Int = OcrParser.CONFIDENCE_REVIEW): Int {
        val fields = listOf(
            name to nameConfidence,
            serving to servingConfidence,
            kcal to kcalConfidence,
            protein to proteinConfidence,
            carbs to carbsConfidence,
            fat to fatConfidence,
            sodiumMg to sodiumConfidence
        )
        return fields.count { (value, confidence) -> value.isBlank() || confidence < threshold }
    }
}

/**
 * Pure-Kotlin parser that turns Tesseract lines from a nutrition label into an [OcrDraft].
 *
 * Design rules (deliberately conservative):
 *  - Only the first successfully parsed value for a field is used. Nothing is borrowed from a
 *    different nutrient, row, or line.
 *  - The value always comes from the same line as its keyword; every field carries that line's
 *    confidence. Missing fields have confidence 0.
 *  - Energy from an explicit kJ / 千焦 value is converted with kJ / 4.184 and rounded to two
 *    decimal places (HALF_UP), then trailing zeros are removed, so the result fits the
 *    two-decimal custom-food validator. Explicit kcal / 千卡 / 大卡 values are used as printed,
 *    and win over kJ when both appear on the energy line.
 *  - "Calories"/"Calorie" is accepted without a trailing unit because that is the printed
 *    US-label convention for kcal. "Energy"/"能量"/"热量" require an explicit kJ or kcal unit;
 *    without one the field stays blank.
 *  - Macro values require an attached g/grams/克/公克 unit (or an unambiguous gram unit in a
 *    gap such as "蛋白质(g) 12.5 21%"). mg/毫克/µg/oz and other units are rejected.
 *  - A macro keyword only reads up to the next nutrient keyword, so a value from another
 *    nutrient on a merged line is never assigned to a field that has no amount of its own.
 *  - A product name is only claimed when the OCR text contains some nutrition-label evidence
 *    (heading, basis/serving phrase, or a nutrient row). A table-free block of text yields an
 *    all-blank draft rather than a confident guess.
 *  - Lines longer than MAX_LINE_LENGTH characters are ignored, and numerically implausible
 *    tokens are rejected, so garbage or very long input cannot crash or hang the parser.
 */
object OcrParser {
    /**
     * Tesseract line confidence below which a present field is still prefilled but flagged for
     * review. 65 is deliberately on the strict side of Tesseract's usual ~70 accept mark: a line
     * at 65 counts as confident, anything lower (or blank) needs a human check. The UI may pass
     * its own threshold to [OcrDraft.needsReviewCount].
     */
    const val CONFIDENCE_REVIEW = 65

    private const val SERVING_MAX = 30
    private const val NAME_MIN = 2
    private const val NAME_MAX = 60
    private const val MAX_LINE_LENGTH = 4_000
    private const val MAX_NUMBER_LENGTH = 32

    /**
     * Units recognised immediately after a number. Non-gram mass/volume units are listed too so
     * they are explicitly rejected instead of being mistaken for a bare number (e.g. with a
     * gram column header). Anything captured here but not classified as kcal/kJ/gram is OTHER.
     */
    private const val UNIT_ALT =
        "kilocalories?|kcal|calories?|kilojoules?|kj|千焦耳|千焦|千卡|大卡|卡路里|grams?|gms|gm|" +
            "milligrams?|micrograms?|kilograms?|milliliters?|millilitres?|centiliters?|deciliters?|" +
            "liters?|litres?|ounces?|pounds?|mcg|mg|μg|µg|ug|ng|kg|ml|cl|dl|lbs|lb|oz|g|公克|克|" +
            "毫克|微克|千克|公斤|毫升|升|盎司|磅|㎎|mgs|l"
    private const val NUM_BODY =
        "(?:\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?|\\.\\d+)"
    private const val GAP_PUNCT = "[:：=＝+\\-—–~～•·*＊,，、.。;；/]"

    private val LINE_BREAK_REGEX = Regex("\\r\\n|\\r|\\n|\\u0085|\\u2028|\\u2029")
    private val NUMBER_REGEX = Regex("[+-]$NUM_BODY|(?<![A-Za-z0-9])$NUM_BODY")
    private val UNIT_TOKEN_REGEX = Regex("^(?:$UNIT_ALT)(?![a-z])")
    private val GAP_REGEX = Regex(
        "^\\s*$GAP_PUNCT*\\s*" +
            "(?:(?:含量|content|value|amount)\\s*[:：=＝+\\-—–~～]*\\s*)?" +
            "(?:(?:约为?|大约|约|是|about|approximately|approx\\.?)\\s*)?" +
            "(?:[(（\\[【]\\s*($UNIT_ALT)\\s*[)）\\]】]|($UNIT_ALT)(?=\\s|$GAP_PUNCT|$))?" +
            "\\s*$GAP_PUNCT*\\s*$"
    )

    private val ENERGY_KEYWORD_REGEX =
        Regex("(?<![a-z])(?:energy|calories?)(?![a-z])|热量|熱量|能量")
    private val PROTEIN_KEYWORD_REGEX =
        Regex("(?<![a-z])proteins?(?![a-z])|蛋白质|蛋白質|蛋白")
    private val FAT_KEYWORD_REGEX =
        Regex("(?<![a-z])(?:total\\s*)?fats?(?![a-z])|脂肪")
    private val CARBS_KEYWORD_REGEX =
        Regex("(?<![a-z])(?:total\\s*)?(?:carbohydrates?|carbs?)(?![a-z])|碳水化合物|碳水")
    private val SODIUM_KEYWORD_REGEX =
        Regex("(?<![a-z])sodium(?![a-z])|钠|鈉")

    /**
     * Anything that starts a new nutrient/sub-row. Used only to bound the amount searched after
     * a keyword on a merged OCR line. English word boundaries keep "fat" from matching "fatty".
     */
    private val BOUNDARY_REGEX = Regex(
        "(?<![a-z])(?:total\\s*)?(?:carbohydrates?|carbs?|fats?|sugars?)(?![a-z])" +
            "|(?<![a-z])(?:energy|calories?|kilocalories?|proteins?|saturated|saturates|polyunsaturated|" +
            "monounsaturated|unsaturated|trans|added|dietary|fiber|fibre|cholesterol|sodium|salt|potassium|" +
            "calcium|iron|vitamins?|minerals?|fatty)(?![a-z])" +
            "|热量|熱量|能量|碳水化合物|碳水|蛋白质|蛋白質|蛋白|脂肪|饱和|飽和|反式|多不饱和|多不飽和|" +
            "单不饱和|單不飽和|不饱和|不飽和|膳食纤维|膳食纖維|纤维|纖維|糖醇|糖|胆固醇|膽固醇|" +
            "维生素|維生素|矿物质|礦物質|钠|鈉|钙|鈣|铁|鐵|钾|鉀"
    )

    private val PER_100_G_REGEX =
        Regex("每(?:100|一百)(?:公克|克|grams?|g)|per100(?:grams?|gm|gms|g)")
    private val PER_100_ML_REGEX =
        Regex("每(?:100|一百)(?:milliliters?|millilitres?|毫升|ml)|per100(?:milliliters?|millilitres?|ml)")
    private val PER_SERVING_REGEX =
        Regex("每(?:一|1)?份|per(?:serving|serve)|servingsize|eachserving|everyserving")
    private val WEAK_SERVING_REGEX = Regex("份量")
    /**
     * A serving-size phrase that may carry a g/ml quantity: "每份 30克", "一份 30克",
     * "Serving size 2/3 cup (55g)", "1 serving (30 g)". Used only to recover the serving
     * amount for conversions; it does not change the parsed basis.
     */
    private val SERVING_MARK_REGEX = Regex(
        "每\\s*(?:一|1)?\\s*份|一\\s*份|1\\s*份|份\\s*量|" +
            "(?<![a-z])(?:serving\\s*size|(?:per|each|1|one)\\s*serv(?:ing|e)|servings?)(?![a-z])"
    )

    private val SIZE_WORD_REGEX = Regex(
        "(?<![a-z])(?:cups?|tbsp\\.?|tsp|tablespoons?|teaspoons?|pieces?|slices?|packets?|packs?|bars?|" +
            "bottles?|cans?|grams?|g|kg|ml|l|oz|ounces?|pounds?|lbs?)(?![a-z])"
    )
    private val SIZE_WORD_CN_REGEX =
        Regex("[一二两三四五六七八九十半]+(?:份|包|袋|瓶|盒|杯|片|块|粒|个|只|条|根|颗|勺)")

    private val TABLE_HEADING_TERMS = listOf(
        "营养成分表", "營養成分表", "营养成份表", "營養成份表", "营养成分", "營養成分",
        "营养成份", "營養成份", "营养标示", "營養標示", "营养标签", "營養標籤", "营养资料",
        "營養資料", "营养素参考值", "營養素參考值", "成分表", "成份表",
        "nutritionfacts", "nutritioninformation", "nutritionalinformation", "nutritionpanel",
        "nutritionlabel", "supplementfacts", "supplementinfo",
        "项目", "項目", "nrv"
    )

    private const val NAME_NOISE =
        "-–—~～*•·●○★☆■□▲△▼▽◆◇※#=+_<>«»\"'“”‘’。，、；：！？!?.,;:…|¦"

    private val CHINESE_METADATA_PREFIXES = listOf(
        "配料", "原料", "净含量", "净重", "规格", "产品名称", "品名", "生产日期", "保质期",
        "贮存条件", "储存条件", "贮存方法", "储存方法", "保存方法", "食用方法", "冲调方法",
        "注意事项", "温馨提示", "致敏原", "过敏原", "致敏物质", "制造商", "生产商", "生产厂家",
        "生产企业", "委托方", "受委托方", "出品", "经销商", "代理商", "地址", "电话", "邮编",
        "网址", "产地", "执行标准", "产品标准", "食品生产许可证", "许可证编号", "客服",
        "服务热线", "全国服务热线", "条形码", "条码"
    )

    private val ENGLISH_METADATA_REGEX = Regex(
        "^(?:ingredients?|contains|net\\s*wt\\.?|net\\s*weight|manufactured|distributed|packed\\s+by|" +
            "produced\\s+by|best\\s+before|best\\s+by|use\\s+by|expires?|expiry|expiration|storage|" +
            "store\\s+in|store\\s+at|refrigerat\\w*|keep\\s+refrigerated|www\\.|https?://|tel|phone|" +
            "questions?|customer\\s+service|customer\\s+care|serving\\s+suggestion)(?![a-z])"
    )

    private val EXPLICIT_NAME_REGEX = Regex(
        "食品名[称秤修祢祢]?|产品品名|产品名称|食品品名|产品名|(?i:product\\s*name|food\\s*name)"
    )
    private val NAME_STOP_REGEX = Regex(
        "产品类型|配料表?|食品生产许可|生产许可证|产品标准|执行标准|净含量|净重|规格|保质期|" +
            "贮存条件|储存条件|贮藏条件|贮存方法|储存方法|保存方法|保质期|生产日期|食用方法|" +
            "产地|委托方|受托方|生产商|生产厂家|生产者|经销商|代理商|致敏|过敏原|温馨提示|" +
            "服务热线|联系方式|地址|电话|邮编|网址|[●■•◆★|│]"
    )

    /** Words that can make up a pure quantity / serving-size line such as "100 g" or "1 cup (240 ml)". */
    private val QUANTITY_WORDS = listOf(
        "tablespoons", "tablespoon", "teaspoons", "teaspoon", "tablespoons", "milliliters",
        "millilitres", "milliliter", "millilitre", "kilograms", "kilogram", "milligrams",
        "milligram", "micrograms", "microgram", "containers", "container", "servings", "serving",
        "packets", "packet", "bottles", "bottle", "ounces", "ounce", "pounds", "pound", "pieces",
        "piece", "slices", "slice", "sticks", "stick", "sachets", "sachet", "portions", "portion",
        "calories", "calorie", "grams", "gram", "cups", "cup", "bars", "bar", "packs", "pack",
        "cans", "can", "tbsp", "tbsps", "teaspoon", "tsp", "tsps", "boxes", "box", "jars", "jar",
        "bags", "bag", "rolls", "roll", "units", "unit", "each", "kcal", "kj", "gms", "gm",
        "kg", "mg", "mcg", "ug", "ml", "oz", "lb", "lbs", "fl", "cal", "x", "g", "l",
        "汤匙", "茶匙", "毫升", "千克", "公斤", "公克", "毫克", "微克", "千焦", "千卡", "大卡",
        "盎司", "克", "升", "份", "包", "袋", "瓶", "盒", "杯", "粒", "片", "块", "只", "个",
        "条", "罐", "听", "支", "串", "张", "勺", "碗", "盘", "根", "颗", "枚", "卷", "对",
        "双", "磅"
    ).sortedByDescending { it.length }

    private enum class UnitKind { KCAL, KJ, GRAM, ML, MG, OTHER }

    private enum class MacroField { PROTEIN, CARBS, FAT }

    private class ParsedLine(
        val display: String,
        val work: String,
        val compact: String,
        val confidence: Int
    )

    private data class GapInfo(val headerUnit: UnitKind?)

    private data class EnergyCandidate(val kind: UnitKind, val value: String)

    private data class EnergyRead(
        val kcal: String?,
        val energyKcal: String?,
        val energyKj: String?,
        val nrvPercent: String?
    )

    private data class MacroRead(val value: String?, val nrvPercent: String?)

    private data class SodiumRead(val value: String?, val nrvPercent: String?)

    /**
     * Parse plain OCR text: split on CR/LF, ignore blank lines, and give every line confidence
     * 100. Form feeds and other control whitespace are handled as in-line whitespace.
     */
    fun parse(text: String): OcrDraft =
        parse(text.split(LINE_BREAK_REGEX).map { OcrTextLine(it, 100) })

    /**
     * Parse OCR lines with their confidences. Blank/artifact-only lines are ignored. The input
     * list and [OcrTextLine] objects are not modified.
     */
    fun parse(lines: List<OcrTextLine>): OcrDraft {
        val parsed = ArrayList<ParsedLine>(lines.size)
        for (raw in lines) {
            val display = normalizeDisplay(raw.text) ?: continue
            if (display.length > MAX_LINE_LENGTH) continue
            val work = buildWork(display.lowercase())
            parsed.add(ParsedLine(display, work, work.replace(" ", ""), raw.confidence))
        }
        if (parsed.isEmpty()) return emptyDraft()

        val firstTable = parsed.indexOfFirst { isTableSignal(it) }
        val hasLabelEvidence = firstTable >= 0
        val tableStart = if (hasLabelEvidence) firstTable else parsed.size

        var name = ""
        var nameConfidence = 0
        var nameExplicit = false
        if (hasLabelEvidence) {
            val explicit = explicitName(parsed)
            if (explicit != null) {
                name = explicit.first
                nameConfidence = explicit.second
                nameExplicit = true
            } else {
                for (i in 0 until tableStart) {
                    val candidate = nameCandidate(parsed[i]) ?: continue
                    name = candidate
                    nameConfidence = parsed[i].confidence
                    break
                }
            }
        }

        // Explicit per-100 g/ml basis wins over per-serving markers; the first matching line wins.
        var basis = OcrBasis.UNKNOWN
        var basisIndex = -1
        for (i in parsed.indices) {
            val found = firstPer100(parsed[i].compact)
            if (found != null) {
                basis = found
                basisIndex = i
                break
            }
        }
        if (basis == OcrBasis.UNKNOWN) {
            for (i in parsed.indices) {
                if (PER_SERVING_REGEX.containsMatchIn(parsed[i].compact)) {
                    basis = OcrBasis.PER_SERVING
                    basisIndex = i
                    break
                }
            }
        }

        var serving = ""
        var servingConfidence = 0
        when (basis) {
            OcrBasis.PER_100_G -> {
                serving = "100 g"
                servingConfidence = parsed[basisIndex].confidence
            }
            OcrBasis.PER_100_ML -> {
                serving = "100 ml"
                servingConfidence = parsed[basisIndex].confidence
            }
            OcrBasis.PER_SERVING -> {
                val phrase = servingPhrase(parsed, basisIndex)
                if (phrase.isNotEmpty()) {
                    serving = phrase
                    servingConfidence = parsed[basisIndex].confidence
                }
            }
            OcrBasis.UNKNOWN -> {
                val idx = parsed.indexOfFirst { hasWeakServingMarker(it.compact) }
                if (idx >= 0) {
                    val phrase = servingPhrase(parsed, idx)
                    if (phrase.isNotEmpty()) {
                        serving = phrase
                        servingConfidence = parsed[idx].confidence
                    }
                }
            }
        }

        // A separate serving phrase can exist even on a per-100 label ("每份 30克"); the number
        // is needed to switch the editable values between per 100 and per serving.
        var servingAmount = ""
        var servingUnit = when (basis) {
            OcrBasis.PER_100_G -> OcrServingUnit.GRAM
            OcrBasis.PER_100_ML -> OcrServingUnit.MILLILITER
            else -> OcrServingUnit.UNKNOWN
        }
        val servingQuantity = findServingQuantity(parsed)
        if (servingQuantity != null) {
            servingAmount = servingQuantity.first
            servingUnit = servingQuantity.second
        }
        // Percentages are only treated as GB 28050 NRV% when the label shows an NRV column.
        // Otherwise a "% Daily Value" (different reference values) must never be back-filled.
        val captureNrv = hasNrvColumn(parsed)

        var kcal = ""
        var kcalConfidence = 0
        var protein = ""
        var proteinConfidence = 0
        var carbs = ""
        var carbsConfidence = 0
        var fat = ""
        var fatConfidence = 0
        var sodiumMg = ""
        var sodiumConfidence = 0
        var energyKj = ""
        var energyKcal = ""
        var energyNrvPercent = ""
        var proteinNrvPercent = ""
        var carbsNrvPercent = ""
        var fatNrvPercent = ""
        var sodiumNrvPercent = ""

        for (line in parsed) {
            if (kcal.isEmpty() || energyNrvPercent.isEmpty()) {
                val read = extractEnergy(line.work, captureNrv)
                if (read != null) {
                    if (kcal.isEmpty() && read.kcal != null) {
                        kcal = read.kcal
                        kcalConfidence = line.confidence
                        energyKj = read.energyKj ?: ""
                        energyKcal = read.energyKcal ?: ""
                    }
                    if (energyNrvPercent.isEmpty() && read.nrvPercent != null) {
                        energyNrvPercent = read.nrvPercent
                    }
                }
            }
            if (protein.isEmpty() || proteinNrvPercent.isEmpty()) {
                val read = extractMacro(line.work, MacroField.PROTEIN, captureNrv)
                if (read != null) {
                    if (protein.isEmpty() && read.value != null) {
                        protein = read.value
                        proteinConfidence = line.confidence
                    }
                    if (proteinNrvPercent.isEmpty() && read.nrvPercent != null) {
                        proteinNrvPercent = read.nrvPercent
                    }
                }
            }
            if (carbs.isEmpty() || carbsNrvPercent.isEmpty()) {
                val read = extractMacro(line.work, MacroField.CARBS, captureNrv)
                if (read != null) {
                    if (carbs.isEmpty() && read.value != null) {
                        carbs = read.value
                        carbsConfidence = line.confidence
                    }
                    if (carbsNrvPercent.isEmpty() && read.nrvPercent != null) {
                        carbsNrvPercent = read.nrvPercent
                    }
                }
            }
            if (fat.isEmpty() || fatNrvPercent.isEmpty()) {
                val read = extractMacro(line.work, MacroField.FAT, captureNrv)
                if (read != null) {
                    if (fat.isEmpty() && read.value != null) {
                        fat = read.value
                        fatConfidence = line.confidence
                    }
                    if (fatNrvPercent.isEmpty() && read.nrvPercent != null) {
                        fatNrvPercent = read.nrvPercent
                    }
                }
            }
            if (sodiumMg.isEmpty() || sodiumNrvPercent.isEmpty()) {
                val read = extractSodium(line.work, captureNrv)
                if (read != null) {
                    if (sodiumMg.isEmpty() && read.value != null) {
                        sodiumMg = read.value
                        sodiumConfidence = line.confidence
                    }
                    if (sodiumNrvPercent.isEmpty() && read.nrvPercent != null) {
                        sodiumNrvPercent = read.nrvPercent
                    }
                }
            }
        }

        return OcrDraft(
            name = name,
            serving = serving,
            kcal = kcal,
            protein = protein,
            carbs = carbs,
            fat = fat,
            nameConfidence = nameConfidence,
            servingConfidence = servingConfidence,
            kcalConfidence = kcalConfidence,
            proteinConfidence = proteinConfidence,
            carbsConfidence = carbsConfidence,
            fatConfidence = fatConfidence,
            basis = basis,
            nameExplicit = nameExplicit,
            sodiumMg = sodiumMg,
            sodiumConfidence = sodiumConfidence,
            energyKj = energyKj,
            energyKcal = energyKcal,
            servingAmount = servingAmount,
            servingUnit = servingUnit,
            energyNrvPercent = energyNrvPercent,
            proteinNrvPercent = proteinNrvPercent,
            carbsNrvPercent = carbsNrvPercent,
            fatNrvPercent = fatNrvPercent,
            sodiumNrvPercent = sodiumNrvPercent
        )
    }

    private fun emptyDraft(): OcrDraft =
        OcrDraft("", "", "", "", "", "", 0, 0, 0, 0, 0, 0, OcrBasis.UNKNOWN)

    // ---- normalization -------------------------------------------------------------------

    /**
     * Collapse whitespace and strip harmless pipe artifacts from both ends. Case and wording are
     * kept; full-width ASCII variants are folded to ASCII. Returns null for an effectively blank
     * line. The caller's raw [OcrTextLine.text] is untouched.
     */
    private fun normalizeDisplay(raw: String): String? {
        if (raw.isEmpty()) return null
        val out = StringBuilder(raw.length)
        var pendingSpace = false
        for (ch in raw) {
            val c = foldChar(ch) ?: continue
            if (c == ' ') {
                if (out.isNotEmpty()) pendingSpace = true
                continue
            }
            if (pendingSpace) {
                out.append(' ')
                pendingSpace = false
            }
            out.append(c)
        }
        var s = out.toString().trim()
        while (s.isNotEmpty() && isPipeArtifact(s[0])) s = s.substring(1).trimStart()
        while (s.isNotEmpty() && isPipeArtifact(s[s.length - 1])) s = s.substring(0, s.length - 1).trimEnd()
        return s.ifEmpty { null }
    }

    private fun foldChar(c: Char): Char? {
        val code = c.code
        if (code in 0xFF01..0xFF5E) return (code - 0xFEE0).toChar()
        return when {
            c == '\u3000' || c == '\u00A0' || c == '\u2007' || c == '\u202F' -> ' '
            c.isWhitespace() -> ' '
            c == '\uFEFF' || c == '\u200B' || c == '\u200C' || c == '\u200D' || c == '\u2060' ||
                c == '\u00AD' || c == '\u200E' || c == '\u200F' -> null
            c == '\u2212' || c == '\u2010' || c == '\u2011' -> '-'
            c.isISOControl() -> null
            else -> c
        }
    }

    private fun isPipeArtifact(c: Char): Boolean =
        c == '|' || c == '¦' || c == '│' || c == '┃'

    private fun isCjk(c: Char): Boolean =
        c in '\u2E80'..'\u9FFF' || c in '\uF900'..'\uFAFF' ||
            c in '\uFE30'..'\uFE4F' || c in '\uAC00'..'\uD7AF'

    /**
     * Lower-case working copy: whitespace next to a CJK character is removed so spaced Chinese
     * OCR ("蛋 白 质") still matches, while ASCII words keep their boundaries ("fat" never
     * matches inside "fatty"). Spaces between ASCII words/numbers are preserved.
     */
    private fun buildWork(lower: String): String {
        val out = StringBuilder(lower.length)
        for (i in lower.indices) {
            val c = lower[i]
            if (c != ' ') {
                out.append(c)
                continue
            }
            val prev = if (out.isNotEmpty()) out[out.length - 1] else null
            var j = i + 1
            while (j < lower.length && lower[j] == ' ') j++
            val next = if (j < lower.length) lower[j] else null
            if (prev != null && next != null && !isCjk(prev) && !isCjk(next)) out.append(' ')
        }
        // Common Tesseract confusion on clean nutrition tables: 千 is read as 干 in units.
        // Normalize only inside the matching work copy, never in the raw OCR display.
        return out.toString().replace("干焦", "千焦").replace("干卡", "千卡")
    }

    // ---- table / name classification ------------------------------------------------------

    private fun hasTableHeading(compact: String): Boolean {
        for (term in TABLE_HEADING_TERMS) if (compact.contains(term)) return true
        return false
    }

    private fun firstPer100(compact: String): OcrBasis? {
        val g = PER_100_G_REGEX.find(compact)
        val ml = PER_100_ML_REGEX.find(compact)
        return when {
            g == null && ml == null -> null
            ml == null -> OcrBasis.PER_100_G
            g == null -> OcrBasis.PER_100_ML
            g.range.first <= ml.range.first -> OcrBasis.PER_100_G
            else -> OcrBasis.PER_100_ML
        }
    }

    private fun hasPer100Marker(compact: String): Boolean = firstPer100(compact) != null

    private fun hasWeakServingMarker(compact: String): Boolean =
        WEAK_SERVING_REGEX.containsMatchIn(compact)

    private fun isTableSignal(line: ParsedLine): Boolean =
        hasTableHeading(line.compact) || hasPer100Marker(line.compact) ||
            PER_SERVING_REGEX.containsMatchIn(line.compact) || hasWeakServingMarker(line.compact) ||
            looksLikeNutrientRow(line.work)

    /** True when a nutrient keyword is followed by a plausible gap and then a number (unit optional). */
    private fun looksLikeNutrientRow(work: String): Boolean {
        for (match in BOUNDARY_REGEX.findAll(work)) {
            val end = match.range.last + 1
            val number = NUMBER_REGEX.find(work, end) ?: continue
            if (parseGap(work.substring(end, number.range.first)) != null) return true
        }
        return false
    }

    private fun nameCandidate(line: ParsedLine): String? {
        if (isTableSignal(line)) return null
        if (ENERGY_KEYWORD_REGEX.containsMatchIn(line.work)) return null
        if (isMetadataLine(line)) return null
        if (isQuantityOnly(line)) return null
        val candidate = trimNameNoise(line.display)
        if (candidate.length < NAME_MIN || candidate.length > NAME_MAX) return null
        if (candidate.none { it.isLetter() }) return null
        return candidate
    }

    /**
     * Prefer an explicitly labelled product name ("食品名称", "产品品名", …). Labels often
     * put this on the same OCR line as ingredients/product type, so stop at the next field.
     * v0.3.0 took the first non-metadata title; that selected brand logos, directions and even
     * ingredient continuations as high-confidence names.
     */
    private fun explicitName(lines: List<ParsedLine>): Pair<String, Int>? {
        for (line in lines) {
            val marker = EXPLICIT_NAME_REGEX.find(line.display) ?: continue
            val tail = line.display.substring(marker.range.last + 1)
            var start = 0
            while (start < tail.length && !tail[start].isLetterOrDigit()) start++
            if (start >= tail.length) continue
            val rest = tail.substring(start)
            val stop = NAME_STOP_REGEX.find(rest)?.range?.first ?: rest.length
            val candidate = trimNameNoise(rest.substring(0, stop))
            if (candidate.length !in NAME_MIN..NAME_MAX) continue
            if (candidate.none { it.isLetter() }) continue
            if (isMetadataLine(ParsedLine(candidate, buildWork(candidate.lowercase()), buildWork(candidate.lowercase()).replace(" ", ""), line.confidence))) continue
            return candidate to line.confidence
        }
        return null
    }

    private fun trimNameNoise(text: String): String {
        var start = 0
        var end = text.length
        while (start < end && isNameNoise(text[start])) start++
        while (end > start && isNameNoise(text[end - 1])) end--
        return text.substring(start, end).trim()
    }

    private fun isNameNoise(c: Char): Boolean = c.isWhitespace() || NAME_NOISE.indexOf(c) >= 0

    /** True when every letter/CJK character on the line belongs to a number+unit serving phrase. */
    private fun isQuantityOnly(line: ParsedLine): Boolean {
        var letters = line.compact.filter { it.isLetter() }
        if (letters.isEmpty()) return true
        var changed = true
        while (changed) {
            changed = false
            for (token in QUANTITY_WORDS) {
                if (letters.contains(token)) {
                    letters = letters.replace(token, "")
                    changed = true
                }
            }
        }
        return letters.isEmpty()
    }

    private fun isMetadataLine(line: ParsedLine): Boolean {
        for (prefix in CHINESE_METADATA_PREFIXES) {
            if (line.compact.startsWith(prefix)) return true
        }
        if (ENGLISH_METADATA_REGEX.containsMatchIn(line.work)) return true
        if (line.work.contains("有限公司") || line.work.contains("有限责任公司") ||
            line.work.contains("股份有限公司")
        ) return true
        if (line.work.contains("www.") || line.work.contains("http://") || line.work.contains("https://")) return true
        return false
    }

    // ---- serving --------------------------------------------------------------------------

    private fun servingPhrase(lines: List<ParsedLine>, index: Int): String {
        val cleaned = servingPhraseRaw(lines, index)
        if (cleaned.isEmpty()) return ""
        return if (cleaned.length > SERVING_MAX) cleaned.substring(0, SERVING_MAX).trimEnd() else cleaned
    }

    /**
     * Untruncated serving phrase. Joins the next line when the first line has no size info, or
     * when a serving marker still lacks a gram/millilitre quantity and the next line carries one
     * (e.g. "一份" followed by "30克", or "Serving size" followed by "(240 ml)").
     */
    private fun servingPhraseRaw(lines: List<ParsedLine>, index: Int): String {
        if (index !in lines.indices) return ""
        val first = lines[index]
        var phrase = first.display
        if (index + 1 < lines.size && canContinueServing(lines[index + 1]) &&
            (!hasSizeInfo(first) ||
                (servingQuantityFromPhrase(phrase) == null && hasGmlQuantity(lines[index + 1].display)))
        ) {
            phrase = phrase + " " + lines[index + 1].display
        }
        return phrase.trim()
    }

    /**
     * First clear gram/millilitre quantity that follows a serving marker ("每份", "份量",
     * "Serving size", "1 serving", ...). A cup/piece count alone is not enough; an explicit
     * gram or millilitre amount, including a parenthesised one such as "(55g)", is required.
     */
    private fun findServingQuantity(lines: List<ParsedLine>): Pair<String, OcrServingUnit>? {
        for (i in lines.indices) {
            val phrase = servingPhraseRaw(lines, i)
            if (phrase.isEmpty()) continue
            val quantity = servingQuantityFromPhrase(phrase) ?: continue
            return quantity
        }
        return null
    }

    private fun servingQuantityFromPhrase(phrase: String): Pair<String, OcrServingUnit>? {
        val lower = phrase.lowercase()
        for (marker in SERVING_MARK_REGEX.findAll(lower)) {
            for (number in NUMBER_REGEX.findAll(lower, marker.range.last + 1)) {
                val raw = number.value
                if (raw.startsWith("-") || raw.length > MAX_NUMBER_LENGTH) continue
                val unit = unitAfter(lower, number.range.last + 1, lower.length) ?: continue
                val kind = when (unit) {
                    UnitKind.GRAM -> OcrServingUnit.GRAM
                    UnitKind.ML -> OcrServingUnit.MILLILITER
                    else -> continue
                }
                val value = normalizeUnsignedDecimal(raw) ?: continue
                return value to kind
            }
        }
        return null
    }

    private fun hasGmlQuantity(phrase: String): Boolean {
        val lower = phrase.lowercase()
        for (number in NUMBER_REGEX.findAll(lower)) {
            val raw = number.value
            if (raw.startsWith("-") || raw.length > MAX_NUMBER_LENGTH) continue
            val unit = unitAfter(lower, number.range.last + 1, lower.length) ?: continue
            if (unit == UnitKind.GRAM || unit == UnitKind.ML) return true
        }
        return false
    }

    /**
     * True when the label shows an NRV column/header. English "Nutrition Facts" labels print
     * % Daily Value against different reference intakes, so their percentages are never used as
     * GB 28050 NRV% values (and never back-calculated).
     */
    private fun hasNrvColumn(lines: List<ParsedLine>): Boolean =
        lines.any { line ->
            val compact = line.compact
            compact.contains("nrv") || compact.contains("营养素参考值") ||
                compact.contains("營養素參考值")
        }

    private fun canContinueServing(line: ParsedLine): Boolean {
        if (looksLikeNutrientRow(line.work)) return false
        if (hasTableHeading(line.compact)) return false
        if (hasPer100Marker(line.compact)) return false
        if (isMetadataLine(line)) return false
        return hasSizeInfo(line)
    }

    private fun hasSizeInfo(line: ParsedLine): Boolean {
        if (line.display.any { it.isDigit() }) return true
        if (SIZE_WORD_REGEX.containsMatchIn(line.work)) return true
        if (SIZE_WORD_CN_REGEX.containsMatchIn(line.display)) return true
        return false
    }

    // ---- numeric / unit helpers -----------------------------------------------------------

    private fun parseGap(gap: String): GapInfo? {
        val m = GAP_REGEX.matchEntire(gap) ?: return null
        val bracket = m.groups[1]?.value
        val bare = m.groups[2]?.value
        val unit = bracket ?: bare
        return GapInfo(if (unit == null) null else classifyUnit(unit))
    }

    private fun classifyUnit(unit: String): UnitKind? = when {
        unit == "kcal" || unit == "calorie" || unit == "calories" || unit.startsWith("kilocalorie") ||
            unit == "千卡" || unit == "大卡" || unit == "卡路里" -> UnitKind.KCAL
        unit == "kj" || unit.startsWith("kilojoule") || unit == "千焦" || unit == "千焦耳" -> UnitKind.KJ
        unit == "g" || unit == "gm" || unit == "gms" || unit == "gram" || unit == "grams" ||
            unit == "克" || unit == "公克" -> UnitKind.GRAM
        unit == "ml" || unit.startsWith("milliliter") || unit.startsWith("millilitre") ||
            unit == "毫升" -> UnitKind.ML
        unit == "mg" || unit == "mgs" || unit == "毫克" || unit == "㎎" -> UnitKind.MG
        unit.isEmpty() -> null
        else -> UnitKind.OTHER
    }

    /**
     * Unit immediately after a number (optionally separated by whitespace or wrapped in one
     * opening bracket). Returns null when there is no unit at all; a recognised non-gram unit
     * (mg, oz, ml, ...) is returned as OTHER so callers can reject it explicitly.
     */
    private fun unitAfter(text: String, from: Int, limit: Int = text.length): UnitKind? {
        var i = from
        while (i < limit && text[i].isWhitespace()) i++
        if (i >= limit) return null
        val c = text[i]
        if (c == '(' || c == '[' || c == '（' || c == '【') {
            var j = i + 1
            while (j < limit && text[j].isWhitespace()) j++
            return unitAtStart(text, j, limit)
        }
        return unitAtStart(text, i, limit)
    }

    private fun unitAtStart(text: String, at: Int, limit: Int): UnitKind? {
        if (at >= limit) return null
        val slice = text.substring(at, limit)
        val match = UNIT_TOKEN_REGEX.find(slice) ?: return null
        return classifyUnit(match.value)
    }

    private fun nextNonSpace(text: String, from: Int, limit: Int): Char? {
        var i = from
        while (i < limit && text[i].isWhitespace()) i++
        return if (i < limit) text[i] else null
    }

    private fun nextBoundary(work: String, from: Int): Int =
        BOUNDARY_REGEX.find(work, from)?.range?.first ?: work.length

    /** Remove sign (must not be '-'), thousands commas and redundant zeros. Null for malformed input. */
    private fun normalizeUnsignedDecimal(raw: String): String? {
        var t = raw
        if (t.startsWith("+")) t = t.substring(1)
        if (t.isEmpty() || t.startsWith("-")) return null
        t = t.replace(",", "")
        if (t.startsWith(".")) t = "0$t"
        val dot = t.indexOf('.')
        var integer = if (dot >= 0) t.substring(0, dot) else t
        var fraction = if (dot >= 0) t.substring(dot + 1) else ""
        if (integer.isEmpty() || integer.any { it !in '0'..'9' }) return null
        if (fraction.any { it !in '0'..'9' }) return null
        integer = integer.trimStart('0')
        if (integer.isEmpty()) integer = "0"
        fraction = fraction.trimEnd('0')
        return if (fraction.isEmpty()) integer else "$integer.$fraction"
    }

    /** Convert a normalized kJ decimal string to kcal, rounded HALF_UP to two decimals. */
    private fun kjToKcal(kilojoules: String): String? {
        return try {
            val kcal = BigDecimal(kilojoules).divide(BigDecimal("4.184"), 2, RoundingMode.HALF_UP)
            if (kcal.compareTo(BigDecimal.ZERO) == 0) "0" else kcal.stripTrailingZeros().toPlainString()
        } catch (e: Exception) {
            null
        }
    }

    // ---- per-field extraction -------------------------------------------------------------

    /**
     * The one unambiguous percentage on this nutrient's bounded row, or null when the row has
     * no percentage or more than one. A percentage must directly follow its number; because
     * [from]..[to] is only this nutrient's segment (ending at the next nutrient keyword), an
     * unrelated percentage from another row can never be attached here.
     */
    private fun singleNrvPercent(work: String, from: Int, to: Int): String? {
        var found: String? = null
        for (number in NUMBER_REGEX.findAll(work, from)) {
            if (number.range.first >= to) break
            if (number.range.last >= to) break
            val raw = number.value
            if (raw.startsWith("-") || raw.length > MAX_NUMBER_LENGTH) continue
            val end = number.range.last + 1
            if (nextNonSpace(work, end, to) != '%') continue
            val value = normalizeUnsignedDecimal(raw) ?: continue
            if (found != null) return null
            found = value
        }
        return found
    }

    private fun extractMacro(work: String, field: MacroField, captureNrv: Boolean): MacroRead? {
        val keywords = when (field) {
            MacroField.PROTEIN -> PROTEIN_KEYWORD_REGEX
            MacroField.CARBS -> CARBS_KEYWORD_REGEX
            MacroField.FAT -> FAT_KEYWORD_REGEX
        }
        var nrvCandidate: String? = null
        for (match in keywords.findAll(work)) {
            val start = match.range.first
            val end = match.range.last + 1
            val matched = match.value
            if (field == MacroField.FAT && isDisqualifiedFat(work, start, matched)) continue
            if (field == MacroField.PROTEIN && isProteinClaimOrIngredient(work, start, matched)) continue
            val segmentEnd = nextBoundary(work, end)
            val nrv = if (captureNrv) singleNrvPercent(work, end, segmentEnd) else null
            for (number in NUMBER_REGEX.findAll(work, end)) {
                if (number.range.first >= segmentEnd) break
                val raw = number.value
                if (raw.startsWith("-")) return null
                if (raw.length > MAX_NUMBER_LENGTH) return null
                val gap = parseGap(work.substring(end, number.range.first)) ?: continue
                val numberEnd = number.range.last + 1
                val unit = unitAfter(work, numberEnd, segmentEnd)
                val value: String? = when {
                    unit == UnitKind.GRAM -> normalizeUnsignedDecimal(raw)
                    unit != null -> null
                    nextNonSpace(work, numberEnd, segmentEnd) == '%' -> null
                    gap.headerUnit == UnitKind.GRAM -> normalizeUnsignedDecimal(raw)
                    else -> null
                }
                if (value != null) return MacroRead(value, nrv ?: nrvCandidate)
            }
            if (nrvCandidate == null && nrv != null) nrvCandidate = nrv
        }
        return nrvCandidate?.let { MacroRead(null, it) }
    }

    /** "Saturated fat", "trans fat", "多不饱和脂肪" etc. are sub-rows, not the total fat row. */
    private fun isDisqualifiedFat(work: String, start: Int, matched: String): Boolean {
        if (matched.contains("脂肪")) {
            val prefix = work.substring(0, start)
            return prefix.endsWith("饱和") || prefix.endsWith("反式")
        }
        val prefix = work.substring(0, start).trimEnd { !it.isLetter() }
        return prefix.endsWith("saturated") || prefix.endsWith("trans") || prefix.endsWith("saturates")
    }

    /**
     * The bare "蛋白" alias is only accepted when it is not part of a claim/ingredient word such
     * as 高蛋白/乳清蛋白. "蛋白质" is always handled by the full keyword.
     */
    private fun isProteinClaimOrIngredient(work: String, start: Int, matched: String): Boolean {
        if (matched != "蛋白") return false
        val prefix = work.substring(0, start)
        val blocked = listOf(
            "高", "低", "含", "植物", "乳清", "大豆", "胶原", "水解", "动物", "优质", "复合",
            "分离", "浓缩", "添加", "麦谷", "谷朊"
        )
        for (word in blocked) if (prefix.endsWith(word)) return true
        return false
    }

    private fun extractEnergy(work: String, captureNrv: Boolean): EnergyRead? {
        var nrvCandidate: String? = null
        for (match in ENERGY_KEYWORD_REGEX.findAll(work)) {
            val end = match.range.last + 1
            val segmentEnd = nextBoundary(work, end)
            val first = NUMBER_REGEX.find(work, end) ?: continue
            if (first.range.first >= segmentEnd) continue
            val gap = parseGap(work.substring(end, first.range.first)) ?: continue
            val calorieWord = match.value == "calorie" || match.value == "calories"
            val nrv = if (captureNrv) singleNrvPercent(work, end, segmentEnd) else null
            val result = energyFromSegment(work, first.range.first, segmentEnd, gap.headerUnit, calorieWord)
            if (result != null) return result.copy(nrvPercent = nrv ?: nrvCandidate)
            if (nrvCandidate == null && nrv != null) nrvCandidate = nrv
        }
        return nrvCandidate?.let { EnergyRead(null, null, null, it) }
    }

    /** Sodium is printed in mg (never grams), so it is parsed separately from the macros. */
    private fun extractSodium(work: String, captureNrv: Boolean): SodiumRead? {
        var nrvCandidate: String? = null
        for (match in SODIUM_KEYWORD_REGEX.findAll(work)) {
            val end = match.range.last + 1
            val segmentEnd = nextBoundary(work, end)
            val nrv = if (captureNrv) singleNrvPercent(work, end, segmentEnd) else null
            for (number in NUMBER_REGEX.findAll(work, end)) {
                if (number.range.first >= segmentEnd) break
                val raw = number.value
                if (raw.startsWith("-") || raw.length > MAX_NUMBER_LENGTH) continue
                val gap = parseGap(work.substring(end, number.range.first)) ?: continue
                val numberEnd = number.range.last + 1
                val unit = unitAfter(work, numberEnd, segmentEnd)
                if (unit == UnitKind.MG ||
                    (unit == null && gap.headerUnit == UnitKind.MG &&
                        nextNonSpace(work, numberEnd, segmentEnd) != '%')
                ) {
                    val value = normalizeUnsignedDecimal(raw) ?: continue
                    return SodiumRead(value, nrv ?: nrvCandidate)
                }
            }
            if (nrvCandidate == null && nrv != null) nrvCandidate = nrv
        }
        return nrvCandidate?.let { SodiumRead(null, it) }
    }

    /**
     * Read the energy amount(s) between an energy keyword and the next nutrient boundary.
     * Explicit kcal wins over explicit kJ; otherwise the first kJ is converted. If and only if
     * the keyword is the US "Calories" word (which itself denotes kcal), a bare first number is
     * accepted as kcal. The header unit covers formats like "能量（kJ）1800 21%".
     */
    private fun energyFromSegment(
        work: String,
        from: Int,
        to: Int,
        headerUnit: UnitKind?,
        calorieWord: Boolean
    ): EnergyRead? {
        val segment = work.substring(from, to)
        val candidates = ArrayList<EnergyCandidate>()
        var firstValue: String? = null
        var firstUnit: UnitKind? = null
        var firstNext: Char? = null
        var index = 0
        for (match in NUMBER_REGEX.findAll(segment)) {
            val raw = match.value
            val tokenEnd = match.range.last + 1
            val unit = unitAfter(segment, tokenEnd, segment.length)
            val next = nextNonSpace(segment, tokenEnd, segment.length)
            val positive = !raw.startsWith("-")
            val value =
                if (positive && raw.length <= MAX_NUMBER_LENGTH) normalizeUnsignedDecimal(raw) else null
            if (index == 0) {
                firstValue = value
                firstUnit = unit
                firstNext = next
            }
            index++
            if (value == null) continue
            if (unit == UnitKind.KCAL || unit == UnitKind.KJ) {
                candidates.add(EnergyCandidate(unit, value))
            } else if (unit == null && (headerUnit == UnitKind.KCAL || headerUnit == UnitKind.KJ) &&
                next != '%'
            ) {
                candidates.add(EnergyCandidate(headerUnit, value))
            }
        }

        var printedKcal: String? = null
        var printedKj: String? = null
        for (candidate in candidates) {
            if (candidate.kind == UnitKind.KCAL && printedKcal == null) printedKcal = candidate.value
            if (candidate.kind == UnitKind.KJ && printedKj == null) printedKj = candidate.value
        }
        var canonicalKcal: String? = printedKcal
        if (canonicalKcal == null && printedKj != null) canonicalKcal = kjToKcal(printedKj)
        if (calorieWord && headerUnit == null && firstValue != null && firstUnit == null &&
            firstNext != '%'
        ) {
            canonicalKcal = firstValue
            printedKcal = firstValue
        }
        if (canonicalKcal == null) return null
        return EnergyRead(canonicalKcal, printedKcal, printedKj, null)
    }
}

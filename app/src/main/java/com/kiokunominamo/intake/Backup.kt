package com.kiokunominamo.intake

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.Locale

/** Full local-data snapshot used by the permission-free JSON backup and SAF import. */
data class BackupPayload(
    val schemaVersion: Int = 1,
    val exportedAt: String = "",
    val appVersion: String = "",
    val plan: DailyPlan = DailyPlan.DEFAULT,
    val foods: List<Food> = emptyList(),
    val barcodes: List<FoodBarcode> = emptyList(),
    val units: List<FoodUnit> = emptyList(),
    val entries: List<IntakeEntry> = emptyList(),
    val templates: List<MealTemplate> = emptyList(),
    val bodyLogs: List<BodyLog> = emptyList()
)

internal sealed class BackupDecodeResult {
    data class Success(val payload: BackupPayload) : BackupDecodeResult()
    data object Failure : BackupDecodeResult()
}

/**
 * Pure-Kotlin JSON/CSV codec for Kioku Intake backups.
 *
 * JSON is the restorable format: foods (including archived ones), barcodes, common units,
 * entries snapshots and the daily plan. CSV is a read-only analysis export combining one
 * daily-summary row and one total-nutrients row per intake.
 */
internal object BackupCodec {
    const val SCHEMA_VERSION = 1

    // ------------------------------------------------------------------ JSON encode

    fun encodeJson(payload: BackupPayload): String {
        val sb = StringBuilder()
        sb.append("{\"schema_version\":").append(SCHEMA_VERSION)
        sb.append(",\"exported_at\":").append(q(payload.exportedAt))
        sb.append(",\"app_version\":").append(q(payload.appVersion))
        sb.append(",\"plan\":").append(
            "{\"kcal\":${payload.plan.kcal}," +
                "\"protein_g\":${num(payload.plan.proteinG)}," +
                "\"carbs_g\":${num(payload.plan.carbsG)}," +
                "\"fat_g\":${num(payload.plan.fatG)}," +
                "\"sodium_limit_mg\":${payload.plan.sodiumLimitMg?.let(::num) ?: "null"}}"
        )
        sb.append(",\"foods\":[")
        payload.foods.forEachIndexed { i, f ->
            if (i > 0) sb.append(',')
            sb.append("{\"id\":${f.id},\"built_in_key\":${f.builtInKey?.let(::q) ?: "null"},")
            sb.append("\"name\":${q(f.name)},\"serving\":${q(f.serving)},")
            sb.append("\"kcal\":${num(f.unit.kcal)},\"protein_g\":${num(f.unit.proteinG)},")
            sb.append("\"carbs_g\":${num(f.unit.carbsG)},\"fat_g\":${num(f.unit.fatG)},")
            sb.append("\"sodium_mg\":${num(f.unit.sodiumMg)},\"archived\":${f.archived}}")
        }
        sb.append("],\"barcodes\":[")
        payload.barcodes.forEachIndexed { i, b ->
            if (i > 0) sb.append(',')
            sb.append("{\"id\":${b.id},\"food_id\":${b.foodId},\"code\":${q(b.code)},")
            sb.append("\"format\":${q(b.format)},\"created_at\":${b.createdAt}}")
        }
        sb.append("],\"food_units\":[")
        payload.units.forEachIndexed { i, u ->
            if (i > 0) sb.append(',')
            sb.append("{\"id\":${u.id},\"food_id\":${u.foodId},\"label\":${q(u.label)},")
            sb.append("\"amount\":${num(u.amount)},\"unit\":${q(u.unit)},\"sort_order\":${u.sortOrder}}")
        }
        sb.append("],\"entries\":[")
        payload.entries.forEachIndexed { i, e ->
            if (i > 0) sb.append(',')
            sb.append("{\"id\":${e.id},\"epoch_day\":${e.epochDay},\"meal\":${q(e.meal.key)},")
            sb.append("\"food_id\":${e.foodId ?: "null"},\"food_key\":${e.foodKey?.let(::q) ?: "null"},")
            sb.append("\"food_name\":${q(e.foodName)},\"serving\":${q(e.serving)},")
            sb.append("\"quantity\":${num(e.quantity)},\"unit_kcal\":${num(e.unit.kcal)},")
            sb.append("\"unit_protein\":${num(e.unit.proteinG)},\"unit_carbs\":${num(e.unit.carbsG)},")
            sb.append("\"unit_fat\":${num(e.unit.fatG)},\"unit_sodium\":${num(e.unit.sodiumMg)},")
            sb.append("\"created_at\":${e.createdAt},\"note\":${q(e.note)},")
            sb.append("\"eaten_minute\":${e.eatenMinute ?: "null"},\"estimated\":${e.estimated},\"sodium_known\":${e.sodiumKnown}}")
        }
        sb.append("],\"templates\":[")
        payload.templates.forEachIndexed { i, tp ->
            if (i > 0) sb.append(',')
            sb.append("{\"id\":${tp.id},\"name\":${q(tp.name)},\"created_at\":${tp.createdAt},\"updated_at\":${tp.updatedAt},\"items\":[")
            tp.items.forEachIndexed { j, item ->
                if (j > 0) sb.append(',')
                sb.append("{\"id\":${item.id},\"food_id\":${item.foodId},\"quantity\":${num(item.quantity)},\"sort_order\":${item.sortOrder}}")
            }
            sb.append("]}")
        }
        sb.append("],\"body_logs\":[")
        payload.bodyLogs.forEachIndexed { i, log ->
            if (i > 0) sb.append(',')
            sb.append("{\"epoch_day\":${log.epochDay},\"weight_kg\":${log.weightKg?.let(::num) ?: "null"},\"water_ml\":${log.waterMl?.let(::num) ?: "null"}}")
        }
        sb.append("]}")
        return sb.toString()
    }

    // ------------------------------------------------------------------ JSON decode

    fun decodeJson(raw: String): BackupDecodeResult = try {
        BackupDecodeResult.Success(parsePayload(raw))
    } catch (e: Exception) {
        BackupDecodeResult.Failure
    }

    private class BadBackup : Exception()
    private fun bad(): Nothing = throw BadBackup()

    private fun obj(v: AiJson?): Map<String, AiJson> =
        (v as? AiJson.Obj)?.fields ?: bad()

    private fun arr(v: AiJson?): List<AiJson> = (v as? AiJson.Arr)?.items ?: bad()

    private fun optArr(v: AiJson?): List<AiJson> = when (v) {
        null, is AiJson.Null -> emptyList()
        else -> arr(v)
    }

    private fun str(v: AiJson?): String = (v as? AiJson.Str)?.value ?: bad()

    private fun optStr(v: AiJson?): String? = when (v) {
        null, is AiJson.Null -> null
        is AiJson.Str -> v.value
        else -> bad()
    }

    private fun num(v: AiJson?): Double {
        val raw = when (v) {
            is AiJson.Num -> v.raw
            is AiJson.Str -> v.value
            else -> bad()
        }
        return raw.toDoubleOrNull()?.takeIf { it.isFinite() } ?: bad()
    }

    private fun optNum(v: AiJson?): Double? = when (v) {
        null, is AiJson.Null -> null
        else -> num(v)
    }

    private fun long(v: AiJson?): Long {
        val d = num(v)
        val l = d.toLong()
        if (d != l.toDouble()) bad()
        return l
    }

    private fun optLong(v: AiJson?): Long? = if (v == null || v is AiJson.Null) null else long(v)

    private fun bool(v: AiJson?, default: Boolean = false): Boolean = when (v) {
        null, is AiJson.Null -> default
        is AiJson.Bool -> v.value
        else -> bad()
    }

    private fun parsePayload(raw: String): BackupPayload {
        val root = obj(parseStrictJson(raw) ?: bad())
        if (long(root["schema_version"]) != SCHEMA_VERSION.toLong()) bad()
        val planObj = obj(root["plan"])
        val sodium = optNum(planObj["sodium_limit_mg"])?.also {
            if (it < IntakeRules.PLAN_SODIUM_MIN || it > IntakeRules.PLAN_SODIUM_MAX) bad()
        }
        val plan = DailyPlan(
            kcal = long(planObj["kcal"]).toInt(),
            proteinG = num(planObj["protein_g"]),
            carbsG = num(planObj["carbs_g"]),
            fatG = num(planObj["fat_g"]),
            sodiumLimitMg = sodium
        )
        if (plan.kcal !in IntakeRules.PLAN_KCAL_MIN..IntakeRules.PLAN_KCAL_MAX) bad()
        if (plan.proteinG !in IntakeRules.PLAN_MACRO_MIN..IntakeRules.PLAN_MACRO_MAX ||
            plan.carbsG !in IntakeRules.PLAN_MACRO_MIN..IntakeRules.PLAN_MACRO_MAX ||
            plan.fatG !in IntakeRules.PLAN_MACRO_MIN..IntakeRules.PLAN_MACRO_MAX
        ) bad()

        val foods = arr(root["foods"]).map { rawFood ->
            val f = obj(rawFood)
            val food = Food(
                id = long(f["id"]).also { if (it <= 0) bad() },
                builtInKey = optStr(f["built_in_key"])?.takeIf { it.isNotBlank() },
                name = str(f["name"]).trim(),
                serving = str(f["serving"]).trim(),
                unit = Nutrition(
                    kcal = num(f["kcal"]),
                    proteinG = num(f["protein_g"]),
                    carbsG = num(f["carbs_g"]),
                    fatG = num(f["fat_g"]),
                    sodiumMg = num(f["sodium_mg"])
                ),
                archived = bool(f["archived"])
            )
            if (food.name.isEmpty() || food.name.length > IntakeRules.FOOD_NAME_MAX ||
                food.serving.isEmpty() || food.serving.length > IntakeRules.FOOD_SERVING_MAX ||
                food.unit.kcal !in IntakeRules.FOOD_KCAL_MIN..IntakeRules.FOOD_KCAL_MAX ||
                food.unit.proteinG !in IntakeRules.FOOD_MACRO_MIN..IntakeRules.FOOD_MACRO_MAX ||
                food.unit.carbsG !in IntakeRules.FOOD_MACRO_MIN..IntakeRules.FOOD_MACRO_MAX ||
                food.unit.fatG !in IntakeRules.FOOD_MACRO_MIN..IntakeRules.FOOD_MACRO_MAX ||
                food.unit.sodiumMg !in IntakeRules.FOOD_SODIUM_MIN..IntakeRules.FOOD_SODIUM_MAX
            ) bad()
            food
        }
        val foodIds = foods.map { it.id }.toSet()
        val barcodes = arr(root["barcodes"]).map { rawBarcode ->
            val b = obj(rawBarcode)
            val code = str(b["code"]).trim()
            val foodId = long(b["food_id"])
            if (code.isEmpty() || code.length > 64 || foodId !in foodIds) bad()
            FoodBarcode(
                id = long(b["id"]).also { if (it <= 0) bad() },
                foodId = foodId,
                code = code,
                format = optStr(b["format"]).orEmpty(),
                createdAt = long(b["created_at"])
            )
        }
        val units = arr(root["food_units"]).map { rawUnit ->
            val u = obj(rawUnit)
            val unit = str(u["unit"])
            val amount = num(u["amount"])
            val label = str(u["label"]).trim()
            val foodId = long(u["food_id"])
            if (label.isEmpty() || label.length > IntakeRules.FOOD_UNIT_LABEL_MAX ||
                amount !in IntakeRules.FOOD_UNIT_AMOUNT_MIN..IntakeRules.FOOD_UNIT_AMOUNT_MAX ||
                (unit != "g" && unit != "ml") || foodId !in foodIds
            ) bad()
            FoodUnit(
                id = long(u["id"]).also { if (it <= 0) bad() },
                foodId = foodId,
                label = label,
                amount = amount,
                unit = unit,
                sortOrder = long(u["sort_order"]).toInt()
            )
        }
        val entries = arr(root["entries"]).map { rawEntry ->
            val e = obj(rawEntry)
            val meal = Meal.fromKey(str(e["meal"])) ?: bad()
            val quantity = num(e["quantity"])
            if (quantity < IntakeRules.QUANTITY_MIN || quantity > IntakeRules.QUANTITY_MAX) bad()
            IntakeEntry(
                id = long(e["id"]).also { if (it < 0) bad() },
                epochDay = long(e["epoch_day"]),
                meal = meal,
                foodId = optLong(e["food_id"]),
                foodKey = optStr(e["food_key"])?.takeIf { it.isNotBlank() },
                foodName = str(e["food_name"]).trim().also {
                    if (it.isEmpty() || it.length > IntakeRules.FOOD_NAME_MAX) bad()
                },
                serving = str(e["serving"]).trim().also {
                    if (it.isEmpty() || it.length > IntakeRules.FOOD_SERVING_MAX) bad()
                },
                quantity = quantity,
                unit = Nutrition(
                    kcal = num(e["unit_kcal"]),
                    proteinG = num(e["unit_protein"]),
                    carbsG = num(e["unit_carbs"]),
                    fatG = num(e["unit_fat"]),
                    sodiumMg = num(e["unit_sodium"])
                ).also { n ->
                    if (n.kcal !in 0.0..IntakeRules.FOOD_KCAL_MAX ||
                        n.proteinG !in 0.0..IntakeRules.FOOD_MACRO_MAX ||
                        n.carbsG !in 0.0..IntakeRules.FOOD_MACRO_MAX ||
                        n.fatG !in 0.0..IntakeRules.FOOD_MACRO_MAX ||
                        n.sodiumMg !in 0.0..IntakeRules.FOOD_SODIUM_MAX
                    ) bad()
                },
                createdAt = long(e["created_at"]),
                note = optStr(e["note"])?.trim().orEmpty().also {
                    if (it.length > IntakeRules.NOTE_MAX_CHARS) bad()
                },
                eatenMinute = optLong(e["eaten_minute"])?.let { v ->
                    if (v < 0 || v > 23 * 60 + 59) bad()
                    v.toInt()
                },
                estimated = bool(e["estimated"], false),
                sodiumKnown = bool(e["sodium_known"], true)
            )
        }
        val templates = optArr(root["templates"]).map { rawTemplate ->
            val t = obj(rawTemplate)
            val id = long(t["id"]).also { if (it <= 0) bad() }
            val name = str(t["name"]).trim()
            if (name.isEmpty() || name.length > IntakeRules.TEMPLATE_NAME_MAX) bad()
            val items = arr(t["items"]).mapIndexed { index, rawItem ->
                val ri = obj(rawItem)
                val foodId = long(ri["food_id"])
                val quantity = num(ri["quantity"])
                if (foodId !in foodIds || quantity < IntakeRules.QUANTITY_MIN ||
                    quantity > IntakeRules.QUANTITY_MAX
                ) bad()
                MealTemplateItem(
                    id = long(ri["id"]).also { v -> if (v < 0) bad() },
                    templateId = id,
                    foodId = foodId,
                    quantity = quantity,
                    sortOrder = optLong(ri["sort_order"])?.toInt() ?: index
                )
            }
            if (items.isEmpty()) bad()
            MealTemplate(
                id = id,
                name = name,
                items = items,
                createdAt = long(t["created_at"]),
                updatedAt = long(t["updated_at"])
            )
        }
        val bodyLogs = optArr(root["body_logs"]).map { rawLog ->
            val l = obj(rawLog)
            val weight = optNum(l["weight_kg"])?.also {
                if (it < IntakeRules.BODY_WEIGHT_MIN || it > IntakeRules.BODY_WEIGHT_MAX) bad()
            }
            val water = optNum(l["water_ml"])?.also {
                if (it < IntakeRules.BODY_WATER_MIN || it > IntakeRules.BODY_WATER_MAX) bad()
            }
            BodyLog(epochDay = long(l["epoch_day"]), weightKg = weight, waterMl = water)
        }
        return BackupPayload(
            schemaVersion = SCHEMA_VERSION,
            exportedAt = optStr(root["exported_at"]).orEmpty(),
            appVersion = optStr(root["app_version"]).orEmpty(),
            plan = plan,
            foods = foods,
            barcodes = barcodes,
            units = units,
            entries = entries,
            templates = templates,
            bodyLogs = bodyLogs
        )
    }

    // ------------------------------------------------------------------ CSV analysis export

    /**
     * One tidy CSV table with a `record_type` column: `daily` summary rows plus `entry` rows
     * carrying consumed totals. UTF-8 BOM and CRLF make direct spreadsheet opening predictable.
     */
    fun encodeCsv(entries: List<IntakeEntry>): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append("record_type,date,meal,food,serving,quantity,kcal,protein_g,carbs_g,fat_g,sodium_mg,created_at,entries,eaten_time,note,estimated,sodium_known\r\n")
        val sorted = entries.sortedWith(
            compareBy<IntakeEntry> { it.epochDay }.thenBy { it.createdAt }.thenBy { it.id }
        )
        for ((day, rows) in sorted.groupBy { it.epochDay }.toSortedMap()) {
            val date = LocalDate.ofEpochDay(day).toString()
            val total = IntakeMath.summarize(rows)
            sb.append(
                csvRow(
                    listOf(
                        "daily", date, "", "", "", "",
                        num(total.kcal), num(total.proteinG), num(total.carbsG),
                        num(total.fatG), num(total.sodiumMg), "", rows.size.toString(),
                        "", "", if (rows.any { it.estimated }) "1" else "0",
                        if (rows.all { it.sodiumKnown }) "1" else "0"
                    )
                )
            )
            for (e in rows) {
                val t = e.total
                sb.append(
                    csvRow(
                        listOf(
                            "entry", date, e.meal.key, e.foodName, e.serving,
                            num(e.quantity), num(t.kcal), num(t.proteinG), num(t.carbsG),
                            num(t.fatG), num(t.sodiumMg), e.createdAt.toString(), "",
                            e.eatenMinute?.let { IntakeRules.formatEatenMinute(it) }.orEmpty(),
                            e.note, if (e.estimated) "1" else "0", if (e.sodiumKnown) "1" else "0"
                        )
                    )
                )
            }
        }
        return sb.toString()
    }

    private fun csvRow(cells: List<String>): String =
        cells.joinToString(",") { c ->
            if (c.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
                "\"" + c.replace("\"", "\"\"") + "\""
            } else c
        } + "\r\n"

    private fun num(v: Double): String {
        if (!v.isFinite()) return "0"
        return BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_UP)
            .stripTrailingZeros().toPlainString()
    }

    private fun q(s: String): String {
        val sb = StringBuilder("\"")
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                } else sb.append(ch)
            }
        }
        return sb.append('"').toString()
    }
}

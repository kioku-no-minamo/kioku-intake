package com.kiokunominamo.intake

import java.math.BigDecimal
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-Kotlin logic for "offline AI intake import".
 *
 * The app never calls an AI or opens a network connection. The user copies the prompt built by
 * [AiPrompt], runs it in an external model, and brings the JSON text back through share, the
 * clipboard or a .json/.txt file. This file only:
 *  - extracts a JSON envelope leniently while parsing JSON syntax strictly;
 *  - validates schema_version 1 and every intake row against the same rules as manual entry;
 *  - keeps usable fields of rejected rows for the local edit dialog;
 *  - computes expected-energy reconciliation and a non-blocking suspected-duplicate hint.
 *
 * A bad row never discards its siblings.
 */

internal enum class AiIssueCode { MISSING, INVALID, UNSUPPORTED_MEAL, NOT_OBJECT }

internal data class AiIssue(
    val code: AiIssueCode,
    val field: String = "",
    val value: String = ""
)

internal data class AiIgnored(val field: String, val value: String = "")

internal data class AiRecord(
    val index: Int,
    val epochDay: Long? = null,
    val meal: Meal? = null,
    val food: String = "",
    val serving: String = "",
    val quantity: Double? = null,
    val kcal: Double? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val sodiumMg: Double? = null,
    val dateRaw: String = "",
    val mealRaw: String = "",
    val servingsRaw: String = "",
    val kcalRaw: String = "",
    val proteinRaw: String = "",
    val carbsRaw: String = "",
    val fatRaw: String = "",
    val sodiumRaw: String = "",
    val reasons: List<AiIssue> = emptyList(),
    val ignored: List<AiIgnored> = emptyList(),
    val suspectedDuplicate: Boolean = false,
    /** v2 metadata: estimated meals keep their provenance; v1 rows default to false. */
    val estimated: Boolean = false,
    val confidence: String = "",
    val note: String = "",
    val eatenMinute: Int? = null,
    val sodiumKnown: Boolean = true,
    val noteRaw: String = "",
    val timeRaw: String = "",
    val confidenceRaw: String = ""
) {
    /** True only when every required field passed local validation. */
    val valid: Boolean get() = reasons.isEmpty()

    /** Per-serving nutrition, retained even while another field still needs manual completion. */
    val unit: Nutrition? = if (
        kcal != null && proteinG != null && carbsG != null && fatG != null &&
            (sodiumMg != null || !sodiumKnown)
    ) Nutrition(kcal, proteinG, carbsG, fatG, sodiumMg ?: 0.0) else null

    val total: Nutrition? = if (unit != null && quantity != null) unit.scaled(quantity) else null

    /** Summable energy even when sibling fields are missing, for expected_kcal reconciliation. */
    val totalKcal: Double? = if (kcal != null && quantity != null) kcal * quantity else null

    val key: Int get() = index

    fun toEntry(createdAt: Long = 0L): IntakeEntry {
        require(valid) { "AI row is not valid" }
        return IntakeEntry(
            epochDay = requireNotNull(epochDay),
            meal = requireNotNull(meal),
            foodId = null,
            foodKey = null,
            foodName = food,
            serving = serving,
            quantity = requireNotNull(quantity),
            unit = requireNotNull(unit),
            createdAt = createdAt,
            note = note,
            eatenMinute = eatenMinute,
            estimated = estimated,
            sodiumKnown = sodiumKnown
        )
    }
}

internal data class AiEnvelope(
    val schemaVersion: Int,
    val source: String? = null,
    val expectedKcal: Double? = null,
    val records: List<AiRecord> = emptyList()
) {
    val totalKcal: Double get() = records.sumOf { it.totalKcal ?: 0.0 }
    val expectedMismatch: Boolean
        get() = expectedKcal != null && abs(expectedKcal - totalKcal) > 0.01
    val validCount: Int get() = records.count { it.valid }
    val rejectedCount: Int get() = records.count { !it.valid }
}

internal enum class AiParseCode {
    EMPTY,
    TOO_LARGE,
    NO_JSON,
    SCHEMA_MISSING,
    SCHEMA_UNSUPPORTED,
    RECORDS_MISSING,
    RECORDS_NOT_ARRAY,
    RECORDS_EMPTY
}

internal sealed class AiParseResult {
    data class Success(val envelope: AiEnvelope) : AiParseResult()
    data class Failure(val code: AiParseCode, val detail: String = "") : AiParseResult()
}

internal data class AiExistingRecord(
    val epochDay: Long,
    val meal: Meal,
    val foodKey: String,
    val quantity: Double,
    val kcal: Double
)

internal object AiImport {
    const val SCHEMA_VERSION = 2
    val SUPPORTED_SCHEMAS = setOf(1, 2)
    const val MAX_INPUT_CHARS = 2_000_000
    const val MAX_SOURCE_CHARS = 120
    const val MAX_SHORT_CHARS = 120

    private val DATE_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val DATE_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

    private val KNOWN_FIELDS = setOf(
        "date", "meal", "food", "serving", "servings",
        "kcal", "protein_g", "carbs_g", "fat_g", "sodium_mg",
        "estimated", "confidence", "note", "time"
    )
    private val TEXT_FIELDS = listOf("date", "meal", "food", "serving")
    private val NUMBER_FIELDS = listOf("servings", "kcal", "protein_g", "carbs_g", "fat_g", "sodium_mg")
    private val META_TEXT_FIELDS = listOf("confidence", "note", "time")

    // ------------------------------------------------------------------ public API

    fun parse(raw: String, existing: List<AiExistingRecord> = emptyList()): AiParseResult {
        if (raw.isBlank()) return AiParseResult.Failure(AiParseCode.EMPTY)
        if (raw.length > MAX_INPUT_CHARS) return AiParseResult.Failure(AiParseCode.TOO_LARGE)
        val root = extractObject(raw) ?: return AiParseResult.Failure(AiParseCode.NO_JSON)

        val schemaValue = root.fields["schema_version"]
        if (schemaValue == null || schemaValue is AiJson.Null) {
            return AiParseResult.Failure(AiParseCode.SCHEMA_MISSING)
        }
        val schema = intValue(schemaValue)
            ?: return AiParseResult.Failure(AiParseCode.SCHEMA_UNSUPPORTED, brief(describe(schemaValue)))
        if (schema !in SUPPORTED_SCHEMAS) {
            return AiParseResult.Failure(AiParseCode.SCHEMA_UNSUPPORTED, schema.toString())
        }

        val recordsValue = root.fields["records"]
        if (recordsValue == null || recordsValue is AiJson.Null) {
            return AiParseResult.Failure(AiParseCode.RECORDS_MISSING)
        }
        if (recordsValue !is AiJson.Arr) return AiParseResult.Failure(AiParseCode.RECORDS_NOT_ARRAY)
        if (recordsValue.items.isEmpty()) return AiParseResult.Failure(AiParseCode.RECORDS_EMPTY)

        val source = (root.fields["source"] as? AiJson.Str)?.value?.trim()
            ?.take(MAX_SOURCE_CHARS)?.takeIf { it.isNotEmpty() }
        val expected = when (val ev = root.fields["expected_kcal"]) {
            is AiJson.Str, is AiJson.Num -> numberText(ev)?.let { parseExpectedKcal(it) }
            else -> null
        }
        val records = applyDuplicates(
            recordsValue.items.mapIndexed { i, v -> parseRecord(i, v, schema) },
            existing
        )
        return AiParseResult.Success(
            AiEnvelope(schema, source, expected, records)
        )
    }

    /** Re-validates locally edited text fields (blank means missing) and refreshes duplicate hint. */
    fun recordFromText(
        index: Int,
        values: Map<String, String>,
        existing: List<AiExistingRecord> = emptyList(),
        schemaVersion: Int = SCHEMA_VERSION
    ): AiRecord {
        val fields = LinkedHashMap<String, AiJson>()
        for (key in TEXT_FIELDS + NUMBER_FIELDS) {
            val value = values[key]?.trim().orEmpty()
            if (value.isNotEmpty()) fields[key] = AiJson.Str(value)
        }
        for (key in META_TEXT_FIELDS) {
            val value = values[key]?.trim().orEmpty()
            if (value.isNotEmpty()) fields[key] = AiJson.Str(value)
        }
        values["estimated"]?.trim()?.lowercase()?.let { raw ->
            if (raw == "true" || raw == "1") fields["estimated"] = AiJson.Bool(true)
            else if (raw == "false" || raw == "0") fields["estimated"] = AiJson.Bool(false)
        }
        val record = parseRecord(index, AiJson.Obj(fields), schemaVersion)
        return record.copy(suspectedDuplicate = isDuplicate(record, existing))
    }

    fun replaceRecord(
        env: AiEnvelope,
        record: AiRecord,
        existing: List<AiExistingRecord>
    ): AiEnvelope = env.copy(records = env.records.map {
        if (it.index == record.index) record.copy(suspectedDuplicate = isDuplicate(record, existing)) else it
    })

    fun existingRecords(entries: List<IntakeEntry>): List<AiExistingRecord> =
        entries.map { AiExistingRecord(it.epochDay, it.meal, normalizeName(it.foodName), it.quantity, it.unit.kcal) }

    fun isDuplicate(r: AiRecord, existing: List<AiExistingRecord>): Boolean {
        val day = r.epochDay ?: return false
        val meal = r.meal ?: return false
        val quantity = r.quantity ?: return false
        val kcal = r.kcal ?: return false
        return existing.any {
            it.epochDay == day && it.meal == meal && abs(it.quantity - quantity) < 1e-6 &&
                abs(it.kcal - kcal) < 1e-6 && it.foodKey == normalizeName(r.food)
        }
    }

    fun applyDuplicates(records: List<AiRecord>, existing: List<AiExistingRecord>): List<AiRecord> =
        records.map { it.copy(suspectedDuplicate = isDuplicate(it, existing)) }

    // ------------------------------------------------------------------ validation

    private fun parseRecord(i: Int, value: AiJson, schemaVersion: Int = 1): AiRecord {
        if (value !is AiJson.Obj) {
            return AiRecord(
                i,
                reasons = listOf(AiIssue(AiIssueCode.NOT_OBJECT, "record", brief(describe(value))))
            )
        }
        val m = value.fields
        val reasons = ArrayList<AiIssue>()

        // Keep raw text for every known field so rejected rows are still useful in the editor.
        val dateRaw = textOf(m["date"])
        val mealRaw = textOf(m["meal"])
        val foodRaw = textOf(m["food"])
        val servingRaw = textOf(m["serving"])
        val servingsRaw = textOf(m["servings"])
        val kcalRaw = textOf(m["kcal"])
        val proteinRaw = textOf(m["protein_g"])
        val carbsRaw = textOf(m["carbs_g"])
        val fatRaw = textOf(m["fat_g"])
        val sodiumRaw = textOf(m["sodium_mg"])
        val noteRaw = textOf(m["note"])
        val timeRaw = textOf(m["time"])
        val confidenceRaw = textOf(m["confidence"])

        fun requiredString(key: String, raw: String): String? {
            val v = m[key]
            if (v == null || v is AiJson.Null) {
                reasons.add(AiIssue(AiIssueCode.MISSING, key)); return null
            }
            if (v !is AiJson.Str) {
                reasons.add(AiIssue(AiIssueCode.INVALID, key, brief(describe(v)))); return null
            }
            val s = v.value.trim()
            if (s.isEmpty()) {
                reasons.add(AiIssue(AiIssueCode.MISSING, key)); return null
            }
            return s
        }

        val dateText = requiredString("date", dateRaw)
        var epochDay: Long? = null
        if (dateText != null) {
            val d = parseDate(dateText)
            if (d == null) reasons.add(AiIssue(AiIssueCode.INVALID, "date", brief(dateText)))
            else epochDay = d.toEpochDay()
        }

        val mealText = requiredString("meal", mealRaw)
        var meal: Meal? = null
        if (mealText != null) {
            val parsedMeal = Meal.fromKey(mealText.lowercase(Locale.ROOT))
            if (parsedMeal == null) reasons.add(AiIssue(AiIssueCode.UNSUPPORTED_MEAL, "meal", brief(mealText)))
            else meal = parsedMeal
        }

        val food = requiredString("food", foodRaw)
        if (food != null && food.length > IntakeRules.FOOD_NAME_MAX) {
            reasons.add(AiIssue(AiIssueCode.INVALID, "food", brief(food)))
        }
        val serving = requiredString("serving", servingRaw)
        if (serving != null && serving.length > IntakeRules.FOOD_SERVING_MAX) {
            reasons.add(AiIssue(AiIssueCode.INVALID, "serving", brief(serving)))
        }

        val parsedNumbers = HashMap<String, Double?>()
        for (key in NUMBER_FIELDS) {
            val v = m[key]
            if (v == null || v is AiJson.Null) {
                if (key == "sodium_mg" && schemaVersion >= 2) {
                    parsedNumbers[key] = null
                    continue
                }
                reasons.add(AiIssue(AiIssueCode.MISSING, key)); parsedNumbers[key] = null; continue
            }
            val raw = numberText(v)
            if (raw == null || raw.isBlank()) {
                reasons.add(AiIssue(AiIssueCode.INVALID, key, brief(describe(v))))
                parsedNumbers[key] = null; continue
            }
            val probe = probeNumber(key, raw)
            if (probe == null) {
                reasons.add(AiIssue(AiIssueCode.INVALID, key, brief(raw)))
                parsedNumbers[key] = null
            } else parsedNumbers[key] = probe
        }

        // v2 metadata is optional. Rows from the estimate prompt default to estimated=true,
        // so an explicit "estimated": false is the only way to mark a v2 row as transcribed.
        var estimated = schemaVersion >= 2
        when (val ev = m["estimated"]) {
            null, is AiJson.Null -> {}
            is AiJson.Bool -> estimated = ev.value
            is AiJson.Str -> when (ev.value.trim().lowercase(Locale.ROOT)) {
                "true" -> estimated = true
                "false" -> estimated = false
                else -> reasons.add(AiIssue(AiIssueCode.INVALID, "estimated", brief(describe(ev))))
            }
            else -> reasons.add(AiIssue(AiIssueCode.INVALID, "estimated", brief(describe(ev))))
        }
        val confidence = confidenceRaw.trim().lowercase(Locale.ROOT)
        if (confidence.isNotEmpty() && confidence !in setOf("low", "medium", "high")) {
            reasons.add(AiIssue(AiIssueCode.INVALID, "confidence", brief(confidenceRaw)))
        }
        val note = noteRaw.trim()
        if (note.length > IntakeRules.NOTE_MAX_CHARS) {
            reasons.add(AiIssue(AiIssueCode.INVALID, "note", brief(note.take(40))))
        }
        val timeResult = IntakeRules.parseEatenMinute(timeRaw)
        val eatenMinute: Int? = when (timeResult) {
            is IntakeResult.Valid -> timeResult.value
            is IntakeResult.Invalid -> {
                reasons.add(AiIssue(AiIssueCode.INVALID, "time", brief(timeRaw)))
                null
            }
        }
        val sodiumKnown = !(schemaVersion >= 2 && parsedNumbers["sodium_mg"] == null)

        val ignored = m.keys.filter { it !in KNOWN_FIELDS }.map {
            AiIgnored(it, brief(describe(m[it])))
        }
        return AiRecord(
            index = i,
            epochDay = epochDay,
            meal = meal,
            food = foodRaw.take(IntakeRules.FOOD_NAME_MAX + 1),
            serving = servingRaw.take(IntakeRules.FOOD_SERVING_MAX + 1),
            quantity = parsedNumbers["servings"],
            kcal = parsedNumbers["kcal"],
            proteinG = parsedNumbers["protein_g"],
            carbsG = parsedNumbers["carbs_g"],
            fatG = parsedNumbers["fat_g"],
            sodiumMg = parsedNumbers["sodium_mg"],
            dateRaw = dateRaw.take(MAX_SHORT_CHARS),
            mealRaw = mealRaw.take(MAX_SHORT_CHARS),
            servingsRaw = servingsRaw.take(MAX_SHORT_CHARS),
            kcalRaw = kcalRaw.take(MAX_SHORT_CHARS),
            proteinRaw = proteinRaw.take(MAX_SHORT_CHARS),
            carbsRaw = carbsRaw.take(MAX_SHORT_CHARS),
            fatRaw = fatRaw.take(MAX_SHORT_CHARS),
            sodiumRaw = sodiumRaw.take(MAX_SHORT_CHARS),
            reasons = reasons,
            ignored = ignored,
            estimated = estimated,
            confidence = confidence,
            note = note.take(IntakeRules.NOTE_MAX_CHARS),
            eatenMinute = eatenMinute,
            sodiumKnown = sodiumKnown,
            noteRaw = noteRaw.take(IntakeRules.NOTE_MAX_CHARS + 1),
            timeRaw = timeRaw.take(MAX_SHORT_CHARS),
            confidenceRaw = confidenceRaw.take(MAX_SHORT_CHARS)
        )
    }

    /**
     * Probes one numeric field through the same IntakeRules used by the manual editor, with
     * all other fields fixed to valid values, so each row can report every bad field at once.
     */
    private fun probeNumber(key: String, raw: String): Double? = when (key) {
        "servings" -> IntakeRules.parseQuantity(raw)
        "kcal" -> (IntakeRules.validateCustomFood("x", "x", raw, "0", "0", "0", "0").valueOrNull)?.unit?.kcal
        "protein_g" -> (IntakeRules.validateCustomFood("x", "x", "0", raw, "0", "0", "0").valueOrNull)?.unit?.proteinG
        "carbs_g" -> (IntakeRules.validateCustomFood("x", "x", "0", "0", raw, "0", "0").valueOrNull)?.unit?.carbsG
        "fat_g" -> (IntakeRules.validateCustomFood("x", "x", "0", "0", "0", raw, "0").valueOrNull)?.unit?.fatG
        "sodium_mg" -> (IntakeRules.validateCustomFood("x", "x", "0", "0", "0", "0", raw).valueOrNull)?.unit?.sodiumMg
        else -> null
    }

    // ------------------------------------------------------------------ strict JSON + lenient envelope

    fun extractObject(raw: String): AiJson.Obj? {
        val text = raw.trim().removePrefix("\uFEFF")
        if (text.isEmpty()) return null
        val candidates = ArrayList<String>()
        candidates.add(text)
        Regex("```(?:json|JSON)?\\s*([\\s\\S]*?)```").findAll(text).forEach {
            candidates.add(it.groupValues[1].trim())
        }
        candidates.add(
            text.removePrefix("```json").removePrefix("```JSON").removePrefix("```").trim()
                .removeSuffix("```").trim()
        )
        var fallback: AiJson.Obj? = null
        for (c in candidates) {
            val v = tryParse(c) as? AiJson.Obj ?: continue
            if (v.fields.containsKey("schema_version") || v.fields.containsKey("records")) return v
            if (fallback == null) fallback = v
        }
        var start = text.indexOf('{')
        var tried = 0
        while (start >= 0 && tried++ < 800) {
            val chunk = balancedChunk(text, start)
            if (chunk != null) {
                val v = tryParse(chunk) as? AiJson.Obj
                if (v != null) {
                    if (v.fields.containsKey("schema_version") || v.fields.containsKey("records")) return v
                    if (fallback == null) fallback = v
                }
            }
            start = text.indexOf('{', start + 1)
        }
        return fallback
    }

    // ------------------------------------------------------------------ helpers

    private fun normalizeName(raw: String): String =
        Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun parseDate(raw: String): LocalDate? {
        if (!DATE_RE.matches(raw)) return null
        return try { LocalDate.parse(raw, DATE_FMT) } catch (e: Exception) { null }
    }

    private fun parseExpectedKcal(raw: String): Double? {
        val s = raw.trim()
        if (s.isEmpty() || s.length > 64) return null
        val b = try { BigDecimal(s) } catch (e: Exception) { return null }
        if (b.signum() < 0) return null
        val d = try { b.toDouble() } catch (e: Exception) { return null }
        return if (d.isFinite()) d else null
    }

    private fun numberText(v: AiJson?): String? = when (v) {
        is AiJson.Str -> v.value.trim()
        is AiJson.Num -> v.raw
        else -> null
    }

    private fun textOf(v: AiJson?): String = when (v) {
        null, is AiJson.Null -> ""
        is AiJson.Str -> v.value.trim()
        is AiJson.Num -> v.raw
        is AiJson.Bool -> v.value.toString()
        else -> ""
    }

    private fun intValue(v: AiJson): Int? {
        if (v !is AiJson.Num) return null
        return try { BigDecimal(v.raw).intValueExact() } catch (e: Exception) { null }
    }

    private fun describe(v: AiJson?): String = when (v) {
        null, is AiJson.Null -> "null"
        is AiJson.Str -> v.value
        is AiJson.Num -> v.raw
        is AiJson.Bool -> v.value.toString()
        is AiJson.Obj -> "{…}"
        is AiJson.Arr -> "[…]"
    }

    private fun brief(s: String): String {
        val oneLine = s.replace("\n", " ").replace("\r", " ").trim()
        return if (oneLine.length <= MAX_SHORT_CHARS) oneLine else oneLine.take(MAX_SHORT_CHARS) + "…"
    }

    private fun tryParse(s: String): AiJson? = try { AiJsonParser.parse(s) } catch (e: Exception) { null }

    private fun balancedChunk(s: String, start: Int): String? {
        if (start !in s.indices || s[start] != '{') return null
        var depth = 0
        var inStr = false
        var esc = false
        for (i in start until s.length) {
            val ch = s[i]
            if (inStr) {
                if (esc) esc = false
                else if (ch == '\\') esc = true
                else if (ch == '"') inStr = false
                continue
            }
            when (ch) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return s.substring(start, i + 1)
                }
            }
        }
        return null
    }
}

/** Minimal strict JSON AST. No org.json dependency, so all import logic is JVM-testable. */
internal sealed class AiJson {
    data class Obj(val fields: Map<String, AiJson>) : AiJson()
    data class Arr(val items: List<AiJson>) : AiJson()
    data class Str(val value: String) : AiJson()
    data class Num(val raw: String) : AiJson()
    data class Bool(val value: Boolean) : AiJson()
    object Null : AiJson()
}

/** Shared strict parser for local data files; callers catch null and show a generic error. */
internal fun parseStrictJson(raw: String): AiJson? = try {
    AiJsonParser.parse(raw)
} catch (e: Exception) {
    null
}

/** RFC 8259 strict parser: no comments, trailing commas, single quotes or raw control chars. */
private object AiJsonParser {
    fun parse(s: String): AiJson {
        val p = P(s)
        p.ws()
        val v = p.value(0)
        p.ws()
        if (p.i != s.length) p.fail("trailing data")
        return v
    }

    private class P(val s: String) {
        var i = 0
        fun fail(msg: String): Nothing = throw IllegalArgumentException("$msg @ $i")
        fun ws() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++
        }
        fun value(depth: Int): AiJson {
            if (depth > 64) fail("too deep")
            if (i >= s.length) fail("eof")
            return when (s[i]) {
                '{' -> obj(depth + 1)
                '[' -> arr(depth + 1)
                '"' -> AiJson.Str(str())
                't' -> literal("true", AiJson.Bool(true))
                'f' -> literal("false", AiJson.Bool(false))
                'n' -> literal("null", AiJson.Null)
                '-', in '0'..'9' -> AiJson.Num(num())
                else -> fail("unexpected char")
            }
        }
        fun obj(depth: Int): AiJson.Obj {
            i++
            val out = LinkedHashMap<String, AiJson>()
            ws()
            if (i < s.length && s[i] == '}') { i++; return AiJson.Obj(out) }
            while (true) {
                ws()
                if (i >= s.length || s[i] != '"') fail("object key")
                val k = str()
                ws()
                if (i >= s.length || s[i] != ':') fail("colon")
                i++
                ws()
                out[k] = value(depth)
                ws()
                if (i >= s.length) fail("object eof")
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return AiJson.Obj(out) }
                    else -> fail("object separator")
                }
            }
        }
        fun arr(depth: Int): AiJson.Arr {
            i++
            val out = ArrayList<AiJson>()
            ws()
            if (i < s.length && s[i] == ']') { i++; return AiJson.Arr(out) }
            while (true) {
                ws()
                out.add(value(depth))
                ws()
                if (i >= s.length) fail("array eof")
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return AiJson.Arr(out) }
                    else -> fail("array separator")
                }
            }
        }
        fun str(): String {
            if (s[i] != '"') fail("quote")
            i++
            val b = StringBuilder()
            while (i < s.length) {
                val ch = s[i++]
                when {
                    ch == '"' -> return b.toString()
                    ch == '\\' -> {
                        if (i >= s.length) fail("escape eof")
                        when (val e = s[i++]) {
                            '"' -> b.append('"')
                            '\\' -> b.append('\\')
                            '/' -> b.append('/')
                            'b' -> b.append('\b')
                            'f' -> b.append('\u000C')
                            'n' -> b.append('\n')
                            'r' -> b.append('\r')
                            't' -> b.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail("unicode")
                                val h = s.substring(i, i + 4)
                                if (!h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) fail("unicode")
                                b.append(h.toInt(16).toChar())
                                i += 4
                            }
                            else -> fail("escape $e")
                        }
                    }
                    ch.code < 0x20 -> fail("control")
                    else -> b.append(ch)
                }
            }
            fail("string eof")
        }
        fun num(): String {
            val start = i
            if (s[i] == '-') i++
            if (i >= s.length) fail("number")
            if (s[i] == '0') {
                i++
                if (i < s.length && s[i] in '0'..'9') fail("leading zero")
            } else if (s[i] in '1'..'9') {
                while (i < s.length && s[i] in '0'..'9') i++
            } else fail("number digit")
            if (i < s.length && s[i] == '.') {
                i++
                if (i >= s.length || s[i] !in '0'..'9') fail("fraction")
                while (i < s.length && s[i] in '0'..'9') i++
            }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                if (i >= s.length || s[i] !in '0'..'9') fail("exponent")
                while (i < s.length && s[i] in '0'..'9') i++
            }
            return s.substring(start, i)
        }
        fun literal(word: String, v: AiJson): AiJson {
            if (!s.startsWith(word, i)) fail("literal")
            i += word.length
            return v
        }
    }
}

// ---------------------------------------------------------------------- prompt builder

internal data class AiPromptContext(
    val todayIso: String,
    val builtIns: List<Food>,
    val customFoods: List<Food>
)

internal enum class AiPromptMode { LABEL, ESTIMATE }

internal data class AiPromptSelection(
    val currentDate: Boolean = true,
    val builtInFoods: Boolean = true,
    val customFoods: Boolean = false,
    val mode: AiPromptMode = AiPromptMode.LABEL
)

internal object AiPrompt {
    private const val NONE_ZH = "未提供该列表"
    private const val NONE_EN = "Not provided"

    fun build(ctx: AiPromptContext, selection: AiPromptSelection = AiPromptSelection()): String =
        if (L.lang == "en") {
            if (selection.mode == AiPromptMode.ESTIMATE) buildEnglishEstimate(ctx, selection)
            else buildEnglish(ctx, selection)
        } else {
            if (selection.mode == AiPromptMode.ESTIMATE) buildChineseEstimate(ctx, selection)
            else buildChinese(ctx, selection)
        }

    private fun num(v: Double): String {
        val rounded = Math.round(v * 100.0) / 100.0
        return if (abs(rounded - Math.round(rounded)) < 0.0001) Math.round(rounded).toString()
        else String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
    }

    private fun foodLineZh(f: Food): String =
        "${L.foodName(f.builtInKey, f.name)}｜${L.foodServing(f.builtInKey, f.serving)}｜" +
            "${num(f.unit.kcal)} kcal｜蛋白质${num(f.unit.proteinG)}g｜碳水${num(f.unit.carbsG)}g｜" +
            "脂肪${num(f.unit.fatG)}g｜钠${num(f.unit.sodiumMg)}mg"

    private fun foodLineEn(f: Food): String =
        "${L.foodName(f.builtInKey, f.name)} | ${L.foodServing(f.builtInKey, f.serving)} | " +
            "${num(f.unit.kcal)} kcal | protein ${num(f.unit.proteinG)} g | carbs ${num(f.unit.carbsG)} g | " +
            "fat ${num(f.unit.fatG)} g | sodium ${num(f.unit.sodiumMg)} mg"

    private fun buildChinese(ctx: AiPromptContext, s: AiPromptSelection): String {
        val built = if (s.builtInFoods) {
            ctx.builtIns.takeIf { it.isNotEmpty() }?.joinToString("\n") { "- ${foodLineZh(it)}" } ?: NONE_ZH
        } else NONE_ZH
        val custom = if (s.customFoods) {
            ctx.customFoods.takeIf { it.isNotEmpty() }?.joinToString("\n") { "- ${foodLineZh(it)}" } ?: NONE_ZH
        } else NONE_ZH
        val date = if (s.currentDate) ctx.todayIso else NONE_ZH
        return """
你是膳食摄入结构化提取器。请根据随后提供的饮食记录文字、餐食描述或照片，提取实际摄入的食物，并严格按以下 JSON 格式输出。

【输出要求】
1. 只输出一个 ```json 代码块，不要包含解释、寒暄或多余文字。
2. 顶层信封固定为：
   - "schema_version": 1
   - "source": 来源简写（如 "photo"、"meal-text"、"label"），不确定填 null
   - "expected_kcal": 仅当输入明确给出整批记录的能量合计时，填非负数字字符串；不确定填 null
   - "records": 摄入数组，至少一条

【单条记录字段】
- "date" (必填): "YYYY-MM-DD" 合法日期。没有明确日期时，只有上下文给出了当前日期才可使用；无法确定填 null，严禁猜测。
- "meal" (必填): 仅限 "breakfast"、"lunch"、"dinner"、"snack"（早餐/午餐/晚餐/加餐）。
- "food" (必填): 食物或菜品名称，1–60 个字符。
- "serving" (必填): 一份的份量描述，1–30 个字符，如 "1碗（150g）"、"1杯（300ml）"。
- "servings" (必填): 实际吃了几份，0.01–50，最多四位小数；吃一份填 "1"。
- "kcal" (必填): 每份能量，0–5000 kcal，最多两位小数。
- "protein_g" (必填): 每份蛋白质，0–1000 g，最多两位小数。
- "carbs_g" (必填): 每份碳水，0–1000 g，最多两位小数。
- "fat_g" (必填): 每份脂肪，0–1000 g，最多两位小数。
- "sodium_mg" (必填): 每份钠，0–50000 mg，最多两位小数。

【提取、估算与拆分规则】
1. 按实际摄入的独立食物或菜品拆分记录；如"1碗米饭和2个鸡蛋"拆成两条，servings 分别为 1 和 2。
2. 所有营养值均按每份填写；实际摄入合计 = 每份值 × servings。不要把整餐合计填成每份值。
3. 这是标签抄录模式：营养值只按标签原文抄录；缺失、模糊或无法辨认的字段填 null，不要根据食谱、能量反推或 NRV% 自行估算（OCR 草稿页的手动 NRV 辅助不在此处自动执行）。date 和 meal 必须来自输入或上下文；无法确定的必填字段填 null，不要为了通过校验编造日期、餐次或数值。
4. expected_kcal 只填输入明确给出的能量合计，不要把估算值相加后填入；合计时按每条 kcal × servings 计算。
5. 只输出上述字段，不要添加备注、置信度或其他未定义键。

【当前上下文】
- 当前日期: $date
- 内置参考食物（名称｜每份份量｜每份营养）:
$built
- 自定义食物（名称｜每份份量｜每份营养）:
$custom

以下是要解析的摄入内容：
```
""".trimIndent()
    }

    private fun buildEnglish(ctx: AiPromptContext, s: AiPromptSelection): String {
        val built = if (s.builtInFoods) {
            ctx.builtIns.takeIf { it.isNotEmpty() }?.joinToString("\n") { "- ${foodLineEn(it)}" } ?: NONE_EN
        } else NONE_EN
        val custom = if (s.customFoods) {
            ctx.customFoods.takeIf { it.isNotEmpty() }?.joinToString("\n") { "- ${foodLineEn(it)}" } ?: NONE_EN
        } else NONE_EN
        val date = if (s.currentDate) ctx.todayIso else NONE_EN
        return """
You are a dietary intake extractor. From the meal text, food description or photo supplied below, extract the foods actually consumed and return JSON in the exact format specified.

[Output]
1. Output only one ```json fenced code block with no explanation, greeting or extra text.
2. The top-level envelope is:
   - "schema_version": 1
   - "source": short source label such as "photo", "meal-text" or "label"; null when unknown
   - "expected_kcal": non-negative numeric text only when the input explicitly gives a total energy for this batch; otherwise null
   - "records": non-empty array of intake rows

[Fields for each record]
- "date" (required): valid "YYYY-MM-DD". Use the context date only when the input has no explicit date and the context supplies it; otherwise null. Never guess.
- "meal" (required): exactly one of "breakfast", "lunch", "dinner", "snack".
- "food" (required): food or dish name, 1–60 characters.
- "serving" (required): description of one serving, 1–30 characters, for example "1 bowl (150 g)" or "1 cup (300 ml)".
- "servings" (required): how many servings were consumed, 0.01–50, at most four decimals; use "1" for one serving.
- "kcal" (required): energy per serving, 0–5000 kcal, at most two decimals.
- "protein_g" (required): protein per serving, 0–1000 g, at most two decimals.
- "carbs_g" (required): carbs per serving, 0–1000 g, at most two decimals.
- "fat_g" (required): fat per serving, 0–1000 g, at most two decimals.
- "sodium_mg" (required): sodium per serving, 0–50000 mg, at most two decimals.

[Extraction, estimation and splitting]
1. Split into one record per consumed food or dish. "1 bowl of rice and 2 eggs" becomes two rows with servings 1 and 2.
2. Every nutrient is per serving. The consumed total is nutrient × servings. Never put the whole-meal total in a per-serving field.
3. This is label-transcription mode: copy nutrition only from the printed label. Put null for missing, blurry or unreadable values; do not estimate from recipes, back-calculate from energy or infer from NRV% (the OCR draft's manual NRV helper is separate). date and meal must come from the input or the supplied context. Put null for a required value that cannot be determined; do not invent a date, meal or number just to pass validation.
4. Fill expected_kcal only when the input explicitly provides a total; do not sum the estimates into it. The total is each row's kcal × servings.
5. Emit only the fields above. Do not add notes, confidence values or other undefined keys.

[Current context]
- Current date: $date
- Built-in reference foods (name | serving | nutrition per serving):
$built
- Custom foods (name | serving | nutrition per serving):
$custom

Intake content to parse:
```
""".trimIndent()
    }

    private fun buildChineseEstimate(ctx: AiPromptContext, s: AiPromptSelection): String {
        val built = if (s.builtInFoods) {
            ctx.builtIns.takeIf { it.isNotEmpty() }?.joinToString("\n") { "- ${foodLineZh(it)}" } ?: NONE_ZH
        } else NONE_ZH
        val custom = if (s.customFoods) {
            ctx.customFoods.takeIf { it.isNotEmpty() }?.joinToString("\n") { "- ${foodLineZh(it)}" } ?: NONE_ZH
        } else NONE_ZH
        val date = if (s.currentDate) ctx.todayIso else NONE_ZH
        return """
你是外食/堂食份量估算助手。请根据随后提供的堂食、外食、家常菜或无营养标签的饮食描述，估算实际吃下的食物，并严格按以下 JSON 格式输出。这是估算，不是实验室或标签实测值。

【输出要求】
1. 只输出一个 ```json 代码块，不要包含解释、寒暄或多余文字。
2. 顶层信封固定为：
   - "schema_version": 2
   - "source": 来源简写，如 "restaurant-estimate"、"meal-estimate"、"homemade-estimate"
   - "expected_kcal": null（估算模式不要填写；只有输入明确给出能量合计时才由标签模式填写）
   - "records": 摄入数组，至少一条

【单条记录字段】
- "date" (必填): "YYYY-MM-DD" 合法日期；没有明确日期时，只有上下文给出当前日期才可使用；无法确定填 null。
- "meal" (必填): 仅限 "breakfast"、"lunch"、"dinner"、"snack"。
- "food" (必填): 食物或菜品名称，1–60 个字符。
- "serving" (必填): 实际吃的一份份量描述，1–30 个字符，须包含估算份量，如 "1份（堂食标准份，约650g）"、"1碗（约350ml）"。
- "servings" (必填): 通常填 "1"；只有用户明确说半份、两份等才用对应份数（0.01–50，最多四位小数）。
- "kcal" (必填): 每份估算能量，0–5000 kcal，最多两位小数。
- "protein_g" / "carbs_g" / "fat_g" (必填): 每份估算克数，0–1000 g，最多两位小数。
- "sodium_mg": 可选；能合理估算时给 0–50000 mg 的数字，无法估算填 null。不要用 0 表示未知。
- "estimated": 固定 true。
- "confidence": "low"、"medium" 或 "high"（本次估算可信度）。
- "note": 可选，最多 280 字符；写清份量假设、主要原料、烹调油/酱汁/饮料是否计入，以及用户的特殊说明；可留空。
- "time": 可选；仅当输入明确给出进食时间时填 24 小时制 "HH:mm"（如 "12:30"），否则 null；不要根据 meal 猜测。

【估算规则】
1. 按实际吃下的独立食物或菜品拆条；明确可分的（如“一碗米饭和一个鸡蛋”）拆开。混合菜（盖饭、炒面、汉堡、汤面）没有明确配方时按整份估算一条，不要自行拆原料再重复计算。
2. 所有营养值均按实际吃下的那一份填写；serving 写清假定的份量，servings 通常为 1。用户说“吃了半份”时 servings 用 0.5，并在 note 说明；不要把整餐合计填成每份值。
3. 依据常见食谱、餐饮标准份量、烹调方法与食材比例估算；考虑烹调油、糖、酱汁、裹粉、饮料。用户说“少油、没喝汤、只吃一半”等，要按实际调整。
4. 能量与宏量尽量自洽：蛋白/碳水约 4 kcal/g、脂肪约 9 kcal/g；若差异大，检查烹调油、汁水或酒精等，不必为了相等而强行修改。
5. 无法可靠估算的必填字段填 null，不要为了通过校验编造具体数值；不要凭空编造餐厅、品牌或配方。
6. 钠未知时填 null，不能写成 0；所有输出均为估算，不要声称精确或医疗建议。
7. 只输出以上字段，不添加其他键。不要填写 expected_kcal。

【当前上下文】
- 当前日期: $date
- 内置参考食物（名称｜每份份量｜每份营养；仅作参考，不是必须使用）:
$built
- 自定义食物（名称｜每份份量｜每份营养；仅作参考）:
$custom

以下是需要估算的饮食内容：
```
""".trimIndent()
    }

    private fun buildEnglishEstimate(ctx: AiPromptContext, s: AiPromptSelection): String {
        val built = if (s.builtInFoods) {
            ctx.builtIns.takeIf { it.isNotEmpty() }?.joinToString("\n") { "- ${foodLineEn(it)}" } ?: NONE_EN
        } else NONE_EN
        val custom = if (s.customFoods) {
            ctx.customFoods.takeIf { it.isNotEmpty() }?.joinToString("\n") { "- ${foodLineEn(it)}" } ?: NONE_EN
        } else NONE_EN
        val date = if (s.currentDate) ctx.todayIso else NONE_EN
        return """
You are a meal-estimation assistant for restaurant, takeout and untagged home foods. From the food description supplied below, estimate the food actually eaten and return JSON in the exact format specified. These are estimates, not measured label values.

[Output]
1. Output only one ```json fenced code block with no explanation, greeting or extra text.
2. The top-level envelope is:
   - "schema_version": 2
   - "source": a short label such as "restaurant-estimate", "meal-estimate" or "homemade-estimate"
   - "expected_kcal": null (estimate mode never fills this; only label mode may copy an explicit total from input)
   - "records": non-empty array of intake rows

[Fields for each record]
- "date" (required): valid "YYYY-MM-DD". Use the context date only when the input has no explicit date and the context supplies it; otherwise null. Never guess.
- "meal" (required): exactly one of "breakfast", "lunch", "dinner", "snack".
- "food" (required): food or dish name, 1–60 characters.
- "serving" (required): description of the actual portion eaten, 1–30 characters, including an approximate amount, for example "1 portion (standard restaurant, ~650 g)" or "1 bowl (~350 ml)".
- "servings" (required): normally "1". Use 0.5 or another 0.01–50 value only when the user explicitly says half, two portions, etc.
- "kcal" (required): estimated energy per serving, 0–5000 kcal, at most two decimals.
- "protein_g", "carbs_g", "fat_g" (required): estimated grams per serving, 0–1000 g, at most two decimals.
- "sodium_mg": optional; a number 0–50000 mg when it can be reasonably estimated, or null when unknown. Never use 0 to mean unknown.
- "estimated": always true.
- "confidence": "low", "medium" or "high" for this estimate.
- "note": optional, at most 280 characters; state portion assumptions, main ingredients, whether cooking oil/sauce/drink is included, and any user-specific adjustment. May be empty.
- "time": optional "HH:mm" in 24-hour form only when the input explicitly states an eating time; otherwise null. Never infer it from the meal.

[Estimation rules]
1. Split into one record per consumed food or dish that is clearly separable (for example "a bowl of rice and an egg"). For a mixed dish (rice bowl, fried noodles, burger, noodle soup) without a known recipe, estimate the whole dish as one row; do not invent ingredients and double-count them.
2. Every nutrient is per serving actually eaten; serving describes the assumed portion and servings is normally 1. If the user says "half", use servings 0.5 and explain in note. Never put the whole-meal total in a per-serving field.
3. Estimate from common recipes, typical restaurant portions, cooking methods and ingredient proportions. Account for cooking oil, sugar, sauces, batter and drinks. Honour user statements such as "less oil", "did not drink the soup" or "ate half".
4. Keep energy and macros reasonably consistent: protein and carbs about 4 kcal/g, fat about 9 kcal/g. If they differ noticeably, check oil, juices or alcohol; do not force equality.
5. Put null for a required value that cannot be reliably estimated; do not invent precise numbers, a restaurant or a brand just to pass validation.
6. If sodium is unknown, use null, never 0. All values are estimates; do not claim precision or give medical advice.
7. Emit only the fields above. Do not add other keys. Do not fill expected_kcal.

[Current context]
- Current date: $date
- Built-in reference foods (name | serving | nutrition per serving; reference only, not mandatory):
$built
- Custom foods (name | serving | nutrition per serving; reference only):
$custom

Meal description to estimate:
```
""".trimIndent()
    }
}

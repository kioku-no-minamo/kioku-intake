package com.kiokunominamo.intake

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.kiokunominamo.design.AppearanceRules
import com.kiokunominamo.design.ColorMode
import com.kiokunominamo.design.ThemePreset

/**
 * Local-only persistence. Entries keep a snapshot of food text and unit nutrition,
 * so editing or deleting a custom food never rewrites history.
 */
class IntakeStore(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(false)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE foods (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "built_in_key TEXT," +
                "name TEXT NOT NULL," +
                "serving TEXT NOT NULL," +
                "kcal REAL NOT NULL," +
                "protein REAL NOT NULL," +
                "carbs REAL NOT NULL," +
                "fat REAL NOT NULL," +
                "sodium REAL NOT NULL DEFAULT 0)"
        )
        db.execSQL(
            "CREATE TABLE entries (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "epoch_day INTEGER NOT NULL," +
                "meal TEXT NOT NULL," +
                "food_id INTEGER," +
                "food_key TEXT," +
                "food_name TEXT NOT NULL," +
                "serving TEXT NOT NULL," +
                "quantity REAL NOT NULL," +
                "unit_kcal REAL NOT NULL," +
                "unit_protein REAL NOT NULL," +
                "unit_carbs REAL NOT NULL," +
                "unit_fat REAL NOT NULL," +
                "unit_sodium REAL NOT NULL DEFAULT 0," +
                "created_at INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX idx_entries_day ON entries(epoch_day)")
        db.execSQL(
            "CREATE TABLE plan (" +
                "id INTEGER PRIMARY KEY CHECK(id = 1)," +
                "kcal INTEGER NOT NULL," +
                "protein REAL NOT NULL," +
                "carbs REAL NOT NULL," +
                "fat REAL NOT NULL)"
        )
        for (food in SeedFoods.all) insertFoodRow(db, food)
        val plan = DailyPlan.DEFAULT
        db.insertOrThrow(
            "plan", null,
            ContentValues().apply {
                put("id", 1)
                put("kcal", plan.kcal)
                put("protein", plan.proteinG)
                put("carbs", plan.carbsG)
                put("fat", plan.fatG)
            }
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // Sodium was not captured before v0.6. Preserve every food/entry and backfill the
            // read-only built-in references; legacy custom foods/entries keep the neutral 0 mg.
            db.execSQL("ALTER TABLE foods ADD COLUMN sodium REAL NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE entries ADD COLUMN unit_sodium REAL NOT NULL DEFAULT 0")
            for (food in SeedFoods.all) {
                val values = ContentValues().apply { put("sodium", food.unit.sodiumMg) }
                db.update("foods", values, "built_in_key = ?", arrayOf(food.builtInKey))
            }
        }
    }

    private fun insertFoodRow(db: SQLiteDatabase, food: Food): Long =
        db.insertOrThrow("foods", null, foodValues(food).apply { put("built_in_key", food.builtInKey) })

    private fun foodValues(food: Food): ContentValues = ContentValues().apply {
        put("name", food.name)
        put("serving", food.serving)
        put("kcal", food.unit.kcal)
        put("protein", food.unit.proteinG)
        put("carbs", food.unit.carbsG)
        put("fat", food.unit.fatG)
        put("sodium", food.unit.sodiumMg)
    }

    private fun foodFromCursor(c: Cursor): Food = Food(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        builtInKey = c.getString(c.getColumnIndexOrThrow("built_in_key")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        serving = c.getString(c.getColumnIndexOrThrow("serving")),
        unit = Nutrition(
            kcal = c.getDouble(c.getColumnIndexOrThrow("kcal")),
            proteinG = c.getDouble(c.getColumnIndexOrThrow("protein")),
            carbsG = c.getDouble(c.getColumnIndexOrThrow("carbs")),
            fatG = c.getDouble(c.getColumnIndexOrThrow("fat")),
            sodiumMg = c.getDouble(c.getColumnIndexOrThrow("sodium"))
        )
    )

    fun foods(): List<Food> {
        val out = ArrayList<Food>()
        readableDatabase.query(
            "foods", null, null, null, null, null,
            "CASE WHEN built_in_key IS NULL THEN 1 ELSE 0 END, id"
        ).use { c ->
            while (c.moveToNext()) out.add(foodFromCursor(c))
        }
        return out
    }

    fun foodById(id: Long): Food? {
        readableDatabase.query("foods", null, "id = ?", arrayOf(id.toString()), null, null, null).use { c ->
            return if (c.moveToFirst()) foodFromCursor(c) else null
        }
    }

    /** Inserts a new custom food or updates one; built-in definitions are read-only. */
    fun saveCustomFood(food: Food): Long {
        require(food.builtInKey == null) { "Built-in foods are read-only" }
        require(food.name.isNotBlank() && food.serving.isNotBlank()) { "Food text is required" }
        val values = foodValues(food)
        if (food.id == 0L) {
            val id = writableDatabase.insertOrThrow("foods", null, values.apply { putNull("built_in_key") })
            return id
        }
        val changed = writableDatabase.update(
            "foods", values, "id = ? AND built_in_key IS NULL", arrayOf(food.id.toString())
        )
        require(changed == 1) { "Custom food does not exist" }
        return food.id
    }

    /** Deletes only a custom food. Logged entries intentionally keep their snapshot. */
    fun deleteCustomFood(id: Long): Int =
        writableDatabase.delete("foods", "id = ? AND built_in_key IS NULL", arrayOf(id.toString()))

    private fun entryValues(e: IntakeEntry): ContentValues = ContentValues().apply {
        put("epoch_day", e.epochDay)
        put("meal", e.meal.key)
        if (e.foodId == null) putNull("food_id") else put("food_id", e.foodId)
        if (e.foodKey == null) putNull("food_key") else put("food_key", e.foodKey)
        put("food_name", e.foodName)
        put("serving", e.serving)
        put("quantity", e.quantity)
        put("unit_kcal", e.unit.kcal)
        put("unit_protein", e.unit.proteinG)
        put("unit_carbs", e.unit.carbsG)
        put("unit_fat", e.unit.fatG)
        put("unit_sodium", e.unit.sodiumMg)
        put("created_at", e.createdAt)
    }

    private fun entryFromCursor(c: Cursor): IntakeEntry {
        val foodIdIndex = c.getColumnIndexOrThrow("food_id")
        val foodId = if (c.isNull(foodIdIndex)) null else c.getLong(foodIdIndex)
        return IntakeEntry(
            id = c.getLong(c.getColumnIndexOrThrow("id")),
            epochDay = c.getLong(c.getColumnIndexOrThrow("epoch_day")),
            meal = Meal.fromKey(c.getString(c.getColumnIndexOrThrow("meal"))) ?: Meal.SNACK,
            foodId = foodId,
            foodKey = c.getString(c.getColumnIndexOrThrow("food_key")),
            foodName = c.getString(c.getColumnIndexOrThrow("food_name")),
            serving = c.getString(c.getColumnIndexOrThrow("serving")),
            quantity = c.getDouble(c.getColumnIndexOrThrow("quantity")),
            unit = Nutrition(
                kcal = c.getDouble(c.getColumnIndexOrThrow("unit_kcal")),
                proteinG = c.getDouble(c.getColumnIndexOrThrow("unit_protein")),
                carbsG = c.getDouble(c.getColumnIndexOrThrow("unit_carbs")),
                fatG = c.getDouble(c.getColumnIndexOrThrow("unit_fat")),
                sodiumMg = c.getDouble(c.getColumnIndexOrThrow("unit_sodium"))
            ),
            createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
        )
    }

    fun entriesForDay(epochDay: Long): List<IntakeEntry> {
        val out = ArrayList<IntakeEntry>()
        readableDatabase.query(
            "entries", null, "epoch_day = ?", arrayOf(epochDay.toString()),
            null, null, "created_at ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) out.add(entryFromCursor(c))
        }
        return out
    }

    /** All logged snapshots, used only for the AI import duplicate hint and local previews. */
    fun allEntries(): List<IntakeEntry> {
        val out = ArrayList<IntakeEntry>()
        readableDatabase.query(
            "entries", null, null, null, null, null, "epoch_day ASC, created_at ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) out.add(entryFromCursor(c))
        }
        return out
    }

    fun entryById(id: Long): IntakeEntry? {
        readableDatabase.query("entries", null, "id = ?", arrayOf(id.toString()), null, null, null).use { c ->
            return if (c.moveToFirst()) entryFromCursor(c) else null
        }
    }

    /** Inserts when id == 0, otherwise replaces the existing row; returns the row id. */
    fun saveEntry(entry: IntakeEntry): Long {
        val values = entryValues(entry)
        if (entry.id == 0L) {
            val stamp = if (entry.createdAt != 0L) entry.createdAt else System.currentTimeMillis()
            values.put("created_at", stamp)
            return writableDatabase.insertOrThrow("entries", null, values)
        }
        val changed = writableDatabase.update(
            "entries", values, "id = ?", arrayOf(entry.id.toString())
        )
        require(changed == 1) { "Entry does not exist" }
        return entry.id
    }

    /**
     * Inserts a validated AI batch in one transaction. Any SQLite failure rolls back the whole
     * batch; rows keep their explicit per-row order via monotonically increasing timestamps.
     */
    fun insertEntries(entries: List<IntakeEntry>): Int {
        if (entries.isEmpty()) return 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            val stamp = System.currentTimeMillis()
            entries.forEachIndexed { i, entry ->
                val values = entryValues(entry.copy(id = 0L))
                values.put("created_at", if (entry.createdAt != 0L) entry.createdAt else stamp + i)
                db.insertOrThrow("entries", null, values)
            }
            db.setTransactionSuccessful()
            return entries.size
        } finally {
            db.endTransaction()
        }
    }

    fun deleteEntry(id: Long): Int =
        writableDatabase.delete("entries", "id = ?", arrayOf(id.toString()))

    fun loadPlan(): DailyPlan {
        readableDatabase.query("plan", null, "id = 1", null, null, null, null).use { c ->
            if (c.moveToFirst()) return DailyPlan(
                kcal = c.getInt(c.getColumnIndexOrThrow("kcal")),
                proteinG = c.getDouble(c.getColumnIndexOrThrow("protein")),
                carbsG = c.getDouble(c.getColumnIndexOrThrow("carbs")),
                fatG = c.getDouble(c.getColumnIndexOrThrow("fat"))
            )
        }
        return DailyPlan.DEFAULT
    }

    fun savePlan(plan: DailyPlan) {
        val values = ContentValues().apply {
            put("id", 1)
            put("kcal", plan.kcal)
            put("protein", plan.proteinG)
            put("carbs", plan.carbsG)
            put("fat", plan.fatG)
        }
        writableDatabase.insertWithOnConflict("plan", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    companion object {
        private const val DB_NAME = "kioku-intake.db"
        private const val DB_VERSION = 2
    }
}

/** Tiny SharedPreferences wrapper for appearance and language choices. */
class IntakeSettings(context: Context) {
    private val prefs = context.getSharedPreferences("kioku-intake", Context.MODE_PRIVATE)

    var themeId: String
        get() = ThemePreset.of(prefs.getString(AppearanceRules.KEY_THEME, ThemePreset.DEFAULT.id)).id
        set(value) = prefs.edit().putString(AppearanceRules.KEY_THEME, value).apply()

    var dynamicEnabled: Boolean
        get() = prefs.getBoolean(AppearanceRules.KEY_DYNAMIC, true)
        set(value) = prefs.edit().putBoolean(AppearanceRules.KEY_DYNAMIC, value).apply()

    var colorMode: ColorMode
        get() = ColorMode.of(prefs.getString(AppearanceRules.KEY_COLOR_MODE, ColorMode.SYSTEM.key))
        set(value) = prefs.edit().putString(AppearanceRules.KEY_COLOR_MODE, value.key).apply()

    var amoled: Boolean
        get() = prefs.getBoolean(AppearanceRules.KEY_AMOLED, false)
        set(value) = prefs.edit().putBoolean(AppearanceRules.KEY_AMOLED, value).apply()

    /** "system", "zh" or "en". */
    var language: String
        get() = prefs.getString("language", "system") ?: "system"
        set(value) = prefs.edit().putString("language", value).apply()

    fun resolveLanguage(systemTag: String) {
        val chosen = language
        L.setLanguage(
            when (chosen) {
                "en" -> "en"
                "zh" -> "zh"
                else -> if (systemTag.lowercase().startsWith("zh")) "zh" else "en"
            }
        )
    }
}

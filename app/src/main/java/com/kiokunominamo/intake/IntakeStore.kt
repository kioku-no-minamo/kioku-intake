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
                "sodium REAL NOT NULL DEFAULT 0," +
                "archived INTEGER NOT NULL DEFAULT 0)"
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
                "created_at INTEGER NOT NULL," +
                "note TEXT NOT NULL DEFAULT ''," +
                "eaten_minute INTEGER," +
                "estimated INTEGER NOT NULL DEFAULT 0," +
                "sodium_known INTEGER NOT NULL DEFAULT 1)"
        )
        db.execSQL("CREATE INDEX idx_entries_day ON entries(epoch_day)")
        db.execSQL(
            "CREATE TABLE food_barcodes (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "food_id INTEGER NOT NULL," +
                "code TEXT NOT NULL UNIQUE," +
                "format TEXT NOT NULL," +
                "created_at INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX idx_barcodes_food ON food_barcodes(food_id)")
        db.execSQL(
            "CREATE TABLE food_units (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "food_id INTEGER NOT NULL," +
                "label TEXT NOT NULL," +
                "amount REAL NOT NULL," +
                "unit TEXT NOT NULL," +
                "sort_order INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_food_units_food ON food_units(food_id)")
        db.execSQL(
            "CREATE TABLE meal_templates (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "name TEXT NOT NULL," +
                "created_at INTEGER NOT NULL," +
                "updated_at INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE meal_template_items (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "template_id INTEGER NOT NULL," +
                "food_id INTEGER NOT NULL," +
                "quantity REAL NOT NULL," +
                "sort_order INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_template_items_template ON meal_template_items(template_id)")
        db.execSQL(
            "CREATE TABLE body_logs (" +
                "epoch_day INTEGER PRIMARY KEY," +
                "weight_kg REAL," +
                "water_ml REAL)"
        )
        db.execSQL(
            "CREATE TABLE plan (" +
                "id INTEGER PRIMARY KEY CHECK(id = 1)," +
                "kcal INTEGER NOT NULL," +
                "protein REAL NOT NULL," +
                "carbs REAL NOT NULL," +
                "fat REAL NOT NULL," +
                "sodium_mg REAL)"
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
                if (plan.sodiumLimitMg == null) putNull("sodium_mg") else put("sodium_mg", plan.sodiumLimitMg)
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
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE foods ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE plan ADD COLUMN sodium_mg REAL")
            db.execSQL(
                "CREATE TABLE food_barcodes (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "food_id INTEGER NOT NULL," +
                    "code TEXT NOT NULL UNIQUE," +
                    "format TEXT NOT NULL," +
                    "created_at INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX idx_barcodes_food ON food_barcodes(food_id)")
            db.execSQL(
                "CREATE TABLE food_units (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "food_id INTEGER NOT NULL," +
                    "label TEXT NOT NULL," +
                    "amount REAL NOT NULL," +
                    "unit TEXT NOT NULL," +
                    "sort_order INTEGER NOT NULL DEFAULT 0)"
            )
            db.execSQL("CREATE INDEX idx_food_units_food ON food_units(food_id)")
        }
        if (oldVersion < 4) {
            db.execSQL(
                "CREATE TABLE meal_templates (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "name TEXT NOT NULL," +
                    "created_at INTEGER NOT NULL," +
                    "updated_at INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE meal_template_items (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "template_id INTEGER NOT NULL," +
                    "food_id INTEGER NOT NULL," +
                    "quantity REAL NOT NULL," +
                    "sort_order INTEGER NOT NULL DEFAULT 0)"
            )
            db.execSQL("CREATE INDEX idx_template_items_template ON meal_template_items(template_id)")
            db.execSQL(
                "CREATE TABLE body_logs (" +
                    "epoch_day INTEGER PRIMARY KEY," +
                    "weight_kg REAL," +
                    "water_ml REAL)"
            )
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE entries ADD COLUMN note TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE entries ADD COLUMN eaten_minute INTEGER")
            db.execSQL("ALTER TABLE entries ADD COLUMN estimated INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE entries ADD COLUMN sodium_known INTEGER NOT NULL DEFAULT 1")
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
        put("archived", if (food.archived) 1 else 0)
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
        ),
        archived = c.getInt(c.getColumnIndexOrThrow("archived")) != 0
    )

    fun foods(includeArchived: Boolean = false): List<Food> {
        val out = ArrayList<Food>()
        readableDatabase.query(
            "foods", null, if (includeArchived) null else "archived = 0", null, null, null,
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
    /** Soft-archives a custom food: hidden from the library, history/backup links stay intact. */
    fun deleteCustomFood(id: Long): Int = writableDatabase.update(
        "foods",
        ContentValues().apply { put("archived", 1) },
        "id = ? AND built_in_key IS NULL AND archived = 0",
        arrayOf(id.toString())
    )

    fun barcodesForFood(foodId: Long): List<FoodBarcode> {
        val out = ArrayList<FoodBarcode>()
        readableDatabase.query(
            "food_barcodes", null, "food_id = ?", arrayOf(foodId.toString()),
            null, null, "created_at ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) out.add(
                FoodBarcode(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    foodId = c.getLong(c.getColumnIndexOrThrow("food_id")),
                    code = c.getString(c.getColumnIndexOrThrow("code")),
                    format = c.getString(c.getColumnIndexOrThrow("format")),
                    createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                )
            )
        }
        return out
    }

    /** Looks up an active food by exact product barcode; archived foods are not matched. */
    fun foodForBarcode(code: String): Food? {
        val clean = code.trim()
        if (clean.isEmpty()) return null
        readableDatabase.rawQuery(
            "SELECT f.* FROM foods f JOIN food_barcodes b ON b.food_id = f.id " +
                "WHERE b.code = ? AND f.archived = 0 LIMIT 1",
            arrayOf(clean)
        ).use { c -> return if (c.moveToFirst()) foodFromCursor(c) else null }
    }

    /** Binds a barcode to a food; one code belongs to exactly one active food, one food has many. */
    fun bindBarcode(foodId: Long, code: String, format: String): BarcodeBindResult {
        val clean = code.trim()
        val food = foodById(foodId)
        if (clean.isEmpty() || clean.length > 64 || food == null || food.archived) {
            return BarcodeBindResult.FoodMissing
        }
        val existing = readableDatabase.query(
            "food_barcodes", null, "code = ?", arrayOf(clean), null, null, null
        ).use { c ->
            if (c.moveToFirst()) FoodBarcode(
                id = c.getLong(c.getColumnIndexOrThrow("id")),
                foodId = c.getLong(c.getColumnIndexOrThrow("food_id")),
                code = c.getString(c.getColumnIndexOrThrow("code")),
                format = c.getString(c.getColumnIndexOrThrow("format")),
                createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
            ) else null
        }
        if (existing != null) {
            return if (existing.foodId == foodId) BarcodeBindResult.AlreadyOnFood(existing)
            else BarcodeBindResult.Conflict(foodById(existing.foodId)?.name.orEmpty())
        }
        val stamp = System.currentTimeMillis()
        val id = writableDatabase.insertOrThrow(
            "food_barcodes", null,
            ContentValues().apply {
                put("food_id", foodId)
                put("code", clean)
                put("format", format.trim().take(32))
                put("created_at", stamp)
            }
        )
        return BarcodeBindResult.Bound(FoodBarcode(id, foodId, clean, format.trim().take(32), stamp))
    }

    fun deleteBarcode(id: Long): Int = writableDatabase.delete("food_barcodes", "id = ?", arrayOf(id.toString()))

    fun foodUnits(foodId: Long): List<FoodUnit> {
        val out = ArrayList<FoodUnit>()
        readableDatabase.query(
            "food_units", null, "food_id = ?", arrayOf(foodId.toString()),
            null, null, "sort_order ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) out.add(
                FoodUnit(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    foodId = c.getLong(c.getColumnIndexOrThrow("food_id")),
                    label = c.getString(c.getColumnIndexOrThrow("label")),
                    amount = c.getDouble(c.getColumnIndexOrThrow("amount")),
                    unit = c.getString(c.getColumnIndexOrThrow("unit")),
                    sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order"))
                )
            )
        }
        return out
    }

    fun addFoodUnit(unit: FoodUnit): Long {
        if (foodById(unit.foodId) == null) throw IllegalArgumentException("Food does not exist")
        val order = if (unit.sortOrder > 0) unit.sortOrder else {
            var next = 1
            readableDatabase.rawQuery(
                "SELECT COALESCE(MAX(sort_order), 0) FROM food_units WHERE food_id = ?",
                arrayOf(unit.foodId.toString())
            ).use { c -> if (c.moveToFirst()) next = c.getInt(0) + 1 }
            next
        }
        return writableDatabase.insertOrThrow(
            "food_units", null,
            ContentValues().apply {
                put("food_id", unit.foodId)
                put("label", unit.label)
                put("amount", unit.amount)
                put("unit", unit.unit)
                put("sort_order", order)
            }
        )
    }

    fun deleteFoodUnit(id: Long): Int = writableDatabase.delete("food_units", "id = ?", arrayOf(id.toString()))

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
        put("note", e.note)
        if (e.eatenMinute == null) putNull("eaten_minute") else put("eaten_minute", e.eatenMinute)
        put("estimated", if (e.estimated) 1 else 0)
        put("sodium_known", if (e.sodiumKnown) 1 else 0)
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
            createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
            note = c.getString(c.getColumnIndexOrThrow("note")),
            eatenMinute = c.getColumnIndexOrThrow("eaten_minute").let { idx ->
                if (c.isNull(idx)) null else c.getInt(idx)
            },
            estimated = c.getInt(c.getColumnIndexOrThrow("estimated")) != 0,
            sodiumKnown = c.getInt(c.getColumnIndexOrThrow("sodium_known")) != 0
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

    fun allBarcodes(): List<FoodBarcode> {
        val out = ArrayList<FoodBarcode>()
        readableDatabase.query(
            "food_barcodes", null, null, null, null, null, "food_id ASC, created_at ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) out.add(
                FoodBarcode(
                    c.getLong(c.getColumnIndexOrThrow("id")),
                    c.getLong(c.getColumnIndexOrThrow("food_id")),
                    c.getString(c.getColumnIndexOrThrow("code")),
                    c.getString(c.getColumnIndexOrThrow("format")),
                    c.getLong(c.getColumnIndexOrThrow("created_at"))
                )
            )
        }
        return out
    }

    fun allFoodUnits(): List<FoodUnit> {
        val out = ArrayList<FoodUnit>()
        readableDatabase.query(
            "food_units", null, null, null, null, null, "food_id ASC, sort_order ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) out.add(
                FoodUnit(
                    c.getLong(c.getColumnIndexOrThrow("id")),
                    c.getLong(c.getColumnIndexOrThrow("food_id")),
                    c.getString(c.getColumnIndexOrThrow("label")),
                    c.getDouble(c.getColumnIndexOrThrow("amount")),
                    c.getString(c.getColumnIndexOrThrow("unit")),
                    c.getInt(c.getColumnIndexOrThrow("sort_order"))
                )
            )
        }
        return out
    }

    private fun templateItems(templateId: Long): List<MealTemplateItem> {
        val out = ArrayList<MealTemplateItem>()
        readableDatabase.query(
            "meal_template_items", null, "template_id = ?", arrayOf(templateId.toString()),
            null, null, "sort_order ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) out.add(
                MealTemplateItem(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    templateId = c.getLong(c.getColumnIndexOrThrow("template_id")),
                    foodId = c.getLong(c.getColumnIndexOrThrow("food_id")),
                    quantity = c.getDouble(c.getColumnIndexOrThrow("quantity")),
                    sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order"))
                )
            )
        }
        return out
    }

    fun templates(): List<MealTemplate> {
        val out = ArrayList<MealTemplate>()
        readableDatabase.query(
            "meal_templates", null, null, null, null, null, "updated_at DESC, id DESC"
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(c.getColumnIndexOrThrow("id"))
                out.add(
                    MealTemplate(
                        id = id,
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        items = templateItems(id),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
                        updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"))
                    )
                )
            }
        }
        return out
    }

    fun templateById(id: Long): MealTemplate? =
        templates().firstOrNull { it.id == id }

    fun saveTemplate(template: MealTemplate): Long {
        require(template.name.isNotBlank() && template.items.isNotEmpty()) { "Template name and items are required" }
        for (item in template.items) require(foodById(item.foodId) != null) { "Template food does not exist" }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            val templateId: Long
            if (template.id == 0L) {
                templateId = db.insertOrThrow(
                    "meal_templates", null,
                    ContentValues().apply {
                        put("name", template.name.trim())
                        put("created_at", if (template.createdAt != 0L) template.createdAt else now)
                        put("updated_at", now)
                    }
                )
            } else {
                val values = ContentValues().apply {
                    put("name", template.name.trim())
                    put("updated_at", now)
                }
                val changed = db.update(
                    "meal_templates", values, "id = ?", arrayOf(template.id.toString())
                )
                require(changed == 1) { "Template does not exist" }
                templateId = template.id
                db.delete("meal_template_items", "template_id = ?", arrayOf(templateId.toString()))
            }
            for ((index, item) in template.items.withIndex()) {
                db.insertOrThrow(
                    "meal_template_items", null,
                    ContentValues().apply {
                        put("template_id", templateId)
                        put("food_id", item.foodId)
                        put("quantity", item.quantity)
                        put("sort_order", index + 1)
                    }
                )
            }
            db.setTransactionSuccessful()
            return templateId
        } finally {
            db.endTransaction()
        }
    }

    fun deleteTemplate(id: Long): Int {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("meal_template_items", "template_id = ?", arrayOf(id.toString()))
            val n = db.delete("meal_templates", "id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
            return n
        } finally {
            db.endTransaction()
        }
    }

    fun bodyLog(epochDay: Long): BodyLog? {
        readableDatabase.query(
            "body_logs", null, "epoch_day = ?", arrayOf(epochDay.toString()), null, null, null
        ).use { c ->
            if (!c.moveToFirst()) return null
            val wi = c.getColumnIndexOrThrow("weight_kg")
            val ti = c.getColumnIndexOrThrow("water_ml")
            return BodyLog(
                epochDay = epochDay,
                weightKg = if (c.isNull(wi)) null else c.getDouble(wi),
                waterMl = if (c.isNull(ti)) null else c.getDouble(ti)
            )
        }
    }

    fun bodyLogs(fromDay: Long, toDay: Long): List<BodyLog> {
        val out = ArrayList<BodyLog>()
        readableDatabase.query(
            "body_logs", null, "epoch_day >= ? AND epoch_day <= ?",
            arrayOf(fromDay.toString(), toDay.toString()), null, null, "epoch_day ASC"
        ).use { c ->
            while (c.moveToNext()) {
                val wi = c.getColumnIndexOrThrow("weight_kg")
                val ti = c.getColumnIndexOrThrow("water_ml")
                out.add(
                    BodyLog(
                        epochDay = c.getLong(c.getColumnIndexOrThrow("epoch_day")),
                        weightKg = if (c.isNull(wi)) null else c.getDouble(wi),
                        waterMl = if (c.isNull(ti)) null else c.getDouble(ti)
                    )
                )
            }
        }
        return out
    }

    fun saveBodyLog(log: BodyLog) {
        if (log.weightKg == null && log.waterMl == null) {
            writableDatabase.delete("body_logs", "epoch_day = ?", arrayOf(log.epochDay.toString()))
            return
        }
        writableDatabase.insertWithOnConflict(
            "body_logs", null,
            ContentValues().apply {
                put("epoch_day", log.epochDay)
                if (log.weightKg == null) putNull("weight_kg") else put("weight_kg", log.weightKg)
                if (log.waterMl == null) putNull("water_ml") else put("water_ml", log.waterMl)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun allBodyLogs(): List<BodyLog> = bodyLogs(Long.MIN_VALUE, Long.MAX_VALUE)

    /** Everything needed for a portable JSON backup, including archived foods and snapshot rows. */
    fun backupPayload(appVersion: String, exportedAt: String): BackupPayload = BackupPayload(
        schemaVersion = BackupCodec.SCHEMA_VERSION,
        exportedAt = exportedAt,
        appVersion = appVersion,
        plan = loadPlan(),
        foods = foods(includeArchived = true),
        barcodes = allBarcodes(),
        units = allFoodUnits(),
        entries = allEntries(),
        templates = templates(),
        bodyLogs = allBodyLogs()
    )

    /**
     * Replaces the whole local database with a validated backup in one transaction.
     * Any SQLite failure rolls the transaction back and leaves the previous data untouched.
     */
    fun replaceAll(payload: BackupPayload) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("entries", null, null)
            db.delete("meal_template_items", null, null)
            db.delete("meal_templates", null, null)
            db.delete("body_logs", null, null)
            db.delete("food_barcodes", null, null)
            db.delete("food_units", null, null)
            db.delete("foods", null, null)
            db.delete("plan", null, null)
            for (food in payload.foods) {
                val values = foodValues(food).apply {
                    put("id", food.id)
                    if (food.builtInKey == null) putNull("built_in_key")
                    else put("built_in_key", food.builtInKey)
                }
                db.insertOrThrow("foods", null, values)
            }
            for (b in payload.barcodes) {
                db.insertOrThrow(
                    "food_barcodes", null,
                    ContentValues().apply {
                        put("id", b.id)
                        put("food_id", b.foodId)
                        put("code", b.code)
                        put("format", b.format)
                        put("created_at", b.createdAt)
                    }
                )
            }
            for (u in payload.units) {
                db.insertOrThrow(
                    "food_units", null,
                    ContentValues().apply {
                        put("id", u.id)
                        put("food_id", u.foodId)
                        put("label", u.label)
                        put("amount", u.amount)
                        put("unit", u.unit)
                        put("sort_order", u.sortOrder)
                    }
                )
            }
            for (e in payload.entries) {
                val values = entryValues(e).apply { put("id", e.id) }
                db.insertOrThrow("entries", null, values)
            }
            for (template in payload.templates) {
                val tid = template.id
                db.insertOrThrow(
                    "meal_templates", null,
                    ContentValues().apply {
                        put("id", tid)
                        put("name", template.name)
                        put("created_at", template.createdAt)
                        put("updated_at", template.updatedAt)
                    }
                )
                for ((index, item) in template.items.withIndex()) {
                    db.insertOrThrow(
                        "meal_template_items", null,
                        ContentValues().apply {
                            put("id", if (item.id > 0) item.id else 0)
                            put("template_id", tid)
                            put("food_id", item.foodId)
                            put("quantity", item.quantity)
                            put("sort_order", if (item.sortOrder != 0) item.sortOrder else index + 1)
                        }
                    )
                }
            }
            for (log in payload.bodyLogs) {
                db.insertOrThrow(
                    "body_logs", null,
                    ContentValues().apply {
                        put("epoch_day", log.epochDay)
                        if (log.weightKg == null) putNull("weight_kg") else put("weight_kg", log.weightKg)
                        if (log.waterMl == null) putNull("water_ml") else put("water_ml", log.waterMl)
                    }
                )
            }
            val plan = payload.plan
            db.insertOrThrow(
                "plan", null,
                ContentValues().apply {
                    put("id", 1)
                    put("kcal", plan.kcal)
                    put("protein", plan.proteinG)
                    put("carbs", plan.carbsG)
                    put("fat", plan.fatG)
                    if (plan.sodiumLimitMg == null) putNull("sodium_mg")
                    else put("sodium_mg", plan.sodiumLimitMg)
                }
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun loadPlan(): DailyPlan {
        readableDatabase.query("plan", null, "id = 1", null, null, null, null).use { c ->
            if (c.moveToFirst()) return DailyPlan(
                kcal = c.getInt(c.getColumnIndexOrThrow("kcal")),
                proteinG = c.getDouble(c.getColumnIndexOrThrow("protein")),
                carbsG = c.getDouble(c.getColumnIndexOrThrow("carbs")),
                fatG = c.getDouble(c.getColumnIndexOrThrow("fat")),
                sodiumLimitMg = c.getColumnIndexOrThrow("sodium_mg").let { idx ->
                    if (c.isNull(idx)) null else c.getDouble(idx)
                }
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
            if (plan.sodiumLimitMg == null) putNull("sodium_mg") else put("sodium_mg", plan.sodiumLimitMg)
        }
        writableDatabase.insertWithOnConflict("plan", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    companion object {
        private const val DB_NAME = "kioku-intake.db"
        private const val DB_VERSION = 5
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

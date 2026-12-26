package com.kiokunominamo.intake

import android.graphics.Color
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.StateLayer
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha

internal fun MainActivity.buildEditorPage(): View {
    val (scroll, col) = pageScroll()
    val editing = editorEntryId != null

    val topRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    topRow.addView(
        iconButton(R.drawable.ic_back, L.t("a11y_back"), c.onSurface) {
            screen = Screen.TODAY
            render(true)
        },
        LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
    )
    topRow.addView(
        txt(
            L.t(if (editing) "edit_intake" else "new_intake"),
            TypeRole.HeadlineSmall.size,
            c.onSurface,
            heavy = true
        ),
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
    )
    col.addView(topRow, margin(bottom = Space.m))

    val food = editorFood
    val previewState = Nutrition.ZERO
    val hero = FrameLayout(this).apply {
        background = roundBgCorners(
            c.primaryContainer,
            floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
        )
        clipToOutline = true
        outlineProvider = ViewOutlineProvider.BACKGROUND
    }
    val heroBody = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(Space.xl), dp(Space.l + Space.xs), dp(Space.xl), dp(Space.xl))
    }
    heroBody.addView(
        txt(L.t("this_intake"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true)
    )
    heroBody.addView(
        txt(
            if (food != null) L.foodName(food.builtInKey, food.name) else L.t("choose_food"),
            TypeRole.BodyLarge.size,
            c.onPrimaryContainer,
            medium = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    val amountRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = true
    }
    val previewAmount = txt(
        fmtKcal(previewState.kcal),
        TypeRole.DisplayMedium.size,
        c.onPrimaryContainer,
        heavy = true
    ).apply {
        maxLines = 1
        maxWidth = resources.displayMetrics.widthPixels - dp(
            Space.xl * 2 + Space.xxl * 2 + Size.heroOrb + Space.m + Space.xl
        )
        setAutoSizeTextTypeUniformWithPresetSizes(
            intArrayOf(TypeRole.HeadlineSmall.size.toInt(), TypeRole.DisplaySmall.size.toInt(), TypeRole.DisplayMedium.size.toInt()),
            TypedValue.COMPLEX_UNIT_SP
        )
    }
    amountRow.addView(previewAmount, LinearLayout.LayoutParams(WRAP, WRAP))
    amountRow.addView(
        txt(L.t("kcal_unit"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true).apply {
            setPadding(dp(Space.s), 0, 0, 0)
        }
    )
    heroBody.addView(
        amountRow,
        LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(Space.s)
            marginEnd = dp(Size.heroOrb + Space.m)
        }
    )
    val previewMacros = txt(
        "",
        TypeRole.BodyMedium.size,
        c.onPrimaryContainer,
        medium = true
    ).apply { visibility = if (food == null) View.GONE else View.VISIBLE }
    heroBody.addView(
        previewMacros,
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    hero.addView(heroBody, FrameLayout.LayoutParams(MATCH, WRAP))
    val orb = ImageView(this).apply {
        setImageResource(R.drawable.brand_kioku_mark)
        setColorFilter(c.onPrimaryContainer)
        val p = dp(Space.l)
        setPadding(p, p, p, p)
        background = roundBg(withAlpha(c.onPrimaryContainer, 0.10f), Shape.FULL)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    hero.addView(
        orb,
        FrameLayout.LayoutParams(dp(Size.heroOrb), dp(Size.heroOrb), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(Space.l)
            marginEnd = dp(Space.xl)
        }
    )
    col.addView(hero, margin(bottom = Space.sectionGap))

    fun refreshPreview() {
        val activeFood = editorFood
        val qty = IntakeRules.parseQuantity(editorQuantity)
        val preview = if (activeFood != null && qty != null) activeFood.unit.scaled(qty) else Nutrition.ZERO
        previewAmount.text = fmtKcal(preview.kcal)
        previewMacros.text = if (activeFood == null) "" else {
            if (editorSodiumKnown) L.t(
                "per_serving_nutrients_format",
                fmtGrams(preview.proteinG), fmtGrams(preview.carbsG), fmtGrams(preview.fatG),
                fmtGrams(preview.sodiumMg)
            ) else L.t(
                "per_serving_nutrients_unknown_sodium_format",
                fmtGrams(preview.proteinG), fmtGrams(preview.carbsG), fmtGrams(preview.fatG)
            )
        }
        previewMacros.visibility = if (activeFood == null) View.GONE else View.VISIBLE
    }
    refreshPreview()

    // -------- Meal: connected button group --------
    col.addView(m3SectionHeader(L.t("meal"), "", c), margin(bottom = Space.m))
    col.addView(
        m3ConnectedButtonGroup(
            Meal.entries.map { L.mealLabel(it) },
            Meal.entries.indexOf(editorMeal),
            c
        ) { picked ->
            editorMeal = Meal.entries[picked]
            render(false)
        },
        margin(bottom = Space.sectionGap)
    )

    // -------- Food selection / selected summary --------
    col.addView(m3SectionHeader(L.t("food"), "", c), margin(bottom = Space.m))
    if (food != null && !editorSelectingFood) {
        val selectedCard = m3Card(c.secondaryContainer, Shape.XLPlus, Space.card + Space.xs)
        val selectedHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        selectedHead.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_check_circle)
                setColorFilter(c.onSecondaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon))
        )
        selectedHead.addView(
            txt(L.foodName(food.builtInKey, food.name), TypeRole.TitleMedium.size, c.onSecondaryContainer, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
        )
        selectedCard.addView(selectedHead)
        selectedCard.addView(
            txt(
                L.t("per_serving_format", L.foodServing(food.builtInKey, food.serving)),
                TypeRole.BodyMedium.size,
                c.onSecondaryContainer,
                medium = true
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
        selectedCard.addView(
            txt(
                if (editorSodiumKnown) L.t(
                    "per_serving_nutrients_format",
                    fmtGrams(food.unit.proteinG), fmtGrams(food.unit.carbsG), fmtGrams(food.unit.fatG),
                    fmtGrams(food.unit.sodiumMg)
                ) else L.t(
                    "per_serving_nutrients_unknown_sodium_format",
                    fmtGrams(food.unit.proteinG), fmtGrams(food.unit.carbsG), fmtGrams(food.unit.fatG)
                ),
                TypeRole.BodyMedium.size,
                c.onSecondaryContainer
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
        selectedCard.addView(
            txt(
                fmtKcal(food.unit.kcal) + " " + L.t("kcal_unit"),
                TypeRole.TitleLarge.size,
                c.onSecondaryContainer,
                heavy = true
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
        )
        if (editorSourceFoodId == null) {
            selectedCard.addView(
                txt(L.t("one_off_badge"), TypeRole.BodySmall.size, c.onSecondaryContainer, medium = true),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
        }
        col.addView(selectedCard, margin(bottom = Space.s))
        val foodActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        foodActions.addView(
            m3Button(
                L.t("edit_food_snapshot_action"), ButtonStyle.TONAL, c, R.drawable.ic_edit, fillWidth = true
            ) { openSnapshotFoodDialog() },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        foodActions.addView(
            m3Button(
                L.t("change_food"), ButtonStyle.TONAL, c, R.drawable.ic_foods, fillWidth = true
            ) {
                editorSelectingFood = true
                render(false)
            },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
        )
        col.addView(
            foodActions,
            LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.s) }
        )
    } else {
        val allFoods = store.foods()
        col.addView(
            m3Button(
                L.t("one_off_entry_action"), ButtonStyle.TONAL, c, R.drawable.ic_edit, fillWidth = true
            ) { beginOneOffFood() },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
        )
        val search = fullRoundField(
            c,
            text = editorQuery,
            hintText = L.t("search_food_hint"),
            inputType = InputType.TYPE_CLASS_TEXT
        )
        col.addView(search, margin(bottom = Space.m))
        val listHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listHost, margin(bottom = Space.s))

        fun refreshFoodChoices() {
            listHost.removeAllViews()
            val query = editorQuery.trim().lowercase()
            val filtered = allFoods.filter { f ->
                if (query.isEmpty()) true
                else L.foodName(f.builtInKey, f.name).lowercase().contains(query) ||
                    f.name.lowercase().contains(query) ||
                    L.foodServing(f.builtInKey, f.serving).lowercase().contains(query)
            }
            if (filtered.isEmpty()) {
                listHost.addView(
                    txt(L.t("no_matching_food"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                        setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
                    }
                )
                return
            }
            for ((index, item) in filtered.withIndex()) {
                val count = filtered.size
                val radii = when {
                    count == 1 -> floatArrayOf(Shape.L, Shape.L, Shape.L, Shape.L)
                    index == 0 -> floatArrayOf(Shape.L, Shape.L, Shape.XS, Shape.XS)
                    index == count - 1 -> floatArrayOf(Shape.XS, Shape.XS, Shape.L, Shape.L)
                    else -> floatArrayOf(Shape.XS, Shape.XS, Shape.XS, Shape.XS)
                }
                val isSelected = editorFood?.id != null && editorFood?.id == item.id && item.id != 0L
                val fg = if (isSelected) c.onSecondaryContainer else c.onSurface
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(Size.listRowTwoLine)
                    setPadding(dp(Space.l), dp(Space.s), dp(Space.s), dp(Space.s))
                    background = rippleBgCorners(
                        if (isSelected) c.secondaryContainer else c.surfaceContainerHigh,
                        radii,
                        withAlpha(fg, StateLayer.PRESSED)
                    )
                    isClickable = true
                    isFocusable = true
                    this.isSelected = isSelected
                    val title = L.foodName(item.builtInKey, item.name)
                    contentDescription = "$title, ${fmtKcal(item.unit.kcal)} ${L.t("kcal_unit")}"
                    setOnClickListener {
                        editorFood = item
                        editorSourceFoodId = item.id
                        editorSodiumKnown = true
                        editorSelectingFood = false
                        render(false)
                    }
                }
                val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                texts.addView(txt(L.foodName(item.builtInKey, item.name), TypeRole.BodyLarge.size, fg, medium = true))
                texts.addView(
                    txt(
                        L.foodServing(item.builtInKey, item.serving) + " · " + fmtKcal(item.unit.kcal) + " " + L.t("kcal_unit"),
                        TypeRole.BodyMedium.size,
                        if (isSelected) c.onSecondaryContainer else c.onSurfaceVariant
                    ),
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
                )
                row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
                if (isSelected) {
                    row.addView(
                        ImageView(this).apply {
                            setImageResource(R.drawable.ic_check)
                            setColorFilter(c.onSecondaryContainer)
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        },
                        LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon)).apply { marginStart = dp(Space.s) }
                    )
                }
                listHost.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    topMargin = if (index == 0) 0 else dp(2f)
                })
            }
        }
        refreshFoodChoices()
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                editorQuery = s?.toString() ?: ""
                refreshFoodChoices()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    // -------- Quantity --------
    if (food != null) {
        col.addView(m3SectionHeader(L.t("quantity"), "", c), margin(top = Space.m, bottom = Space.m))
        val qtyCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
        val servingBase = IntakeRules.scaledServingAmount(food.serving, 1.0)
        val commonUnits = if (food.id > 0L) store.foodUnits(food.id) else emptyList()
        val qtyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val qtyField = fullRoundField(
            c,
            text = editorQuantity,
            hintText = "1",
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(Space.s), 0, dp(Space.s), 0)
        }
        var syncingAmount = false
        val amountField = servingBase?.let { base ->
            fullRoundField(
                c,
                text = "",
                hintText = fmtGrams(base.value),
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            )
        }
        fun syncAmountFromQuantity() {
            val base = servingBase ?: return
            val field = amountField ?: return
            if (syncingAmount) return
            val q = IntakeRules.parseQuantity(editorQuantity)
            val text = if (q != null) fmtGrams(q * base.value) else ""
            syncingAmount = true
            field.setText(text)
            field.setSelection(text.length)
            syncingAmount = false
        }
        qtyField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                editorQuantity = s?.toString() ?: ""
                syncAmountFromQuantity()
                refreshPreview()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        amountField?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val base = servingBase ?: return
                if (syncingAmount) return
                val q = IntakeRules.quantityForAmount(s?.toString() ?: "", base.value)
                syncingAmount = true
                val text = if (q == null) "" else formatQuantity(q)
                qtyField.setText(text)
                qtyField.setSelection(text.length)
                syncingAmount = false
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        fun setQuantity(value: Double) {
            val text = formatQuantity(value)
            qtyField.setText(text)
            qtyField.setSelection(text.length)
        }
        val minus = iconButton(R.drawable.ic_remove, L.t("a11y_decrease_quantity"), c.onSurface) {
            val current = IntakeRules.parseQuantity(qtyField.text.toString()) ?: 1.0
            setQuantity(IntakeRules.adjustQuantity(current, -1))
        }
        val plus = iconButton(R.drawable.ic_add, L.t("a11y_increase_quantity"), c.onSurface) {
            val current = IntakeRules.parseQuantity(qtyField.text.toString()) ?: 1.0
            setQuantity(IntakeRules.adjustQuantity(current, 1))
        }
        qtyRow.addView(minus, LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin)))
        qtyRow.addView(qtyField, LinearLayout.LayoutParams(0, dp(Size.textField), 1f).apply { marginStart = dp(Space.s); marginEnd = dp(Space.s) })
        qtyRow.addView(plus, LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin)))
        qtyCard.addView(qtyRow, LinearLayout.LayoutParams(MATCH, WRAP))
        syncAmountFromQuantity()
        if (servingBase != null && amountField != null) {
            qtyCard.addView(
                txt(
                    L.t("amount_edit_label_format", servingBase.unit),
                    TypeRole.LabelLarge.size,
                    c.onSurfaceVariant,
                    heavy = true
                ),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
            )
            qtyCard.addView(
                amountField,
                LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
            )
            qtyCard.addView(
                txt(L.t("amount_edit_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
            )
            if (commonUnits.isNotEmpty()) {
                qtyCard.addView(
                    txt(L.t("common_units"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
                )
                val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (unit in commonUnits) {
                    val label = unit.label + " · " + fmtGrams(unit.amount) + " " + unit.unit
                    chips.addView(
                        m3InputChip(label, false, c) {
                            if (unit.unit != servingBase.unit) {
                                toast(L.t("unit_unit_mismatch"))
                            } else {
                                val q = IntakeRules.quantityForAmount(fmtGrams(unit.amount), servingBase.value)
                                if (q == null) toast(L.t("unit_apply_failed")) else setQuantity(q)
                            }
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(Space.xs) }
                    )
                }
                val chipScroll = HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(chips, FrameLayout.LayoutParams(WRAP, WRAP))
                }
                qtyCard.addView(
                    chipScroll,
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
                )
            }
            qtyCard.addView(
                m3Button(L.t("manage_units"), ButtonStyle.TEXT, c, R.drawable.ic_edit) {
                    openFoodUnitsDialog(food, servingBase.unit)
                },
                LinearLayout.LayoutParams(WRAP, WRAP).apply {
                    gravity = Gravity.END
                    topMargin = dp(Space.xs)
                }
            )
        }
        col.addView(qtyCard, margin(bottom = Space.m))
    }

    // -------- Optional note + optional eating time --------
    if (food != null) {
        col.addView(m3SectionHeader(L.t("more_details"), "", c), margin(bottom = Space.m))
        val moreCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
        val noteField = fullRoundField(
            c, editorNote, L.t("note_hint"), InputType.TYPE_CLASS_TEXT
        )
        noteField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                editorNote = s?.toString() ?: ""
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        moreCard.addView(
            txt(L.t("note_label"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true)
        )
        moreCard.addView(
            noteField,
            LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
        )
        val timeField = fullRoundField(
            c, editorEatenMinute, L.t("eaten_time_hint"), InputType.TYPE_CLASS_TEXT
        )
        timeField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                editorEatenMinute = s?.toString() ?: ""
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        moreCard.addView(
            txt(L.t("eaten_time_label"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
        )
        moreCard.addView(
            timeField,
            LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
        )
        moreCard.addView(
            txt(L.t("eaten_time_help"), TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
        col.addView(moreCard, margin(bottom = Space.m))
    }

    val errorView = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
        visibility = View.GONE
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(Space.s), dp(Space.s), dp(Space.s), dp(Space.s))
    }
    col.addView(errorView, margin(top = Space.s))

    fun showError(message: String) {
        errorView.text = message
        errorView.visibility = View.VISIBLE
    }

    fun saveCurrent(addToLibrary: Boolean) {
        val chosenFood = editorFood
        if (chosenFood == null) {
            showError(L.t("error_choose_food"))
            return
        }
        val qty = IntakeRules.parseQuantity(editorQuantity)
        if (qty == null) {
            showError(L.t("error_invalid_quantity"))
            return
        }
        val noteResult = IntakeRules.validateNote(editorNote)
        if (noteResult is IntakeResult.Invalid) {
            showError(intakeErrorText(noteResult.error))
            return
        }
        val timeResult = IntakeRules.parseEatenMinute(editorEatenMinute)
        if (timeResult is IntakeResult.Invalid) {
            showError(intakeErrorText(timeResult.error))
            return
        }
        val note = (noteResult as IntakeResult.Valid).value
        val eatenMinute = (timeResult as IntakeResult.Valid).value
        if (addToLibrary && !editorSodiumKnown) {
            showError(L.t("error_library_sodium_required"))
            return
        }
        val existing = editorEntryId?.let { store.entryById(it) }
        var entry = IntakeEntry(
            id = existing?.id ?: 0L,
            epochDay = existing?.epochDay ?: selectedEpochDay,
            meal = editorMeal,
            foodId = editorSourceFoodId?.takeIf { it > 0L },
            foodKey = chosenFood.builtInKey,
            foodName = chosenFood.name,
            serving = chosenFood.serving,
            quantity = qty,
            unit = chosenFood.unit,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            note = note,
            eatenMinute = eatenMinute,
            estimated = existing?.estimated ?: editorEstimated,
            sodiumKnown = editorSodiumKnown
        )
        try {
            if (addToLibrary) {
                val checked = IntakeRules.validateCustomFood(
                    chosenFood.name, chosenFood.serving,
                    formatQuantity(chosenFood.unit.kcal),
                    formatQuantity(chosenFood.unit.proteinG),
                    formatQuantity(chosenFood.unit.carbsG),
                    formatQuantity(chosenFood.unit.fatG),
                    formatQuantity(chosenFood.unit.sodiumMg)
                )
                if (checked is IntakeResult.Invalid) {
                    showError(intakeErrorText(checked.error))
                    return
                }
                val newId = store.saveCustomFood(
                    Food(
                        builtInKey = null,
                        name = chosenFood.name,
                        serving = chosenFood.serving,
                        unit = chosenFood.unit
                    )
                )
                entry = entry.copy(foodId = newId, foodKey = null)
                editorSourceFoodId = newId
            }
            store.saveEntry(entry)
            toast(L.t(if (addToLibrary) "entry_saved_library" else "entry_saved"))
            screen = Screen.TODAY
            render(true)
        } catch (e: Exception) {
            showError(e.message ?: "Invalid intake")
        }
    }
    val save = m3Button(L.t("save_intake"), ButtonStyle.FILLED, c, R.drawable.ic_check) {
        saveCurrent(addToLibrary = false)
    }
    col.addView(
        save,
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
    )
    if (food != null && editorSourceFoodId == null) {
        col.addView(
            m3Button(
                L.t("save_and_add_library"), ButtonStyle.TONAL, c, R.drawable.ic_foods, fillWidth = true
            ) { saveCurrent(addToLibrary = true) },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
        col.addView(
            txt(L.t("save_and_add_library_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
    }
    if (editing) {
        val delete = m3Button(
            L.t("delete_entry"), ButtonStyle.OUTLINED, c, R.drawable.ic_delete, danger = true
        ) {
            confirmDeleteEntry(editorEntryId ?: return@m3Button)
        }
        col.addView(
            delete,
            LinearLayout.LayoutParams(WRAP, WRAP).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(Space.m)
            }
        )
    }
    return scroll
}

/** Add/remove per-food common-unit shortcuts without changing the food's base serving. */
private fun MainActivity.openFoodUnitsDialog(food: Food, unit: String) {
    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    column.addView(
        txt(L.t("common_units_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
        LinearLayout.LayoutParams(MATCH, WRAP)
    )
    val listHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun rebuildList() {
        listHost.removeAllViews()
        val rows = store.foodUnits(food.id)
        if (rows.isEmpty()) {
            listHost.addView(
                txt(L.t("no_common_units"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
            return
        }
        for ((index, item) in rows.withIndex()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Size.touchMin)
                background = roundBg(c.surfaceContainerHigh, Shape.L)
                setPadding(dp(Space.m), 0, 0, 0)
            }
            row.addView(
                txt(
                    item.label + " = " + fmtGrams(item.amount) + " " + item.unit,
                    TypeRole.BodyLarge.size,
                    c.onSurface,
                    medium = true
                ),
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            row.addView(
                iconButton(
                    R.drawable.ic_delete,
                    L.t("unit_remove_a11y_format", item.label),
                    c.error
                ) {
                    store.deleteFoodUnit(item.id)
                    toast(L.t("unit_removed"))
                    rebuildList()
                    render(false)
                },
                LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
            )
            listHost.addView(
                row,
                LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    topMargin = if (index == 0) dp(Space.s) else dp(Space.xs)
                }
            )
        }
    }
    rebuildList()
    column.addView(listHost, LinearLayout.LayoutParams(MATCH, WRAP))
    column.addView(
        txt(
            L.t("unit_add_label_format", unit),
            TypeRole.LabelLarge.size,
            c.onSurfaceVariant,
            heavy = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
    )
    val labelField = fullRoundField(c, "", L.t("unit_label_hint"), InputType.TYPE_CLASS_TEXT)
    column.addView(
        labelField,
        LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
    )
    column.addView(
        txt(
            L.t("unit_amount_label_format", unit),
            TypeRole.LabelLarge.size,
            c.onSurfaceVariant,
            heavy = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
    )
    val amountField = fullRoundField(
        c, "", "35",
        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    )
    column.addView(
        amountField,
        LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
    )
    val error = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
        visibility = View.GONE
        setPadding(0, dp(Space.s), 0, 0)
    }
    column.addView(error, LinearLayout.LayoutParams(MATCH, WRAP))
    val scroll = ScrollView(this).apply {
        addView(column, FrameLayout.LayoutParams(MATCH, WRAP))
        isFillViewport = false
        layoutParams = LinearLayout.LayoutParams(MATCH, dp(520f))
    }
    var validated: FoodUnit? = null
    MdDialog(this, c)
        .title(L.t("manage_units"))
        .content(scroll)
        .negative(L.t("cancel"))
        .positive(L.t("add_unit_action")) {
            val value = validated ?: return@positive
            try {
                store.addFoodUnit(value)
                toast(L.t("unit_added"))
                render(false)
            } catch (e: Exception) {
                toast(L.t("unit_add_failed"))
            }
        }
        .positiveGuard {
            val result = IntakeRules.validateFoodUnit(
                food.id, labelField.text.toString(), amountField.text.toString(), unit
            )
            val duplicate = result.valueOrNull?.let { candidate ->
                store.foodUnits(food.id).any { it.label.equals(candidate.label, ignoreCase = true) }
            } == true
            when {
                result is IntakeResult.Invalid -> {
                    error.text = when (result.error) {
                        IntakeError.FOOD_UNIT_LABEL -> L.t("error_unit_label")
                        else -> L.t("error_unit_amount")
                    }
                    error.visibility = View.VISIBLE
                    validated = null
                    false
                }
                duplicate -> {
                    error.text = L.t("error_unit_duplicate")
                    error.visibility = View.VISIBLE
                    validated = null
                    false
                }
                else -> {
                    error.visibility = View.GONE
                    validated = result.valueOrNull
                    true
                }
            }
        }
        .show()
}

/** Starts a one-off intake snapshot, not a library Food row. */
private fun MainActivity.beginOneOffFood() {
    openSnapshotFoodDialog(newOneOff = true)
}

/**
 * Edits the selected intake's food snapshot (name, serving, per-serving nutrition, optional
 * sodium). Never mutates the library. For a library-linked entry the foodId stays as a
 * provenance link, but values loaded/saved here always come from the snapshot.
 */
internal fun MainActivity.openSnapshotFoodDialog(newOneOff: Boolean = false) {
    val existing = if (newOneOff) null else editorFood
    val initialDisplayName = existing?.let { L.foodName(it.builtInKey, it.name) } ?: ""
    val initialDisplayServing = existing?.let { L.foodServing(it.builtInKey, it.serving) } ?: ""
    val initialForForm = existing?.let {
        it.copy(
            id = 0L,
            name = initialDisplayName,
            serving = initialDisplayServing,
            unit = if (editorSodiumKnown) it.unit else it.unit.copy(sodiumMg = 0.0)
        )
    }
    val form = customFoodForm(initialForForm, sodiumOptional = true)
    val refs = form.tag as FormRefs
    if (existing != null && !editorSodiumKnown) refs.sodium.setText("")
    var validated: Food? = null
    var validatedKnown = true
    MdDialog(this, c)
        .title(L.t(if (newOneOff || existing == null) "one_off_food_title" else "edit_food_snapshot_title"))
        .content(form)
        .negative(L.t("cancel"))
        .positive(L.t("save")) {
            val base = validated ?: return@positive
            val keepKey = existing?.builtInKey?.takeIf { key ->
                key.isNotBlank() && base.name == initialDisplayName && base.serving == initialDisplayServing
            }
            editorFood = Food(
                id = 0L,
                builtInKey = keepKey,
                name = base.name,
                serving = base.serving,
                unit = base.unit
            )
            editorSodiumKnown = validatedKnown
            if (newOneOff) {
                editorSourceFoodId = null
                editorEstimated = false
            }
            editorSelectingFood = false
            render(false)
        }
        .positiveGuard {
            val sodiumText = refs.sodium.text.toString().trim()
            val known = sodiumText.isNotBlank()
            when (
                val result = IntakeRules.validateCustomFood(
                    refs.name.text.toString(),
                    refs.serving.text.toString(),
                    refs.kcal.text.toString(),
                    refs.protein.text.toString(),
                    refs.carbs.text.toString(),
                    refs.fat.text.toString(),
                    if (known) sodiumText else "0"
                )
            ) {
                is IntakeResult.Valid -> {
                    validated = result.value
                    validatedKnown = known
                    refs.error.visibility = View.GONE
                    true
                }
                is IntakeResult.Invalid -> {
                    validated = null
                    refs.error.text = intakeErrorText(result.error)
                    refs.error.visibility = View.VISIBLE
                    false
                }
            }
        }
        .show()
}

package com.kiokunominamo.intake

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.StateLayer
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha

private fun MainActivity.templateFood(foodId: Long): Food? = store.foodById(foodId)

private fun MainActivity.templateItemAmountText(food: Food, item: MealTemplateItem): String {
    val base = IntakeRules.scaledServingAmount(food.serving, 1.0) ?: return "×" + formatQuantity(item.quantity)
    val final = IntakeRules.scaledServingAmount(food.serving, item.quantity)
    return if (final != null) fmtGrams(final.value) + " " + final.unit + " · ×" + formatQuantity(item.quantity)
    else "×" + formatQuantity(item.quantity)
}

private fun MainActivity.templateDraftTotal(): Nutrition {
    var sum = Nutrition.ZERO
    for (item in templateItemsDraft) {
        val food = templateFood(item.foodId) ?: continue
        sum += food.unit.scaled(item.quantity)
    }
    return sum
}

internal fun MainActivity.openTemplates() {
    templateEditorActive = false
    templatePickingFood = false
    templateEditingId = null
    screen = Screen.TEMPLATES
    render(true)
}

internal fun MainActivity.openTemplateEditor(template: MealTemplate? = null) {
    templateEditorActive = true
    templatePickingFood = false
    templateEditingId = template?.id
    templateNameDraft = template?.name.orEmpty()
    templateItemsDraft.clear()
    template?.items?.sortedBy { it.sortOrder }?.forEach { templateItemsDraft.add(it.copy(templateId = template.id)) }
    screen = Screen.TEMPLATES
    render(true)
}

internal fun MainActivity.leaveTemplates() {
    when {
        templatePickingFood -> {
            templatePickingFood = false
            render(false)
        }
        templateEditorActive -> {
            templateEditorActive = false
            templatePickingFood = false
            render(false)
        }
        else -> {
            screen = Screen.FOODS
            render(true)
        }
    }
}

internal fun MainActivity.buildTemplatesPage(): View {
    if (templatePickingFood) return buildTemplateFoodPicker()
    if (templateEditorActive) return buildTemplateEditor()
    val (scroll, col) = pageScroll()
    val templates = store.templates()
    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    top.addView(
        iconButton(R.drawable.ic_back, L.t("a11y_back"), c.onSurface) {
            screen = Screen.FOODS
            render(true)
        },
        LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
    )
    top.addView(
        txt(L.t("templates_title"), TypeRole.HeadlineSmall.size, c.onSurface, heavy = true),
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
    )
    col.addView(top, margin(bottom = Space.m))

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
        txt(L.t("templates_hero_label"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true)
    )
    heroBody.addView(
        txt(
            L.t("template_count_format", templates.size),
            TypeRole.HeadlineMedium.size,
            c.onPrimaryContainer,
            heavy = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(Space.s)
            marginEnd = dp(Size.heroOrb + Space.m)
        }
    )
    heroBody.addView(
        txt(L.t("templates_hint"), TypeRole.BodyMedium.size, c.onPrimaryContainer, medium = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    hero.addView(heroBody, FrameLayout.LayoutParams(MATCH, WRAP))
    val orb = ImageView(this).apply {
        setImageResource(R.drawable.ic_template)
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
    col.addView(hero, margin(bottom = Space.m))
    col.addView(
        m3Button(L.t("template_new"), ButtonStyle.TONAL, c, R.drawable.ic_add) {
            openTemplateEditor(null)
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
    )
    if (templates.isEmpty()) {
        val empty = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.s)
        empty.addView(
            txt(L.t("templates_empty"), TypeRole.BodyMedium.size, c.onSurfaceVariant, medium = true).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        col.addView(empty)
    }
    for ((index, template) in templates.withIndex()) {
        val total = template.totalNutrition { templateFood(it) }
        val card = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.xs)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            txt(template.name, TypeRole.TitleLarge.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        head.addView(
            txt(fmtKcal(total.kcal) + " " + L.t("kcal_unit"), TypeRole.TitleMedium.size, c.onSurface, heavy = true)
        )
        card.addView(head)
        card.addView(
            txt(
                L.t(
                    "ai_card_nutrients_format",
                    fmtGrams(total.proteinG), fmtGrams(total.carbsG), fmtGrams(total.fatG), fmtGrams(total.sodiumMg)
                ),
                TypeRole.BodySmall.size,
                c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
        for (item in template.items) {
            val food = templateFood(item.foodId) ?: continue
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Size.listRowMin)
                setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
                background = roundBg(c.surfaceContainerHigh, Shape.L)
            }
            row.addView(
                txt(
                    L.foodName(food.builtInKey, food.name),
                    TypeRole.BodyMedium.size,
                    c.onSurface,
                    medium = true
                ),
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            row.addView(
                txt(templateItemAmountText(food, item), TypeRole.BodySmall.size, c.onSurfaceVariant, medium = true)
            )
            card.addView(
                row,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
            )
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(
            m3Button(
                L.t("template_log_one"), ButtonStyle.TONAL, c, R.drawable.ic_add,
                fillWidth = true
            ) { confirmApplyTemplate(template, asOne = true) },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        actions.addView(
            m3Button(
                L.t("template_log_expanded"), ButtonStyle.TONAL, c, R.drawable.ic_foods,
                fillWidth = true
            ) { confirmApplyTemplate(template, asOne = false) },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
        )
        card.addView(
            actions,
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
        )
        card.addView(
            m3Button(L.t("template_edit"), ButtonStyle.TEXT, c, R.drawable.ic_edit) {
                openTemplateEditor(template)
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply {
                gravity = Gravity.END
                topMargin = dp(Space.xs)
            }
        )
        col.addView(card, margin(bottom = if (index == templates.lastIndex) 0f else Space.m))
    }
    return scroll
}

private fun MainActivity.confirmApplyTemplate(template: MealTemplate, asOne: Boolean) {
    var picked: Meal = defaultMealForNow()
    val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    content.addView(
        txt(
            L.t("template_apply_date", displayDate(selectedEpochDay)),
            TypeRole.BodyMedium.size,
            c.onSurfaceVariant
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
    )
    content.addView(
        txt(L.t("meal"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.xs) }
    )
    content.addView(aiMealPicker(picked) { picked = it }, LinearLayout.LayoutParams(MATCH, WRAP))
    MdDialog(this, c)
        .title(template.name)
        .body(L.t(if (asOne) "template_apply_one_hint" else "template_apply_expanded_hint"))
        .content(content)
        .negative(L.t("cancel"))
        .positive(L.t("template_apply_action")) {
            val total = template.totalNutrition { templateFood(it) }
            try {
                val now = System.currentTimeMillis()
                if (asOne) {
                    val entry = IntakeEntry(
                        epochDay = selectedEpochDay,
                        meal = picked,
                        foodId = null,
                        foodKey = null,
                        foodName = template.name,
                        serving = L.t("template_combined_serving"),
                        quantity = 1.0,
                        unit = total,
                        createdAt = now
                    )
                    store.insertEntries(listOf(entry))
                    toast(L.t("template_logged_one"))
                } else {
                    val entries = ArrayList<IntakeEntry>()
                    for ((index, item) in template.items.withIndex()) {
                        val food = templateFood(item.foodId) ?: continue
                        entries.add(
                            IntakeEntry(
                                epochDay = selectedEpochDay,
                                meal = picked,
                                foodId = food.id.takeIf { it > 0 },
                                foodKey = food.builtInKey,
                                foodName = food.name,
                                serving = food.serving,
                                quantity = item.quantity,
                                unit = food.unit,
                                createdAt = now + index
                            )
                        )
                    }
                    if (entries.isEmpty()) {
                        toast(L.t("template_log_failed"))
                        return@positive
                    }
                    store.insertEntries(entries)
                    toast(L.t("template_logged_expanded", entries.size))
                }
                screen = Screen.TODAY
                render(false)
            } catch (e: Exception) {
                toast(L.t("template_log_failed"))
            }
        }
        .show()
}

private fun MainActivity.buildTemplateEditor(): View {
    val (scroll, col) = pageScroll()
    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    top.addView(
        iconButton(R.drawable.ic_back, L.t("a11y_back"), c.onSurface) {
            templateEditorActive = false
            templatePickingFood = false
            render(false)
        },
        LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
    )
    top.addView(
        txt(
            L.t(if (templateEditingId == null) "template_new" else "template_edit"),
            TypeRole.HeadlineSmall.size,
            c.onSurface,
            heavy = true
        ),
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
    )
    col.addView(top, margin(bottom = Space.m))

    val nameField = fullRoundField(
        c, templateNameDraft, L.t("template_name_hint"), InputType.TYPE_CLASS_TEXT
    )
    nameField.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            templateNameDraft = s?.toString() ?: ""
        }
        override fun afterTextChanged(s: Editable?) {}
    })
    col.addView(
        txt(L.t("template_name_label"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.xs) }
    )
    col.addView(nameField, LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { bottomMargin = dp(Space.m) })

    val draftTotal = templateDraftTotal()
    val preview = m3Card(c.secondaryContainer, Shape.XL, Space.card)
    preview.addView(
        txt(L.t("template_preview"), TypeRole.TitleMedium.size, c.onSecondaryContainer, heavy = true)
    )
    preview.addView(
        txt(
            fmtKcal(draftTotal.kcal) + " " + L.t("kcal_unit") + " · " +
                L.t(
                    "ai_card_nutrients_format",
                    fmtGrams(draftTotal.proteinG), fmtGrams(draftTotal.carbsG),
                    fmtGrams(draftTotal.fatG), fmtGrams(draftTotal.sodiumMg)
                ),
            TypeRole.BodyMedium.size,
            c.onSecondaryContainer,
            medium = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    col.addView(preview, margin(bottom = Space.l))

    col.addView(
        m3SectionHeader(L.t("template_ingredients"), templateItemsDraft.size.toString(), c),
        margin(bottom = Space.s)
    )
    if (templateItemsDraft.isEmpty()) {
        val empty = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
        empty.addView(
            txt(L.t("template_no_items"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        col.addView(empty, margin(bottom = Space.s))
    }
    for ((index, item) in templateItemsDraft.withIndex()) {
        val food = templateFood(item.foodId) ?: continue
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(dp(Space.m), dp(Space.xs), 0, dp(Space.xs))
            background = roundBg(c.surfaceContainerLow, Shape.L)
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(
            txt(L.foodName(food.builtInKey, food.name), TypeRole.BodyLarge.size, c.onSurface, medium = true)
        )
        texts.addView(
            txt(templateItemAmountText(food, item), TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(
            iconButton(R.drawable.ic_edit, L.t("template_edit_amount_a11y", food.name), c.onSurfaceVariant) {
                openTemplateItemEditor(index)
            },
            LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
        )
        row.addView(
            iconButton(R.drawable.ic_delete, L.t("template_remove_item_a11y", food.name), c.error) {
                if (index in templateItemsDraft.indices) {
                    templateItemsDraft.removeAt(index)
                    render(false)
                }
            },
            LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
        )
        col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.xs) })
    }
    col.addView(
        m3Button(L.t("template_add_ingredient"), ButtonStyle.TONAL, c, R.drawable.ic_add) {
            templatePickingFood = true
            render(false)
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    val error = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
        visibility = View.GONE
        setPadding(0, dp(Space.s), 0, 0)
    }
    col.addView(error, LinearLayout.LayoutParams(MATCH, WRAP))
    col.addView(
        m3Button(L.t("save"), ButtonStyle.FILLED, c, R.drawable.ic_check) {
            when (val result = IntakeRules.validateTemplate(templateNameDraft, templateItemsDraft)) {
                is IntakeResult.Valid -> {
                    try {
                        val saved = MealTemplate(
                            id = templateEditingId ?: 0L,
                            name = result.value.name,
                            items = templateItemsDraft.mapIndexed { index, item ->
                                item.copy(sortOrder = index + 1)
                            }
                        )
                        store.saveTemplate(saved)
                        templateEditorActive = false
                        templatePickingFood = false
                        templateEditingId = null
                        templateNameDraft = ""
                        templateItemsDraft.clear()
                        toast(L.t("template_saved"))
                        render(false)
                    } catch (e: Exception) {
                        toast(L.t("template_save_failed"))
                    }
                }
                is IntakeResult.Invalid -> {
                    error.text = when (result.error) {
                        IntakeError.TEMPLATE_NAME_BLANK, IntakeError.TEMPLATE_NAME_TOO_LONG ->
                            L.t("error_template_name")
                        IntakeError.TEMPLATE_ITEMS_EMPTY -> L.t("error_template_items")
                        else -> L.t("error_template_item")
                    }
                    error.visibility = View.VISIBLE
                }
            }
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
    )
    if (templateEditingId != null) {
        col.addView(
            m3Button(L.t("template_delete"), ButtonStyle.OUTLINED, c, R.drawable.ic_delete, danger = true) {
                val id = templateEditingId ?: return@m3Button
                MdDialog(this, c)
                    .title(L.t("template_delete_title"))
                    .body(L.t("template_delete_body"))
                    .negative(L.t("cancel"))
                    .positive(L.t("delete"), danger = true) {
                        if (store.deleteTemplate(id) > 0) toast(L.t("template_deleted"))
                        templateEditorActive = false
                        templateEditingId = null
                        templateNameDraft = ""
                        templateItemsDraft.clear()
                        render(false)
                    }
                    .show()
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    return scroll
}

private fun MainActivity.openTemplateItemEditor(index: Int) {
    val item = templateItemsDraft.getOrNull(index) ?: return
    val food = templateFood(item.foodId) ?: return
    val base = IntakeRules.scaledServingAmount(food.serving, 1.0)
    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    column.addView(
        txt(
            L.t("per_serving_format", L.foodServing(food.builtInKey, food.serving)),
            TypeRole.BodySmall.size,
            c.onSurfaceVariant
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
    )
    val label = if (base != null) L.t("amount_edit_label_format", base.unit) else L.t("ai_servings_field")
    column.addView(
        txt(label, TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.xs) }
    )
    val field = fullRoundField(
        c,
        text = if (base != null) fmtGrams(base.value * item.quantity) else formatQuantity(item.quantity),
        hintText = if (base != null) fmtGrams(base.value) else "1",
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    )
    column.addView(field, LinearLayout.LayoutParams(MATCH, dp(Size.textField)))
    val error = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
        visibility = View.GONE
        setPadding(0, dp(Space.s), 0, 0)
    }
    column.addView(error, LinearLayout.LayoutParams(MATCH, WRAP))
    var validated: Double? = null
    MdDialog(this, c)
        .title(L.foodName(food.builtInKey, food.name))
        .content(column)
        .negative(L.t("cancel"))
        .positive(L.t("save")) {
            val q = validated ?: return@positive
            if (index in templateItemsDraft.indices) {
                templateItemsDraft[index] = templateItemsDraft[index].copy(quantity = q)
                render(false)
            }
        }
        .positiveGuard {
            val q = if (base != null) {
                IntakeRules.quantityForAmount(field.text.toString(), base.value)
            } else {
                IntakeRules.parseQuantity(field.text.toString())
            }
            if (q == null) {
                error.text = if (base != null) L.t("unit_apply_failed") else L.t("error_invalid_quantity")
                error.visibility = View.VISIBLE
                validated = null
                false
            } else {
                error.visibility = View.GONE
                validated = q
                true
            }
        }
        .show()
}

private fun MainActivity.buildTemplateFoodPicker(): View {
    val (scroll, col) = pageScroll()
    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    top.addView(
        iconButton(R.drawable.ic_back, L.t("a11y_back"), c.onSurface) {
            templatePickingFood = false
            render(false)
        },
        LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
    )
    top.addView(
        txt(L.t("template_add_ingredient"), TypeRole.HeadlineSmall.size, c.onSurface, heavy = true),
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
    )
    col.addView(top, margin(bottom = Space.m))
    val search = fullRoundField(c, "", L.t("search_food_hint"), InputType.TYPE_CLASS_TEXT)
    col.addView(search, LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { bottomMargin = dp(Space.m) })
    val listHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(listHost, LinearLayout.LayoutParams(MATCH, WRAP))
    val foods = store.foods()
    fun refresh() {
        listHost.removeAllViews()
        val q = search.text.toString().trim().lowercase()
        val shown = if (q.isEmpty()) foods else foods.filter {
            it.name.lowercase().contains(q) ||
                L.foodName(it.builtInKey, it.name).lowercase().contains(q)
        }
        if (shown.isEmpty()) {
            listHost.addView(
                txt(L.t("no_matching_food"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(Space.xl), 0, dp(Space.xl))
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            return
        }
        for ((index, food) in shown.withIndex()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Size.listRowTwoLine)
                setPadding(dp(Space.l), dp(Space.s), dp(Space.l), dp(Space.s))
                background = rippleBg(
                    c.surfaceContainerLow, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED)
                )
                isClickable = true
                isFocusable = true
                contentDescription = L.t("template_add_food_a11y", food.name)
                setOnClickListener {
                    templateItemsDraft.add(
                        MealTemplateItem(foodId = food.id, quantity = 1.0, sortOrder = templateItemsDraft.size + 1)
                    )
                    templatePickingFood = false
                    render(false)
                }
            }
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(txt(L.foodName(food.builtInKey, food.name), TypeRole.BodyLarge.size, c.onSurface, medium = true))
            texts.addView(
                txt(
                    L.foodServing(food.builtInKey, food.serving) + " · " +
                        fmtKcal(food.unit.kcal) + " " + L.t("kcal_unit"),
                    TypeRole.BodyMedium.size,
                    c.onSurfaceVariant
                ),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
            )
            row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_add)
                    setColorFilter(c.primary)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon))
            )
            listHost.addView(
                row,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = if (index == 0) 0 else dp(2f) }
            )
        }
    }
    refresh()
    search.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refresh() }
        override fun afterTextChanged(s: Editable?) {}
    })
    return scroll
}

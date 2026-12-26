package com.kiokunominamo.intake

import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.StateLayer
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha

private fun rowRadii(index: Int, count: Int): FloatArray = when {
    count == 1 -> floatArrayOf(Shape.L, Shape.L, Shape.L, Shape.L)
    index == 0 -> floatArrayOf(Shape.L, Shape.L, Shape.XS, Shape.XS)
    index == count - 1 -> floatArrayOf(Shape.XS, Shape.XS, Shape.L, Shape.L)
    else -> floatArrayOf(Shape.XS, Shape.XS, Shape.XS, Shape.XS)
}

private fun MainActivity.foodMacroLine(food: Food): String =
    L.t(
        "per_serving_nutrients_format",
        fmtGrams(food.unit.proteinG), fmtGrams(food.unit.carbsG), fmtGrams(food.unit.fatG),
        fmtGrams(food.unit.sodiumMg)
    )

private fun MainActivity.foodKcal(food: Food): String =
    fmtKcal(food.unit.kcal) + " " + L.t("kcal_unit")

internal fun MainActivity.buildFoodsPage(): View {
    val (scroll, col) = pageScroll()
    val foods = store.foods()
    val builtIns = foods.filter { it.isBuiltIn }
    val customs = foods.filter { !it.isBuiltIn }
    col.addView(pageTitle(L.t("food_library")), margin(bottom = Space.l))

    // Single primaryContainer hero: total library size.
    val hero = FrameLayout(this).apply {
        background = roundBgCorners(
            c.primaryContainer,
            floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
        )
        clipToOutline = true
        outlineProvider = ViewOutlineProvider.BACKGROUND
    }
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(Space.xl), dp(Space.l + Space.xs), dp(Space.xl), dp(Space.xl))
    }
    body.addView(
        txt(L.t("food_library"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true)
    )
    val amountRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = true
    }
    amountRow.addView(
        txt(foods.size.toString(), TypeRole.DisplayMedium.size, c.onPrimaryContainer, heavy = true),
        LinearLayout.LayoutParams(WRAP, WRAP)
    )
    amountRow.addView(
        txt(L.t("food_unit"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true).apply {
            setPadding(dp(Space.s), 0, 0, 0)
        }
    )
    body.addView(amountRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) })
    body.addView(
        txt(
            L.t("food_count_support_format", builtIns.size, customs.size),
            TypeRole.BodyMedium.size,
            c.onPrimaryContainer,
            medium = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    hero.addView(body, FrameLayout.LayoutParams(MATCH, WRAP))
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
    col.addView(hero, margin(bottom = Space.l))
    val foodActions = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    foodActions.addView(
        m3Button(
            L.t("new_custom_food"), ButtonStyle.TONAL, c, R.drawable.ic_add, fillWidth = true
        ) { openCustomFoodDialog() },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    foodActions.addView(
        m3Button(
            L.t("templates_entry_action"), ButtonStyle.TONAL, c, R.drawable.ic_template, fillWidth = true
        ) { openTemplates() },
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
    )
    col.addView(
        foodActions,
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.sectionGap) }
    )

    // -------- Custom foods (editable) --------
    col.addView(
        m3SectionHeader(L.t("custom_foods"), L.entriesCount(customs.size), c),
        margin(bottom = Space.m)
    )
    if (customs.isEmpty()) {
        val empty = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.s)
        empty.addView(
            txt(L.t("no_custom_foods"), TypeRole.BodyMedium.size, c.onSurfaceVariant, medium = true).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        col.addView(empty, margin(bottom = Space.sectionGap))
    } else {
        val group = m3Card(c.surfaceContainerLow, Shape.XL, Space.s + Space.xs)
        customs.forEachIndexed { index, food ->
            val title = food.name
            val fg = c.onSurface
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Size.listRowTwoLine)
                setPadding(dp(Space.l), dp(Space.s), 0, dp(Space.s))
                background = rippleBgCorners(
                    c.surfaceContainerHigh,
                    rowRadii(index, customs.size),
                    withAlpha(fg, StateLayer.PRESSED)
                )
                isClickable = true
                isFocusable = true
                contentDescription = L.t("a11y_edit_food_format", title)
                setOnClickListener { openCustomFoodDialog(food) }
            }
            val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            textCol.addView(txt(title, TypeRole.BodyLarge.size, fg, medium = true))
            textCol.addView(
                txt(
                    L.foodServing(food.builtInKey, food.serving) + " · " + foodMacroLine(food),
                    TypeRole.BodyMedium.size,
                    c.onSurfaceVariant
                ),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
            )
            row.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(
                txt(foodKcal(food), TypeRole.LabelLarge.size, c.onSurface, heavy = true),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(Space.s) }
            )
            row.addView(
                iconButton(
                    R.drawable.ic_archive,
                    L.t("a11y_delete_food_format", title),
                    c.error
                ) { confirmDeleteCustomFood(food) },
                LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
            )
            group.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = if (index == 0) 0 else dp(2f)
            })
        }
        col.addView(group, margin(bottom = Space.sectionGap))
    }

    // -------- Built-in reference foods (read-only, no fake affordance) --------
    col.addView(
        m3SectionHeader(L.t("built_in_foods"), L.entriesCount(builtIns.size), c),
        margin(bottom = Space.m)
    )
    val builtGroup = m3Card(c.surfaceContainerLow, Shape.XL, Space.s + Space.xs)
    builtIns.forEachIndexed { index, food ->
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.l), dp(Space.s))
            background = roundBg(c.surfaceContainerHigh, Shape.L)
        }
        val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textCol.addView(
            txt(L.foodName(food.builtInKey, food.name), TypeRole.BodyLarge.size, c.onSurface, medium = true)
        )
        textCol.addView(
            txt(
                L.foodServing(food.builtInKey, food.serving),
                TypeRole.BodyMedium.size,
                c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        textCol.addView(
            txt(foodMacroLine(food), TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        row.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(
            txt(foodKcal(food), TypeRole.LabelLarge.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(Space.s) }
        )
        builtGroup.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = if (index == 0) 0 else dp(2f)
        })
    }
    col.addView(builtGroup)
    return scroll
}

package com.kiokunominamo.intake

import android.text.InputType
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
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha

internal fun MainActivity.buildPlanPage(): View {
    val (scroll, col) = pageScroll()
    val plan = store.loadPlan()
    val todayTotal = IntakeMath.summarize(store.entriesForDay(todayEpochDay))
    col.addView(pageTitle(L.t("plan_title"), L.t("plan_subtitle")), margin(bottom = Space.l))

    // Single primaryContainer hero: the daily energy target.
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
        txt(L.t("energy_target_label"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true)
    )
    val amountRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = true
    }
    amountRow.addView(
        txt(fmtWhole(plan.kcal), TypeRole.DisplayMedium.size, c.onPrimaryContainer, heavy = true),
        LinearLayout.LayoutParams(WRAP, WRAP)
    )
    amountRow.addView(
        txt(L.t("kcal_unit"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true).apply {
            setPadding(dp(Space.s), 0, 0, 0)
        }
    )
    body.addView(
        amountRow,
        LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(Space.s)
            marginEnd = dp(Size.heroOrb + Space.m)
        }
    )
    body.addView(
        txt(
            L.t("today_consumed_format", fmtKcal(todayTotal.kcal)),
            TypeRole.BodyMedium.size,
            c.onPrimaryContainer,
            medium = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    val bar = BarView(this).apply {
        trackColor = withAlpha(c.onPrimaryContainer, 0.18f)
        fillColor = c.onPrimaryContainer
        ratio = IntakeMath.progress(todayTotal.kcal, plan.kcal.toDouble()).toFloat()
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    body.addView(bar, LinearLayout.LayoutParams(MATCH, dp(8f)).apply { topMargin = dp(Space.m) })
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
    col.addView(hero, margin(bottom = Space.sectionGap))

    // tertiaryContainer secondary conclusion: macro targets.
    val macroCard = m3Card(c.tertiaryContainer, Shape.XLPlus, Space.card + Space.xs)
    macroCard.addView(
        txt(L.t("macro_targets"), TypeRole.TitleLarge.size, c.onTertiaryContainer, heavy = true)
    )
    val targets = listOf(
        L.t("protein") to plan.proteinG,
        L.t("carbs") to plan.carbsG,
        L.t("fat") to plan.fatG
    )
    val macroRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    for ((index, pair) in targets.withIndex()) {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(Space.xs), dp(Space.s), dp(Space.xs), dp(Space.xs))
        }
        cell.addView(
            txt(pair.first, TypeRole.LabelLarge.size, c.onTertiaryContainer, heavy = true)
        )
        cell.addView(
            txt(fmtGrams(pair.second) + " g", TypeRole.HeadlineSmall.size, c.onTertiaryContainer, heavy = true),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xs) }
        )
        macroRow.addView(cell, LinearLayout.LayoutParams(0, WRAP, 1f))
    }
    macroCard.addView(macroRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) })
    macroCard.addView(
        txt(
            if (plan.sodiumLimitMg != null) {
                L.t("sodium_plan_summary_format", fmtGrams(plan.sodiumLimitMg)) + " · " +
                    L.t("sodium_plan_custom_tag")
            } else {
                L.t(
                    "sodium_plan_default_format",
                    fmtWhole(IntakeRules.SODIUM_DAILY_REFERENCE_MG.toInt())
                )
            },
            TypeRole.BodyMedium.size,
            c.onTertiaryContainer,
            medium = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    col.addView(macroCard, margin(bottom = Space.m))
    col.addView(
        txt(L.t("plan_hint"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
        margin(bottom = Space.sectionGap)
    )

    col.addView(m3SectionHeader(L.t("edit_plan"), "", c), margin(bottom = Space.m))
    val formCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
    val kcalField = fullRoundField(
        c,
        text = plan.kcal.toString(),
        hintText = L.t("plan_kcal_hint"),
        inputType = InputType.TYPE_CLASS_NUMBER
    )
    val proteinField = fullRoundField(c, text = formatQuantity(plan.proteinG), hintText = "0",
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
    val carbsField = fullRoundField(c, text = formatQuantity(plan.carbsG), hintText = "0",
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
    val fatField = fullRoundField(c, text = formatQuantity(plan.fatG), hintText = "0",
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
    val sodiumField = fullRoundField(
        c,
        text = plan.sodiumLimitMg?.let { formatQuantity(it) } ?: "",
        hintText = L.t("plan_sodium_hint"),
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    )

    fun addField(labelKey: String, field: android.widget.EditText, first: Boolean = false) {
        formCard.addView(
            txt(L.t(labelKey), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(if (first) 0f else Space.m) }
        )
        formCard.addView(
            field,
            LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
        )
    }
    addField("energy_kcal", kcalField, first = true)
    addField("protein_g", proteinField)
    addField("carbs_g", carbsField)
    addField("fat_g", fatField)
    addField("plan_sodium_label", sodiumField)
    val error = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
        visibility = View.GONE
        setPadding(0, dp(Space.s), 0, 0)
    }
    formCard.addView(error, LinearLayout.LayoutParams(MATCH, WRAP))
    col.addView(formCard)

    val save = m3Button(L.t("save_plan"), ButtonStyle.FILLED, c, R.drawable.ic_check) {
        when (
            val result = IntakeRules.validatePlan(
                kcalField.text.toString(),
                proteinField.text.toString(),
                carbsField.text.toString(),
                fatField.text.toString(),
                sodiumField.text.toString()
            )
        ) {
            is IntakeResult.Valid -> {
                store.savePlan(result.value)
                toast(L.t("plan_saved"))
                render(false)
            }
            is IntakeResult.Invalid -> {
                error.text = intakeErrorText(result.error)
                error.visibility = View.VISIBLE
            }
        }
    }
    col.addView(
        save,
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
    )
    return scroll
}

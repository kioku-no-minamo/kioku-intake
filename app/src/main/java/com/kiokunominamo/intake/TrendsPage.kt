package com.kiokunominamo.intake

import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha
import java.util.Locale

/** Native Canvas trends page: 7/30-day calories, macro shares, sodium average and body records. */
internal fun MainActivity.buildTrendsPage(): View {
    val (scroll, col) = pageScroll()
    val days = trendRangeDays.coerceIn(7, 30)
    val plan = store.loadPlan()
    val entries = store.allEntries()
    val summary = TrendMath.build(entries, todayEpochDay, days)
    val bodyLogs = store.bodyLogs(todayEpochDay - days + 1, todayEpochDay)
    col.addView(
        pageTitle(L.t("trends_title"), L.t("trends_subtitle")),
        margin(bottom = Space.l)
    )

    // Single primaryContainer hero: average energy on logged days.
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
        txt(L.t("trends_hero_label", days), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true)
    )
    heroBody.addView(
        txt(
            fmtKcal(summary.averageKcal) + " " + L.t("kcal_unit"),
            TypeRole.DisplaySmall.size,
            c.onPrimaryContainer,
            heavy = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(Space.xs)
            marginEnd = dp(Size.heroOrb + Space.m)
        }
    )
    heroBody.addView(
        txt(
            if (summary.loggedDays > 0) {
                L.t("trends_support_logged", summary.loggedDays, days, fmtKcal(plan.kcal.toDouble()))
            } else {
                L.t("trends_support_empty", fmtKcal(plan.kcal.toDouble()))
            },
            TypeRole.BodyMedium.size,
            c.onPrimaryContainer,
            medium = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    hero.addView(heroBody, FrameLayout.LayoutParams(MATCH, WRAP))
    val orb = ImageView(this).apply {
        setImageResource(R.drawable.ic_trends)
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
        m3ConnectedButtonGroup(
            listOf(L.t("trends_period_7"), L.t("trends_period_30")),
            if (days == 7) 0 else 1,
            c
        ) { picked ->
            trendRangeDays = if (picked == 0) 7 else 30
            render(false)
        },
        margin(bottom = Space.m)
    )

    // -------- Calorie bars with dashed target --------
    val calorieCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.xs)
    calorieCard.addView(
        txt(L.t("trends_calories"), TypeRole.TitleLarge.size, c.onSurface, heavy = true)
    )
    calorieCard.addView(
        txt(
            L.t("trends_calorie_hint", days),
            TypeRole.BodySmall.size,
            c.onSurfaceVariant
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
    )
    val chart = CalorieBarChartView(this).apply {
        points = summary.points
        target = plan.kcal.toDouble()
        barColor = c.primary
        textColor = c.onSurfaceVariant
        targetColor = withAlpha(c.onSurface, 0.55f)
        goalText = L.t("trends_goal_short", fmtKcal(plan.kcal.toDouble()))
        contentDescription = L.t("trends_chart_a11y", days, fmtKcal(summary.total.kcal))
    }
    calorieCard.addView(
        chart,
        LinearLayout.LayoutParams(MATCH, dp(210f)).apply { topMargin = dp(Space.m) }
    )
    if (summary.loggedDays <= 1) {
        calorieCard.addView(
            txt(L.t("trends_few_days_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    col.addView(calorieCard, margin(bottom = Space.m))

    // -------- Macro energy shares --------
    val macroCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.xs)
    macroCard.addView(
        txt(L.t("trends_macros"), TypeRole.TitleLarge.size, c.onSurface, heavy = true)
    )
    macroCard.addView(
        txt(L.t("trends_macros_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
    )
    val shares = summary.macroShares
    val shareBar = MacroShareBarView(this).apply {
        this.shares = shares
        proteinColor = c.primary
        carbsColor = c.tertiary
        fatColor = c.secondary
        trackColor = withAlpha(c.onSurface, 0.12f)
    }
    macroCard.addView(
        shareBar,
        LinearLayout.LayoutParams(MATCH, dp(18f)).apply { topMargin = dp(Space.l) }
    )
    val proteinColor = c.primary
    val carbsColor = c.tertiary
    val fatColor = c.secondary
    val macroLegend = listOf(
        Triple(L.t("protein"), summary.total.proteinG, shares.proteinPct) to proteinColor,
        Triple(L.t("carbs"), summary.total.carbsG, shares.carbsPct) to carbsColor,
        Triple(L.t("fat"), summary.total.fatG, shares.fatPct) to fatColor
    )
    for ((index, pair) in macroLegend.withIndex()) {
        val (triple, color) = pair
        val (label, grams, pct) = triple
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            View(this).apply { background = roundBg(color, Shape.FULL) },
            LinearLayout.LayoutParams(dp(10f), dp(10f)).apply { marginEnd = dp(Space.s) }
        )
        row.addView(
            txt(label, TypeRole.BodyMedium.size, c.onSurface, medium = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        row.addView(
            txt(
                fmtGrams(grams) + " g · " + String.format(Locale.US, "%.0f", pct) + "%",
                TypeRole.LabelLarge.size,
                c.onSurface,
                heavy = true
            )
        )
        macroCard.addView(
            row,
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(if (index == 0) Space.m else Space.s)
            }
        )
    }
    col.addView(macroCard, margin(bottom = Space.m))

    // -------- Sodium average against the plan/reference ceiling --------
    val sodiumLimit = plan.sodiumLimitMg ?: IntakeRules.SODIUM_DAILY_REFERENCE_MG
    val sodiumCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.xs)
    sodiumCard.addView(
        txt(L.t("trends_sodium"), TypeRole.TitleLarge.size, c.onSurface, heavy = true)
    )
    sodiumCard.addView(
        txt(
            if (summary.sodiumAverageMg != null) {
                fmtOneDecimal(summary.sodiumAverageMg) + " mg · " +
                    L.t("trends_sodium_avg_hint", summary.sodiumLoggedDays)
            } else {
                L.t("trends_sodium_none")
            },
            TypeRole.BodyMedium.size,
            c.onSurfaceVariant
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    val sodiumBar = BarView(this).apply {
        trackColor = withAlpha(c.onSurface, 0.12f)
        fillColor = if ((summary.sodiumAverageMg ?: 0.0) > sodiumLimit) c.error else c.primary
        ratio = IntakeMath.progress(summary.sodiumAverageMg ?: 0.0, sodiumLimit).toFloat()
    }
    sodiumCard.addView(
        sodiumBar,
        LinearLayout.LayoutParams(MATCH, dp(8f)).apply { topMargin = dp(Space.m) }
    )
    sodiumCard.addView(
        txt(
            L.t(
                "trends_sodium_limit_format",
                fmtOneDecimal(summary.sodiumAverageMg ?: 0.0),
                fmtWhole(sodiumLimit.toInt())
            ),
            TypeRole.BodySmall.size,
            c.onSurfaceVariant
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    val unknownSodiumEntries = entries.count {
        it.epochDay in (todayEpochDay - days + 1)..todayEpochDay && !it.sodiumKnown
    }
    if (unknownSodiumEntries > 0) {
        sodiumCard.addView(
            txt(
                L.t("trends_sodium_unknown", unknownSodiumEntries),
                TypeRole.BodySmall.size,
                c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
    }
    col.addView(sodiumCard, margin(bottom = Space.m))

    // -------- Optional body weight & water records --------
    val bodyCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.xs)
    bodyCard.addView(
        txt(L.t("body_log_title"), TypeRole.TitleLarge.size, c.onSurface, heavy = true)
    )
    bodyCard.addView(
        txt(L.t("body_log_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
    )
    val weightSeries = TrendMath.weightSeries(bodyLogs)
    val waterAverage = TrendMath.waterAverage(bodyLogs)
    val todayLog = store.bodyLog(todayEpochDay)
    if (weightSeries.isNotEmpty()) {
        val latest = weightSeries.last().second
        val change = TrendMath.weightChange(weightSeries)
        val summaryParts = ArrayList<String>()
        summaryParts.add(L.t("body_weight_latest_format", String.format(Locale.US, "%.1f", latest)))
        if (change != null) {
            summaryParts.add(
                L.t(
                    "body_weight_change_format",
                    (if (change > 0) "+" else "") + String.format(Locale.US, "%.1f", change)
                )
            )
        }
        bodyCard.addView(
            txt(summaryParts.joinToString(" · "), TypeRole.LabelLarge.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
        )
        val weightChart = WeightLineChartView(this).apply {
            series = weightSeries
            lineColor = c.primary
            textColor = c.onSurfaceVariant
            gridColor = withAlpha(c.onSurface, 0.14f)
        }
        bodyCard.addView(
            weightChart,
            LinearLayout.LayoutParams(MATCH, dp(150f)).apply { topMargin = dp(Space.s) }
        )
    } else {
        bodyCard.addView(
            txt(L.t("body_weight_none"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
        )
    }
    bodyCard.addView(
        txt(
            if (waterAverage != null) L.t("body_water_average_format", fmtGrams(waterAverage))
            else L.t("body_water_none"),
            TypeRole.BodyMedium.size,
            c.onSurfaceVariant
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    bodyCard.addView(
        txt(
            L.t("body_log_today_format", displayDate(todayEpochDay)),
            TypeRole.LabelLarge.size,
            c.onSurfaceVariant,
            heavy = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
    )
    val weightField = fullRoundField(
        c,
        text = todayLog?.weightKg?.let { fmtGrams(it) } ?: "",
        hintText = L.t("body_weight_hint"),
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    )
    val waterField = fullRoundField(
        c,
        text = todayLog?.waterMl?.let { fmtGrams(it) } ?: "",
        hintText = L.t("body_water_hint"),
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    )
    bodyCard.addView(
        weightField,
        LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
    )
    bodyCard.addView(
        waterField,
        LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.s) }
    )
    val bodyError = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
        visibility = View.GONE
        setPadding(0, dp(Space.s), 0, 0)
    }
    bodyCard.addView(bodyError, LinearLayout.LayoutParams(MATCH, WRAP))
    bodyCard.addView(
        m3Button(L.t("body_log_save"), ButtonStyle.TONAL, c, R.drawable.ic_check) {
            when (
                val result = IntakeRules.validateBodyLog(
                    todayEpochDay, weightField.text.toString(), waterField.text.toString()
                )
            ) {
                is IntakeResult.Valid -> {
                    store.saveBodyLog(result.value)
                    val cleared = result.value.weightKg == null && result.value.waterMl == null
                    toast(L.t(if (cleared) "body_log_cleared" else "body_log_saved"))
                    render(false)
                }
                is IntakeResult.Invalid -> {
                    bodyError.text = when (result.error) {
                        IntakeError.BODY_WEIGHT_FORMAT -> L.t("body_weight_format")
                        IntakeError.BODY_WEIGHT_OUT_OF_RANGE -> L.t("body_weight_range")
                        IntakeError.BODY_WATER_FORMAT -> L.t("body_water_format")
                        IntakeError.BODY_WATER_OUT_OF_RANGE -> L.t("body_water_range")
                        else -> L.t("error_food_macro")
                    }
                    bodyError.visibility = View.VISIBLE
                }
            }
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
    )
    col.addView(bodyCard)
    return scroll
}

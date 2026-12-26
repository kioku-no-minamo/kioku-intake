package com.kiokunominamo.intake

import android.graphics.Color
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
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
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

internal fun MainActivity.pageScroll(bottomDp: Float = Size.pageBottomInset + 28f): Pair<ScrollView, LinearLayout> {
    val scroll = ScrollView(this).apply {
        isFillViewport = true
        overScrollMode = View.OVER_SCROLL_ALWAYS
        setBackgroundColor(c.surface)
    }
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(Space.page), dp(Space.xl), dp(Space.page), dp(bottomDp) + navInset)
    }
    scroll.addView(column, FrameLayout.LayoutParams(MATCH, WRAP))
    return scroll to column
}

/** Large M3E page title: DisplaySmall emphasized (500) plus optional TitleMedium subtitle. */
internal fun MainActivity.pageTitle(title: String, subtitle: String = ""): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(txt(title, TypeRole.DisplaySmall.size, c.onSurface, heavy = true))
        if (subtitle.isNotEmpty()) {
            addView(
                txt(subtitle, TypeRole.TitleMedium.size, c.onSurfaceVariant, medium = true),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xs) }
            )
        }
    }

internal fun MainActivity.displayDate(epochDay: Long): String {
    val date = LocalDate.ofEpochDay(epochDay)
    val pattern = if (L.lang == "en") "EEE, MMM d, yyyy" else "yyyy年M月d日 EEEE"
    val locale = if (L.lang == "en") Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE
    return date.format(DateTimeFormatter.ofPattern(pattern, locale))
}

internal fun fmtKcal(value: Double): String {
    val f = DecimalFormat("#,##0.#", DecimalFormatSymbols(Locale.US))
    return f.format(value)
}

internal fun fmtGrams(value: Double): String {
    val f = DecimalFormat("0.##", DecimalFormatSymbols(Locale.US))
    return f.format(value)
}

internal fun fmtWhole(value: Int): String =
    DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US)).format(value)

internal fun MainActivity.mealIcon(meal: Meal): Int = when (meal) {
    Meal.BREAKFAST -> R.drawable.ic_breakfast
    Meal.LUNCH -> R.drawable.ic_lunch
    Meal.DINNER -> R.drawable.ic_dinner
    Meal.SNACK -> R.drawable.ic_snack
}

internal fun MainActivity.buildTodayPage(): View {
    val (scroll, col) = pageScroll()
    val isToday = selectedEpochDay == todayEpochDay
    col.addView(
        pageTitle(L.t("app_name"), L.t("tagline")),
        margin(bottom = Space.l)
    )

    val entries = store.entriesForDay(selectedEpochDay)
    val plan = store.loadPlan()
    val total = IntakeMath.summarize(entries)
    val byMeal = IntakeMath.totalsByMeal(entries)
    val unknownSodiumEntries = IntakeMath.unknownSodiumCount(entries)

    // Tonal, full-round day switcher, matching Kioku Ledger's home month switcher.
    val dateRow = FrameLayout(this).apply {
        background = roundBg(c.surfaceContainerHigh, Shape.FULL)
        setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), dp(Space.xs))
        minimumHeight = dp(Size.textField)
    }
    val slot = dp(Size.touchMin)
    val labelInset = dp(Size.touchMin + Space.xs)
    val dateLabel = txt(displayDate(selectedEpochDay), TypeRole.TitleMedium.size, c.onSurface, heavy = true).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(labelInset, 0, labelInset, 0)
    }
    dateRow.addView(
        iconButton(R.drawable.ic_chevron_left, L.t("a11y_prev_day"), c.onSurfaceVariant) {
            selectedEpochDay -= 1
            render(true)
        },
        FrameLayout.LayoutParams(slot, slot, Gravity.START or Gravity.CENTER_VERTICAL)
    )
    dateRow.addView(dateLabel, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
    dateRow.addView(
        iconButton(R.drawable.ic_chevron_right, L.t("a11y_next_day"), c.onSurfaceVariant) {
            selectedEpochDay += 1
            render(true)
        },
        FrameLayout.LayoutParams(slot, slot, Gravity.END or Gravity.CENTER_VERTICAL)
    )
    col.addView(dateRow, margin(bottom = Space.m))
    if (!isToday) {
        col.addView(
            m3Button(L.t("back_today"), ButtonStyle.TEXT, c) {
                selectedEpochDay = todayEpochDay
                render(true)
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(Space.m)
            }
        )
    }

    // -------- The single primaryContainer hero: today's energy conclusion --------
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
        txt(
            if (isToday) L.t("today_intake") else L.t("day_intake"),
            TypeRole.TitleMedium.size,
            c.onPrimaryContainer,
            heavy = true
        )
    )
    val amountRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = true
    }
    val amount = txt(
        fmtKcal(total.kcal),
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
    amountRow.addView(amount, LinearLayout.LayoutParams(WRAP, WRAP))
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
    val status = when {
        total.kcal > plan.kcal + 0.0001 ->
            L.t("over_format", fmtKcal(IntakeMath.overAmount(total.kcal, plan.kcal.toDouble())))
        abs(total.kcal - plan.kcal) <= 0.0001 -> L.t("on_plan")
        else -> L.t("remaining_format", fmtKcal(plan.kcal - total.kcal))
    }
    val planLine = L.t("daily_plan") + " " + fmtWhole(plan.kcal) + " " + L.t("kcal_unit") + " · " + status
    heroBody.addView(
        txt(planLine, TypeRole.BodyMedium.size, c.onPrimaryContainer, medium = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    val heroBar = BarView(this).apply {
        trackColor = withAlpha(c.onPrimaryContainer, 0.18f)
        fillColor = c.onPrimaryContainer
        ratio = IntakeMath.progress(total.kcal, plan.kcal.toDouble()).toFloat()
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    heroBody.addView(
        heroBar,
        LinearLayout.LayoutParams(MATCH, dp(8f)).apply { topMargin = dp(Space.m) }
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
    col.addView(hero, margin(bottom = Space.m))
    val scanActions = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    scanActions.addView(
        m3Button(
            L.t("ocr_take_photo"), ButtonStyle.TONAL, c, R.drawable.ic_camera,
            fillWidth = true
        ) {
            startCameraCapture()
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    scanActions.addView(
        m3Button(
            L.t("ocr_action"), ButtonStyle.TONAL, c, R.drawable.ic_gallery,
            fillWidth = true
        ) {
            startOcrPicker()
        },
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
    )
    col.addView(
        scanActions,
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.sectionGap) }
    )

    // -------- secondaryContainer nutrient summary, XLPlus 32 --------
    val nutrientCard = m3Card(c.secondaryContainer, Shape.XLPlus, Space.card + Space.xs).apply {
        addView(txt(L.t("nutrients"), TypeRole.TitleLarge.size, c.onSecondaryContainer, heavy = true))
    }
    val macroRows = listOf(
        Triple(L.t("protein"), total.proteinG, plan.proteinG),
        Triple(L.t("carbs"), total.carbsG, plan.carbsG),
        Triple(L.t("fat"), total.fatG, plan.fatG)
    )
    macroRows.forEachIndexed { index, (label, value, target) ->
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        line.addView(
            txt(label, TypeRole.LabelLarge.size, c.onSecondaryContainer, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        line.addView(
            txt(
                fmtOneDecimal(value) + " / " + fmtOneDecimal(target) + " g",
                TypeRole.LabelLarge.size,
                c.onSecondaryContainer,
                heavy = true
            )
        )
        nutrientCard.addView(
            line,
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(if (index == 0) Space.l else Space.m) }
        )
        val bar = BarView(this).apply {
            trackColor = withAlpha(c.onSecondaryContainer, 0.16f)
            fillColor = c.onSecondaryContainer
            ratio = IntakeMath.progress(value, target).toFloat()
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        nutrientCard.addView(
            bar,
            LinearLayout.LayoutParams(MATCH, dp(8f)).apply { topMargin = dp(Space.s) }
        )
    }
    // Sodium is a control ceiling, not a plan target: visually separate it and give the
    // general-adult reference its own progress bar while keeping the same typographic scale.
    val sodiumDivider = View(this).apply {
        background = roundBg(withAlpha(c.onSecondaryContainer, 0.16f), Shape.FULL)
    }
    nutrientCard.addView(
        sodiumDivider,
        LinearLayout.LayoutParams(MATCH, dp(1f)).apply { topMargin = dp(Space.l) }
    )
    val customSodiumLimit = plan.sodiumLimitMg
    val sodiumReference = customSodiumLimit ?: IntakeRules.SODIUM_DAILY_REFERENCE_MG
    val sodiumLine = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    sodiumLine.addView(
        txt(L.t("sodium"), TypeRole.LabelLarge.size, c.onSecondaryContainer, heavy = true),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    sodiumLine.addView(
        m3StatusPill(
            L.t(if (customSodiumLimit != null) "sodium_plan_limit_tag" else "sodium_upper_limit_tag"),
            withAlpha(c.onSecondaryContainer, 0.12f),
            c.onSecondaryContainer
        ),
        LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(Space.s) }
    )
    sodiumLine.addView(
        txt(
            fmtOneDecimal(total.sodiumMg) + " / " + fmtWhole(sodiumReference.toInt()) + " mg",
            TypeRole.LabelLarge.size,
            c.onSecondaryContainer,
            heavy = true
        )
    )
    nutrientCard.addView(
        sodiumLine,
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
    )
    val sodiumBar = BarView(this).apply {
        trackColor = withAlpha(c.onSecondaryContainer, 0.16f)
        fillColor = if (total.sodiumMg > sodiumReference) c.error else c.onSecondaryContainer
        ratio = IntakeMath.progress(total.sodiumMg, sodiumReference).toFloat()
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    nutrientCard.addView(
        sodiumBar,
        LinearLayout.LayoutParams(MATCH, dp(8f)).apply { topMargin = dp(Space.s) }
    )
    nutrientCard.addView(
        txt(
            L.t(if (customSodiumLimit != null) "sodium_plan_limit_note" else "sodium_reference_note"),
            TypeRole.BodySmall.size,
            withAlpha(c.onSecondaryContainer, 0.78f)
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    if (unknownSodiumEntries > 0) {
        nutrientCard.addView(
            txt(
                L.t("sodium_unknown_count", unknownSodiumEntries),
                TypeRole.BodySmall.size,
                withAlpha(c.onSecondaryContainer, 0.78f)
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
    }
    col.addView(nutrientCard, margin(bottom = Space.sectionGap))

    // -------- Meals section --------
    val mealsHeader = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    mealsHeader.addView(
        View(this).apply { background = roundBg(c.primary, Shape.FULL) },
        LinearLayout.LayoutParams(dp(Size.sectionMarkW), dp(Size.sectionMarkH))
    )
    mealsHeader.addView(
        txt(L.t("meals"), TypeRole.TitleLarge.size, c.onSurface, heavy = true),
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
    )
    mealsHeader.addView(
        txt(L.entriesCount(entries.size), TypeRole.BodyMedium.size, c.onSurfaceVariant)
    )
    mealsHeader.addView(
        m3Button(L.t("barcode_home_action"), ButtonStyle.TEXT, c, R.drawable.ic_barcode) {
            startBarcodeCapture()
        },
        LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(Space.xs) }
    )
    col.addView(mealsHeader, margin(bottom = Space.xs))
    for ((mealIndex, meal) in Meal.entries.withIndex()) {
        val mealEntries = entries.filter { it.meal == meal }
        val mealTotal = byMeal[meal] ?: Nutrition.ZERO
        val mealBottom = if (mealIndex == Meal.entries.lastIndex) 0f else Space.cardGap
        val mealLabel = L.mealLabel(meal)
        if (mealEntries.isEmpty()) {
            // Compact single-line empty meal: no separate "0 kcal" or No entries block.
            val compact = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Size.listRowMin)
                setPadding(dp(Space.l), dp(Space.xs), dp(Space.xs), dp(Space.xs))
                background = roundBg(c.surfaceContainerLow, Shape.XL)
            }
            compact.addView(
                ImageView(this).apply {
                    setImageResource(mealIcon(meal))
                    setColorFilter(c.primary)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon))
            )
            compact.addView(
                txt(mealLabel, TypeRole.TitleMedium.size, c.onSurface, heavy = true),
                LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
            )
            compact.addView(
                txt(L.t("no_entries"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(Space.xs) }
            )
            compact.addView(
                iconButton(
                    R.drawable.ic_copy,
                    L.t("meal_copy_a11y_format", mealLabel),
                    c.onSurfaceVariant
                ) { confirmCopyPreviousMeal(meal) },
                LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
            )
            compact.addView(
                iconButton(
                    R.drawable.ic_add,
                    L.t("a11y_add_meal_format", mealLabel),
                    c.primary
                ) { openNewIntake(meal) },
                LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
            )
            col.addView(compact, margin(bottom = mealBottom))
            continue
        }
        val card = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
        }
        head.addView(
            ImageView(this).apply {
                setImageResource(mealIcon(meal))
                setColorFilter(c.primary)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon))
        )
        head.addView(
            txt(mealLabel, TypeRole.TitleMedium.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
        )
        head.addView(
            txt(fmtKcal(mealTotal.kcal) + " " + L.t("kcal_unit"), TypeRole.LabelLarge.size, c.onSurface, heavy = true)
        )
        head.addView(
            iconButton(
                R.drawable.ic_copy,
                L.t("meal_copy_a11y_format", mealLabel),
                c.onSurfaceVariant
            ) { confirmCopyPreviousMeal(meal) },
            LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin)).apply {
                marginStart = dp(Space.xs)
            }
        )
        head.addView(
            iconButton(
                R.drawable.ic_add,
                L.t("a11y_add_meal_format", mealLabel),
                c.primary
            ) { openNewIntake(meal) },
            LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin)).apply {
                marginStart = dp(Space.xs)
            }
        )
        card.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for ((i, entry) in mealEntries.withIndex()) {
            rows.addView(
                todayEntryRow(entry, i, mealEntries.size),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = if (i == 0) 0 else dp(2f) }
            )
        }
        card.addView(rows, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) })
        col.addView(card, margin(bottom = mealBottom))
    }
    return scroll
}

/** Copies the most recent earlier day's entries for one meal into the selected day. */
private fun MainActivity.confirmCopyPreviousMeal(meal: Meal) {
    val targetDay = selectedEpochDay
    val byDay = store.allEntries()
        .filter { it.meal == meal && it.epochDay < targetDay }
        .groupBy { it.epochDay }
    val previous = byDay.maxByOrNull { it.key } ?: run {
        toast(L.t("meal_copy_none", L.mealLabel(meal)))
        return
    }
    val source = previous.value
    MdDialog(this, c)
        .title(L.t("meal_copy_title", L.mealLabel(meal)))
        .body(L.t("meal_copy_body", source.size, displayDate(previous.key)))
        .negative(L.t("cancel"))
        .positive(L.t("meal_copy_action")) {
            try {
                val stamp = System.currentTimeMillis()
                val copies = source.mapIndexed { index, entry ->
                    entry.copy(
                        id = 0L,
                        epochDay = targetDay,
                        createdAt = stamp + index,
                        note = "",
                        eatenMinute = null
                    )
                }
                store.insertEntries(copies)
                toast(L.t("meal_copy_done", copies.size))
                render(false)
            } catch (e: Exception) {
                toast(L.t("meal_copy_failed"))
            }
        }
        .show()
}

private fun MainActivity.todayEntryRow(entry: IntakeEntry, index: Int, count: Int): View {
    val radii = when {
        count == 1 -> floatArrayOf(Shape.L, Shape.L, Shape.L, Shape.L)
        index == 0 -> floatArrayOf(Shape.L, Shape.L, Shape.XS, Shape.XS)
        index == count - 1 -> floatArrayOf(Shape.XS, Shape.XS, Shape.L, Shape.L)
        else -> floatArrayOf(Shape.XS, Shape.XS, Shape.XS, Shape.XS)
    }
    val title = L.foodName(entry.foodKey, entry.foodName)
    val timeText = entry.eatenMinute?.let { IntakeRules.formatEatenMinute(it) }
    val serving = L.foodServing(entry.foodKey, entry.serving)
    val scaledAmount = IntakeRules.scaledServingAmount(serving, entry.quantity)
    val multiplier = "×" + formatQuantity(entry.quantity)
    val showMultiplier = abs(entry.quantity - 1.0) > 0.0001
    val scaledText = scaledAmount?.let { fmtGrams(it.value) + " " + it.unit }
    val amountSummary = when {
        scaledText != null -> scaledText + if (showMultiplier) " · $multiplier" else ""
        showMultiplier -> "$multiplier · $serving"
        else -> serving
    }
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(Size.listRowMin)
        setPadding(dp(Space.l), dp(Space.s), dp(Space.s), dp(Space.s))
        background = rippleBgCorners(
            c.surfaceContainerHigh, radii, withAlpha(c.onSurface, StateLayer.PRESSED)
        )
        isClickable = true
        isFocusable = true
        contentDescription = buildString {
            if (timeText != null) append(timeText).append(", ")
            append(title).append(", ").append(amountSummary).append(", ")
            append(fmtKcal(entry.total.kcal)).append(' ').append(L.t("kcal_unit"))
            if (entry.estimated) append(", ").append(L.t("estimated_tag"))
        }
        setOnClickListener { openEditIntake(entry.id) }
    }
    val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val titleRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    if (timeText != null) {
        titleRow.addView(
            txt(timeText, TypeRole.LabelMedium.size, c.onSurfaceVariant, heavy = true),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(Space.xs) }
        )
    }
    titleRow.addView(
        txt(title, TypeRole.BodyLarge.size, c.onSurface, medium = true),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    if (entry.estimated) {
        titleRow.addView(
            m3StatusPill(
                L.t("estimated_tag"),
                withAlpha(c.onSurface, 0.10f),
                c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(Space.xs) }
        )
    }
    textCol.addView(titleRow)
    if (scaledText != null) {
        val amountRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        amountRow.addView(
            txt(scaledText, TypeRole.BodyMedium.size, c.onSurface, medium = true)
        )
        if (showMultiplier) {
            amountRow.addView(
                txt(" · $multiplier", TypeRole.BodySmall.size, c.onSurfaceVariant)
            )
        }
        textCol.addView(
            amountRow,
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
        )
    } else {
        textCol.addView(
            txt(
                if (showMultiplier) "$multiplier · $serving" else serving,
                TypeRole.BodyMedium.size,
                c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
        )
    }
    if (entry.note.isNotBlank()) {
        textCol.addView(
            txt(entry.note, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
    }
    if (!entry.sodiumKnown) {
        textCol.addView(
            txt(L.t("sodium_unknown_entry_note"), TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
        )
    }
    row.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))
    row.addView(
        txt(
            fmtKcal(entry.total.kcal) + " " + L.t("kcal_unit"),
            TypeRole.LabelLarge.size,
            c.onSurface,
            heavy = true
        ),
        LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(Space.s) }
    )
    row.addView(
        ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_right)
            setColorFilter(c.onSurfaceVariant)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },
        LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon)).apply { marginStart = dp(Space.xs) }
    )
    return row
}

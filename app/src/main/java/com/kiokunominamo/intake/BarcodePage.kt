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
import android.widget.ScrollView
import android.widget.TextView
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.StateLayer
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha

internal sealed class BarcodeStatus {
    data object Decoding : BarcodeStatus()
    data class Matched(val code: String, val format: String, val food: Food) : BarcodeStatus()
    data class Unmatched(
        val code: String,
        val format: String,
        val conflictFoodName: String? = null
    ) : BarcodeStatus()
    data object Failed : BarcodeStatus()
}

/**
 * Barcode-only path: ZXing decodes in the UI process, then the code either logs its linked food
 * or helps bind a new package code. No OCR worker / ONNX process is involved.
 */
internal fun MainActivity.buildBarcodePage(): View {
    if (barcodeBindingCode != null) return buildBarcodeBindingPicker()
    val status = barcodeStatus ?: BarcodeStatus.Decoding
    val (scroll, col) = pageScroll()
    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    top.addView(
        iconButton(R.drawable.ic_back, L.t("a11y_back"), c.onSurface) { leaveBarcode() },
        LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
    )
    top.addView(
        txt(L.t("barcode_title"), TypeRole.HeadlineSmall.size, c.onSurface, heavy = true),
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
        txt(L.t("barcode_eyebrow"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true)
    )
    val heroMain: String
    val heroSupport: String
    val heroIcon: Int
    when (status) {
        BarcodeStatus.Decoding -> {
            heroMain = L.t("barcode_decoding_title")
            heroSupport = L.t("barcode_zxing_only")
            heroIcon = R.drawable.ic_barcode
        }
        is BarcodeStatus.Matched -> {
            heroMain = L.foodName(status.food.builtInKey, status.food.name)
            heroSupport = status.code + " · " + status.format
            heroIcon = R.drawable.ic_check_circle
        }
        is BarcodeStatus.Unmatched -> {
            heroMain = status.code
            heroSupport = status.format + " · " + L.t("barcode_unlinked_title")
            heroIcon = R.drawable.ic_barcode
        }
        BarcodeStatus.Failed -> {
            heroMain = L.t("barcode_not_found_title")
            heroSupport = L.t("barcode_not_found_hint")
            heroIcon = R.drawable.ic_warning
        }
    }
    heroBody.addView(
        txt(heroMain, TypeRole.HeadlineMedium.size, c.onPrimaryContainer, heavy = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(Space.s)
            marginEnd = dp(Size.heroOrb + Space.m)
        }
    )
    heroBody.addView(
        txt(heroSupport, TypeRole.BodyMedium.size, c.onPrimaryContainer, medium = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    hero.addView(heroBody, FrameLayout.LayoutParams(MATCH, WRAP))
    val orb = ImageView(this).apply {
        setImageResource(heroIcon)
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

    when (status) {
        BarcodeStatus.Decoding -> {
            col.addView(
                txt(L.t("barcode_decoding_hint"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
            )
            col.addView(
                m3Button(L.t("cancel"), ButtonStyle.TEXT, c) { leaveBarcode() },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
        }
        is BarcodeStatus.Matched -> {
            val food = status.food
            val serving = L.foodServing(food.builtInKey, food.serving)
            val foodCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
            foodCard.addView(
                txt(L.t("per_serving_format", serving), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true)
            )
            foodCard.addView(
                txt(
                    fmtKcal(food.unit.kcal) + " " + L.t("kcal_unit"),
                    TypeRole.TitleLarge.size,
                    c.onSurface,
                    heavy = true
                ),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
            )
            foodCard.addView(
                txt(
                    L.t(
                        "per_serving_nutrients_format",
                        fmtGrams(food.unit.proteinG), fmtGrams(food.unit.carbsG),
                        fmtGrams(food.unit.fatG), fmtGrams(food.unit.sodiumMg)
                    ),
                    TypeRole.BodySmall.size,
                    c.onSurfaceVariant
                ),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
            )
            col.addView(foodCard, margin(bottom = Space.l))

            col.addView(
                m3Button(L.t("barcode_log_action"), ButtonStyle.FILLED, c, R.drawable.ic_add) {
                    barcodeGeneration++
                    barcodeImage?.let { if (!it.isRecycled) it.recycle() }
                    barcodeImage = null
                    barcodeStatus = null
                    barcodeTargetFoodId = null
                    openEditorWithRecognizedFood(food)
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )

            val barcodes = store.barcodesForFood(food.id)
            if (barcodes.isNotEmpty()) {
                col.addView(
                    m3SectionHeader(L.t("barcode_linked_codes", barcodes.size), "", c),
                    margin(top = Space.l, bottom = Space.s)
                )
                val listCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.s)
                for ((index, b) in barcodes.withIndex()) {
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(Size.touchMin)
                        setPadding(dp(Space.m), dp(Space.xs), dp(Space.xs), dp(Space.xs))
                        background = rippleBg(
                            c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED)
                        )
                    }
                    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    texts.addView(
                        txt(b.code, TypeRole.BodyLarge.size, c.onSurface, medium = true).apply {
                            setTextIsSelectable(true)
                        }
                    )
                    if (b.format.isNotBlank()) {
                        texts.addView(
                            txt(b.format, TypeRole.BodySmall.size, c.onSurfaceVariant)
                        )
                    }
                    row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
                    row.addView(
                        iconButton(
                            R.drawable.ic_delete,
                            L.t("barcode_remove_format", b.code),
                            c.error
                        ) {
                            store.deleteBarcode(b.id)
                            val remaining = store.barcodesForFood(food.id)
                            barcodeStatus = if (remaining.none { it.code == status.code }) {
                                BarcodeStatus.Unmatched(status.code, status.format, null)
                            } else {
                                status.copy(food = store.foodById(food.id) ?: food)
                            }
                            render(false)
                        },
                        LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
                    )
                    listCard.addView(
                        row,
                        LinearLayout.LayoutParams(MATCH, WRAP).apply {
                            topMargin = if (index == 0) 0 else dp(2f)
                        }
                    )
                }
                col.addView(listCard, margin(bottom = Space.s))
            }
            col.addView(
                m3Button(
                    L.t("barcode_add_another"), ButtonStyle.TONAL, c, R.drawable.ic_barcode
                ) { startBarcodeCapture(food.id) },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
            val scanAgain = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            scanAgain.addView(
                m3Button(
                    L.t("barcode_scan_another"), ButtonStyle.TEXT, c, R.drawable.ic_barcode,
                    fillWidth = true
                ) { startBarcodeCapture() },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            scanAgain.addView(
                m3Button(
                    L.t("barcode_gallery_action"), ButtonStyle.TEXT, c, R.drawable.ic_gallery,
                    fillWidth = true
                ) { startBarcodePicker() },
                LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
            )
            col.addView(
                scanAgain,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
            )
        }
        is BarcodeStatus.Unmatched -> {
            val conflictFood = status.conflictFoodName.orEmpty()
            if (conflictFood.isNotEmpty()) {
                val conflict = m3Card(c.errorContainer, Shape.XL, Space.card)
                conflict.addView(
                    txt(
                        L.t("barcode_conflict_format", conflictFood),
                        TypeRole.BodyMedium.size,
                        c.onErrorContainer,
                        heavy = true
                    )
                )
                col.addView(conflict, margin(bottom = Space.m))
            }
            col.addView(
                txt(L.t("barcode_unlinked_hint"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
            )
            col.addView(
                m3Button(L.t("barcode_link_action"), ButtonStyle.FILLED, c, R.drawable.ic_foods) {
                    barcodeBindingCode = status.code
                    barcodeBindingFormat = status.format
                    render(false)
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            actions.addView(
                m3Button(
                    L.t("barcode_camera_action"), ButtonStyle.TONAL, c, R.drawable.ic_barcode,
                    fillWidth = true
                ) { startBarcodeCapture() },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            actions.addView(
                m3Button(
                    L.t("barcode_gallery_action"), ButtonStyle.TONAL, c, R.drawable.ic_gallery,
                    fillWidth = true
                ) { startBarcodePicker() },
                LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
            )
            col.addView(
                actions,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
        }
        BarcodeStatus.Failed -> {
            col.addView(
                txt(L.t("barcode_retry_hint"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
            )
            col.addView(
                m3Button(
                    L.t("barcode_camera_action"), ButtonStyle.FILLED, c, R.drawable.ic_barcode
                ) { startBarcodeCapture() },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            col.addView(
                m3Button(
                    L.t("barcode_gallery_action"), ButtonStyle.TONAL, c, R.drawable.ic_gallery
                ) { startBarcodePicker() },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
        }
    }
    col.addView(
        txt(L.t("barcode_zxing_only"), TypeRole.BodySmall.size, c.onSurfaceVariant),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.sectionGap) }
    )
    return scroll
}

private fun MainActivity.buildBarcodeBindingPicker(): View {
    val bindingCode = barcodeBindingCode ?: return buildBarcodePage()
    val bindingFormat = barcodeBindingFormat
    val (scroll, col) = pageScroll()
    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    top.addView(
        iconButton(R.drawable.ic_back, L.t("a11y_back"), c.onSurface) {
            barcodeBindingCode = null
            barcodeBindingFormat = ""
            render(false)
        },
        LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
    )
    top.addView(
        txt(L.t("barcode_choose_food"), TypeRole.HeadlineSmall.size, c.onSurface, heavy = true),
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
    )
    col.addView(top, margin(bottom = Space.m))
    col.addView(
        txt(
            L.t("barcode_bind_hint", bindingCode, bindingFormat),
            TypeRole.BodyMedium.size,
            c.onSurfaceVariant
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
    )
    val search = fullRoundField(
        c, "", L.t("search_food_hint"), InputType.TYPE_CLASS_TEXT
    ).apply {
        setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_foods, 0, 0, 0)
        compoundDrawablePadding = dp(Space.s)
    }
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
                contentDescription = L.t("barcode_bind_to_format", food.name)
                setOnClickListener {
                    when (val result = store.bindBarcode(food.id, bindingCode, bindingFormat)) {
                        is BarcodeBindResult.Bound, is BarcodeBindResult.AlreadyOnFood -> {
                            barcodeBindingCode = null
                            barcodeBindingFormat = ""
                            barcodeStatus = BarcodeStatus.Matched(bindingCode, bindingFormat, food)
                            toast(L.t("barcode_linked"))
                            render(false)
                        }
                        is BarcodeBindResult.Conflict -> {
                            barcodeBindingCode = null
                            barcodeBindingFormat = ""
                            barcodeStatus = BarcodeStatus.Unmatched(
                                bindingCode, bindingFormat, result.existingFoodName
                            )
                            render(false)
                        }
                        BarcodeBindResult.FoodMissing -> toast(L.t("barcode_bind_failed"))
                    }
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
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(c.onSurfaceVariant)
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

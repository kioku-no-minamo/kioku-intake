package com.kiokunominamo.intake

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha

private fun OcrError.localizedMessage(): String = when (this) {
    OcrError.IMAGE_UNREADABLE -> L.t("ocr_error_image")
    OcrError.MODEL_COPY_FAILED -> L.t("ocr_error_model")
    OcrError.ENGINE_INIT_FAILED -> L.t("ocr_error_engine")
    OcrError.RECOGNITION_FAILED -> L.t("ocr_error_recognition")
    OcrError.WORKER_FAILED -> L.t("ocr_error_worker")
}

private fun MainActivity.ocrPreview(bitmap: Bitmap, maxHeightDp: Float): View {
    val card = m3Card(c.surfaceContainerLow, Shape.XL, Space.s)
    val image = ImageView(this).apply {
        setImageBitmap(bitmap)
        scaleType = ImageView.ScaleType.FIT_CENTER
        adjustViewBounds = true
        maxHeight = dp(maxHeightDp)
        background = roundBg(c.surfaceContainerHigh, Shape.L)
        clipToOutline = true
        outlineProvider = ViewOutlineProvider.BACKGROUND
        contentDescription = L.t("ocr_preview_desc")
    }
    card.addView(image, LinearLayout.LayoutParams(MATCH, WRAP))
    return card
}

private fun MainActivity.ocrReviewPill(): android.widget.TextView =
    m3StatusPill(L.t("ocr_needs_review"), c.errorContainer, c.onErrorContainer)

internal fun MainActivity.buildScanPage(): View {
    val (scroll, col) = pageScroll(bottomDp = Space.xxl + Space.xl)
    val status = scanStatus
    val failed = status is ScanStatus.Failed

    val topRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    topRow.addView(
        iconButton(R.drawable.ic_back, L.t("a11y_back"), c.onSurface) { leaveOcr() },
        LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
    )
    topRow.addView(
        txt(L.t("ocr_title"), TypeRole.HeadlineSmall.size, c.onSurface, heavy = true),
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
    )
    col.addView(topRow, margin(bottom = Space.m))

    // The single main-conclusion hero for this screen. Failure uses errorContainer,
    // pending uses primaryContainer, and success uses primaryContainer with the honest
    // "found / needs review" conclusion.
    val hero = FrameLayout(this).apply {
        background = roundBgCorners(
            if (failed) c.errorContainer else c.primaryContainer,
            floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
        )
        clipToOutline = true
        outlineProvider = ViewOutlineProvider.BACKGROUND
    }
    val onHero = if (failed) c.onErrorContainer else c.onPrimaryContainer
    val heroBody = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(Space.xl), dp(Space.l + Space.xs), dp(Space.xl), dp(Space.xl))
    }
    val heroLabel: String
    val heroMain: String
    val heroSupport: String
    val heroIcon: Int
    when (status) {
        is ScanStatus.Ready -> {
            val draft = status.draft
            heroLabel = L.t("ocr_result_label")
            heroMain = L.t("ocr_found_summary", draft.presentCount(), draft.needsReviewCount())
            heroSupport = if (status.meanConfidence >= 0) L.t("ocr_mean_conf", status.meanConfidence) else ""
            heroIcon = R.drawable.ic_check_circle
        }
        is ScanStatus.Failed -> {
            heroLabel = L.t("ocr_title")
            heroMain = L.t("ocr_failed_title")
            heroSupport = status.error.localizedMessage()
            heroIcon = R.drawable.ic_warning
        }
        else -> {
            heroLabel = L.t("ocr_title")
            heroMain = if (scanImage == null) L.t("ocr_preparing") else L.t("ocr_analyzing")
            heroSupport = L.t("ocr_engine_subtitle")
            heroIcon = R.drawable.ic_scan
        }
    }
    heroBody.addView(txt(heroLabel, TypeRole.TitleMedium.size, onHero, heavy = true))
    heroBody.addView(
        txt(
            heroMain,
            if (status is ScanStatus.Ready) TypeRole.HeadlineSmall.size else TypeRole.DisplaySmall.size,
            onHero,
            heavy = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(Space.s)
            marginEnd = dp(Size.heroOrb + Space.m)
        }
    )
    if (heroSupport.isNotEmpty()) {
        heroBody.addView(
            txt(heroSupport, TypeRole.BodyMedium.size, onHero, medium = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    if (status is ScanStatus.Processing || status is ScanStatus.Idle) {
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(onHero)
            minimumHeight = dp(8f)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        heroBody.addView(
            progress,
            LinearLayout.LayoutParams(MATCH, dp(8f)).apply { topMargin = dp(Space.m) }
        )
    }
    hero.addView(heroBody, FrameLayout.LayoutParams(MATCH, WRAP))
    val orb = ImageView(this).apply {
        setImageResource(heroIcon)
        setColorFilter(onHero)
        val p = dp(Space.l)
        setPadding(p, p, p, p)
        background = roundBg(withAlpha(onHero, 0.10f), Shape.FULL)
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

    when (status) {
        is ScanStatus.Ready -> {
            scanImage?.let {
                col.addView(ocrPreview(it, 280f), margin(bottom = Space.l))
            }
            val draft = status.draft
            val reviewCard = m3Card(c.secondaryContainer, Shape.XLPlus, Space.card + Space.xs)
            val hint = if (draft.presentCount() == 0) L.t("ocr_no_text_hint") else L.t("ocr_review_hint")
            reviewCard.addView(
                txt(hint, TypeRole.BodyMedium.size, c.onSecondaryContainer, medium = true)
            )
            reviewCard.addView(
                txt(L.t("ocr_privacy"), TypeRole.BodySmall.size, c.onSecondaryContainer).apply {
                    setPadding(0, dp(Space.s), 0, 0)
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            val noticeKeys = listOf(
                OcrNotice.MULTIPLE_TABLES to "ocr_notice_multiple_tables",
                OcrNotice.ROTATED_FOR_OCR to "ocr_notice_rotated",
                OcrNotice.TEXT_REPAIRED to "ocr_notice_repaired",
                OcrNotice.INFERRED_FROM_ROW to "ocr_notice_inferred"
            )
            for ((notice, key) in noticeKeys) {
                if (notice in draft.notices) {
                    reviewCard.addView(
                        txt(L.t(key), TypeRole.BodyMedium.size, c.onSecondaryContainer, medium = true).apply {
                            setPadding(0, dp(Space.s), 0, 0)
                        },
                        LinearLayout.LayoutParams(MATCH, WRAP)
                    )
                }
            }
            col.addView(reviewCard, margin(bottom = Space.sectionGap))

            val barcodeCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
            barcodeCard.addView(
                txt(L.t("ocr_barcode_title"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true)
            )
            val barcode = status.barcode
            if (barcode != null) {
                barcodeCard.addView(
                    txt(barcode.value, TypeRole.HeadlineSmall.size, c.onSurface, heavy = true).apply {
                        setTextIsSelectable(true)
                        setPadding(0, dp(Space.xs), 0, 0)
                    },
                    LinearLayout.LayoutParams(MATCH, WRAP)
                )
                barcodeCard.addView(
                    txt(
                        L.t("ocr_barcode_format", barcode.displayFormat),
                        TypeRole.BodySmall.size,
                        c.onSurfaceVariant
                    ).apply { setPadding(0, dp(Space.xs), 0, 0) },
                    LinearLayout.LayoutParams(MATCH, WRAP)
                )
                val linkedFood = store.foodForBarcode(barcode.value)
                barcodeCard.addView(
                    txt(
                        if (linkedFood != null) {
                            L.t(
                                "ocr_barcode_linked_format",
                                L.foodName(linkedFood.builtInKey, linkedFood.name)
                            )
                        } else {
                            L.t("ocr_barcode_unlinked")
                        },
                        TypeRole.BodySmall.size,
                        if (linkedFood != null) c.primary else c.onSurfaceVariant,
                        medium = true
                    ).apply { setPadding(0, dp(Space.xs), 0, 0) },
                    LinearLayout.LayoutParams(MATCH, WRAP)
                )
            } else {
                barcodeCard.addView(
                    txt(L.t("ocr_barcode_none"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                        setPadding(0, dp(Space.xs), 0, 0)
                    },
                    LinearLayout.LayoutParams(MATCH, WRAP)
                )
            }
            col.addView(barcodeCard, margin(bottom = Space.sectionGap))

            col.addView(
                m3SectionHeader(L.t("ocr_edit_fields"), "", c),
                margin(bottom = Space.m)
            )
            val formCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
            val decimal = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            val nameField = fullRoundField(c, draft.name, L.t("food_name_hint"), InputType.TYPE_CLASS_TEXT)
            val servingField = fullRoundField(c, draft.serving, L.t("serving_hint"), InputType.TYPE_CLASS_TEXT)
            val kcalField = fullRoundField(c, draft.kcal, "0", decimal)
            val proteinField = fullRoundField(c, draft.protein, "0", decimal)
            val carbsField = fullRoundField(c, draft.carbs, "0", decimal)
            val fatField = fullRoundField(c, draft.fat, "0", decimal)
            val sodiumField = fullRoundField(c, draft.sodiumMg, "0", decimal)
            val confidence = listOf(
                draft.name to draft.nameConfidence,
                draft.serving to draft.servingConfidence,
                draft.kcal to draft.kcalConfidence,
                draft.protein to draft.proteinConfidence,
                draft.carbs to draft.carbsConfidence,
                draft.fat to draft.fatConfidence,
                draft.sodiumMg to draft.sodiumConfidence
            )
            fun addOcrField(
                labelKey: String,
                field: EditText,
                value: String,
                fieldConfidence: Int,
                first: Boolean = false
            ) {
                val needsReview = value.isBlank() || fieldConfidence < OcrParser.CONFIDENCE_REVIEW
                val head = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                head.addView(
                    txt(L.t(labelKey), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                if (needsReview) {
                    head.addView(ocrReviewPill())
                    field.contentDescription = L.t(labelKey) + ", " + L.t("ocr_needs_review")
                } else {
                    field.contentDescription = L.t(labelKey)
                }
                formCard.addView(
                    head,
                    LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        topMargin = dp(if (first) 0f else Space.m)
                    }
                )
                formCard.addView(
                    field,
                    LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
                )
            }
            val labels = listOf(
                "food_name", "serving_label", "energy_kcal", "protein_g", "carbs_g", "fat_g", "sodium_mg"
            )
            val fields = listOf(
                nameField, servingField, kcalField, proteinField, carbsField, fatField, sodiumField
            )
            for (i in fields.indices) {
                addOcrField(labels[i], fields[i], confidence[i].first, confidence[i].second, first = i == 0)
            }
            val error = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
                visibility = View.GONE
                setPadding(0, dp(Space.s), 0, 0)
            }
            formCard.addView(error, LinearLayout.LayoutParams(MATCH, WRAP))
            col.addView(formCard)

            val save = m3Button(
                L.t("ocr_save_continue"), ButtonStyle.FILLED, c, R.drawable.ic_check
            ) {
                when (
                    val result = IntakeRules.validateCustomFood(
                        nameField.text.toString(),
                        servingField.text.toString(),
                        kcalField.text.toString(),
                        proteinField.text.toString(),
                        carbsField.text.toString(),
                        fatField.text.toString(),
                        sodiumField.text.toString()
                    )
                ) {
                    is IntakeResult.Valid -> {
                        try {
                            val id = store.saveCustomFood(result.value)
                            val saved = store.foodById(id) ?: result.value.copy(id = id)
                            val scannedBarcode = status.barcode
                            if (scannedBarcode == null) {
                                toast(L.t("ocr_food_saved"))
                            } else {
                                when (val bound = store.bindBarcode(id, scannedBarcode.value, scannedBarcode.displayFormat)) {
                                    is BarcodeBindResult.Bound, is BarcodeBindResult.AlreadyOnFood ->
                                        toast(L.t("ocr_food_saved_barcode"))
                                    is BarcodeBindResult.Conflict ->
                                        toast(L.t("ocr_food_saved_barcode_conflict", bound.existingFoodName))
                                    BarcodeBindResult.FoodMissing -> toast(L.t("ocr_food_saved"))
                                }
                            }
                            openEditorWithRecognizedFood(saved)
                        } catch (e: Exception) {
                            error.text = e.message ?: L.t("ocr_error_recognition")
                            error.visibility = View.VISIBLE
                        }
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
            val secondary = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val retake = m3Button(
                L.t("ocr_take_again"), ButtonStyle.TONAL, c, R.drawable.ic_camera
            ) { startCameraCapture() }
            secondary.addView(
                retake,
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            secondary.addView(
                m3Button(L.t("ocr_choose_again"), ButtonStyle.TONAL, c, R.drawable.ic_gallery) {
                    startOcrPicker()
                },
                LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
            )
            col.addView(secondary, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) })
            col.addView(
                m3Button(L.t("cancel"), ButtonStyle.TEXT, c) { leaveOcr() },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
            )

            col.addView(
                m3SectionHeader(L.t("ocr_raw_title"), "", c),
                margin(top = Space.sectionGap, bottom = Space.m)
            )
            val rawCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
            rawCard.addView(
                txt(
                    if (status.rawText.isBlank()) L.t("ocr_raw_empty") else status.rawText,
                    TypeRole.BodyMedium.size,
                    if (status.rawText.isBlank()) c.onSurfaceVariant else c.onSurface
                ).apply {
                    setTextIsSelectable(true)
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            col.addView(rawCard)
        }
        is ScanStatus.Failed -> {
            scanImage?.let {
                col.addView(ocrPreview(it, 320f), margin(bottom = Space.l))
            }
            val retake = m3Button(
                L.t("ocr_take_again"), ButtonStyle.FILLED, c, R.drawable.ic_camera
            ) { startCameraCapture() }
            col.addView(
                retake,
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            val choose = m3Button(
                L.t("ocr_choose_again"), ButtonStyle.TONAL, c, R.drawable.ic_gallery
            ) { startOcrPicker() }
            col.addView(
                choose,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
            val manual = m3Button(L.t("new_intake"), ButtonStyle.OUTLINED, c, R.drawable.ic_add) {
                openNewIntake()
            }
            col.addView(
                manual,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
        }
        else -> {
            scanImage?.let {
                col.addView(ocrPreview(it, 360f), margin(bottom = Space.l))
            }
            val info = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.xs)
            info.addView(txt(L.t("ocr_privacy"), TypeRole.BodyMedium.size, c.onSurface, medium = true))
            col.addView(info)
        }
    }
    return scroll
}

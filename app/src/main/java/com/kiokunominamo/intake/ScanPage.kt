package com.kiokunominamo.intake

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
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

/**
 * View state for the Scan page's conversion controls. [draft] is the live editable draft: its
 * five nutrient values are in the currently displayed energy unit and on [basis], so it can be
 * used for the hero counts and rebuilt fields. A session is tied to one [ScanStatus.Ready]
 * instance, so a new OCR result starts clean while re-rendering the same result keeps toggles
 * and user edits. Pure arithmetic lives in [OcrConversions].
 */
private class OcrConvertSession(val status: ScanStatus.Ready) {
    val original: OcrDraft = status.draft
    val originalBasis: OcrBasis = status.draft.basis
    val originalServing: String = status.draft.serving
    val originalServingAmount: String = status.draft.servingAmount
    val originalServingUnit: OcrServingUnit = status.draft.servingUnit
    val unitLocked: Boolean = status.draft.servingUnit != OcrServingUnit.UNKNOWN ||
        status.draft.basis == OcrBasis.PER_100_G || status.draft.basis == OcrBasis.PER_100_ML
    var draft: OcrDraft = status.draft.copy(
        energyKj = status.draft.energyKj.ifBlank {
            if (status.draft.kcal.isNotBlank()) OcrConversions.kcalToKj(status.draft.kcal) else ""
        }
    )
    var energyUnit: OcrEnergyUnit = OcrEnergyUnit.KCAL
    var basis: OcrBasis = status.draft.basis
    var unit: OcrServingUnit = when {
        status.draft.servingUnit == OcrServingUnit.GRAM ||
            status.draft.servingUnit == OcrServingUnit.MILLILITER -> status.draft.servingUnit
        status.draft.basis == OcrBasis.PER_100_ML -> OcrServingUnit.MILLILITER
        else -> OcrServingUnit.GRAM
    }
    var servingAmountText: String = status.draft.servingAmount
    var lastValidServingAmount: String =
        if (OcrConversions.validServingAmount(status.draft.servingAmount)) status.draft.servingAmount else ""
    /** Serving description to show in the "scaled using ..." hint; empty = default hint. */
    var basisNotice: String = ""
    var errorText: String = ""
    var nrvMessage: String = ""
}

private var ocrConvertSession: OcrConvertSession? = null

internal fun MainActivity.buildScanPage(): View {
    val (scroll, col) = pageScroll(bottomDp = Space.xxl + Space.xl)
    val status = scanStatus
    val failed = status is ScanStatus.Failed
    val session: OcrConvertSession? = if (status is ScanStatus.Ready) {
        ocrConvertSession?.takeIf { it.status === status }
            ?: OcrConvertSession(status).also { ocrConvertSession = it }
    } else null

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
            val draft = session?.draft ?: status.draft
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
    val heroMainView = txt(
        heroMain,
        if (status is ScanStatus.Ready) TypeRole.HeadlineSmall.size else TypeRole.DisplaySmall.size,
        onHero,
        heavy = true
    )
    heroBody.addView(
        heroMainView,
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
            val active = session ?: OcrConvertSession(status).also { ocrConvertSession = it }
            val draft = active.draft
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
            fun energyLabelKey(): String =
                if (active.energyUnit == OcrEnergyUnit.KJ) "ocr_convert_energy_kj" else "energy_kcal"
            val energyInitial = if (active.energyUnit == OcrEnergyUnit.KJ) draft.energyKj else draft.kcal
            val nameField = fullRoundField(c, draft.name, L.t("food_name_hint"), InputType.TYPE_CLASS_TEXT)
            val servingField = fullRoundField(c, draft.serving, L.t("serving_hint"), InputType.TYPE_CLASS_TEXT)
            val kcalField = fullRoundField(c, energyInitial, "0", decimal)
            val proteinField = fullRoundField(c, draft.protein, "0", decimal)
            val carbsField = fullRoundField(c, draft.carbs, "0", decimal)
            val fatField = fullRoundField(c, draft.fat, "0", decimal)
            val sodiumField = fullRoundField(c, draft.sodiumMg, "0", decimal)
            val confidence = listOf(
                draft.name to draft.nameConfidence,
                draft.serving to draft.servingConfidence,
                energyInitial to draft.kcalConfidence,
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
            ): TextView {
                val needsReview = value.isBlank() || fieldConfidence < OcrParser.CONFIDENCE_REVIEW
                val head = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val labelView = txt(L.t(labelKey), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true)
                head.addView(
                    labelView,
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
                return labelView
            }
            val labels = listOf(
                "food_name", "serving_label", energyLabelKey(), "protein_g", "carbs_g", "fat_g", "sodium_mg"
            )
            val fields = listOf(
                nameField, servingField, kcalField, proteinField, carbsField, fatField, sodiumField
            )
            val labelViews = ArrayList<TextView>(fields.size)
            for (i in fields.indices) {
                labelViews.add(
                    addOcrField(labels[i], fields[i], confidence[i].first, confidence[i].second, first = i == 0)
                )
            }
            val energyLabelView = labelViews[2]
            val energyNeedsReview = energyInitial.isBlank() ||
                draft.kcalConfidence < OcrParser.CONFIDENCE_REVIEW
            val error = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
                visibility = View.GONE
                setPadding(0, dp(Space.s), 0, 0)
            }
            formCard.addView(error, LinearLayout.LayoutParams(MATCH, WRAP))

            // ---- conversion helpers: energy unit, basis + serving size, NRV backfill ----
            // The live values live in active.draft; every EditText is synced into it so the
            // hero counts and a possible re-render reflect edits and converted values.
            var updating = false
            fun setFieldText(field: EditText, text: String) {
                if (field.text.toString() == text) return
                val wasUpdating = updating
                updating = true
                field.setText(text)
                field.setSelection(text.length)
                updating = wasUpdating
            }
            fun normalizeServingAmount(raw: String): String? =
                OcrConversions.parseDecimal(raw)?.takeIf { it.signum() > 0 }
                    ?.let { OcrConversions.formatDecimal(it) }

            val helperErrorView = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
                visibility = View.GONE
                setPadding(0, dp(Space.s), 0, 0)
            }
            val nrvNoticeView = txt(
                L.t("ocr_convert_nrv_notice"), TypeRole.BodyMedium.size, c.error, medium = true
            ).apply {
                visibility = if (OcrNotice.NRV_BACKFILLED in draft.notices) View.VISIBLE else View.GONE
                setPadding(0, dp(Space.s), 0, 0)
            }
            val nrvMessageView = txt("", TypeRole.BodySmall.size, c.onSurfaceVariant, medium = true).apply {
                visibility = View.GONE
                setPadding(0, dp(Space.s), 0, 0)
            }
            val printedHintView = txt("", TypeRole.BodySmall.size, c.onSurfaceVariant)
            val basisHintView = txt("", TypeRole.BodySmall.size, c.onSurfaceVariant)
            val basisUnknownView = txt(
                L.t("ocr_convert_basis_unknown"), TypeRole.BodySmall.size, c.onSurfaceVariant, medium = true
            )
            val servingAmountField = fullRoundField(c, draft.servingAmount, "0", decimal)

            fun showHelperError(message: String) {
                active.errorText = message
                helperErrorView.text = message
                helperErrorView.visibility = View.VISIBLE
            }
            fun clearHelperError() {
                if (active.errorText.isEmpty() && helperErrorView.visibility != View.VISIBLE) return
                active.errorText = ""
                helperErrorView.visibility = View.GONE
            }
            fun showNrvMessage(message: String) {
                active.nrvMessage = message
                nrvMessageView.text = message
                nrvMessageView.visibility = View.VISIBLE
            }
            fun clearNrvMessage() {
                if (active.nrvMessage.isEmpty() && nrvMessageView.visibility != View.VISIBLE) return
                active.nrvMessage = ""
                nrvMessageView.visibility = View.GONE
            }
            fun clearTransientMessages() {
                clearHelperError()
                clearNrvMessage()
            }
            helperErrorView.text = active.errorText
            helperErrorView.visibility = if (active.errorText.isEmpty()) View.GONE else View.VISIBLE
            nrvMessageView.text = active.nrvMessage
            nrvMessageView.visibility = if (active.nrvMessage.isEmpty()) View.GONE else View.VISIBLE

            fun currentValues(): OcrFormValues = OcrFormValues(
                energy = kcalField.text.toString(),
                protein = proteinField.text.toString(),
                carbs = carbsField.text.toString(),
                fat = fatField.text.toString(),
                sodiumMg = sodiumField.text.toString()
            )

            /**
             * Serving description consistent with the values on [target]: the original label
             * phrase when it still applies, otherwise a clear "30 g"/"30 ml" description that
             * IntakeRules.scaledServingAmount understands.
             */
            fun servingTextFor(target: OcrBasis): String {
                val amountNorm = normalizeServingAmount(active.servingAmountText)
                if (target == OcrBasis.PER_SERVING) {
                    val originalAmountNorm = normalizeServingAmount(active.originalServingAmount)
                    if (active.originalBasis == OcrBasis.PER_SERVING &&
                        amountNorm != null && amountNorm == originalAmountNorm &&
                        active.unit == active.originalServingUnit &&
                        active.originalServing.isNotBlank()
                    ) return active.originalServing
                    val desc = OcrConversions.servingDescription(amountNorm ?: "", active.unit)
                    if (desc.isNotEmpty()) return desc
                    return active.originalServing.ifEmpty { active.servingAmountText }
                }
                if (target == active.originalBasis && active.originalServing.isNotBlank()) {
                    return active.originalServing
                }
                return when (target) {
                    OcrBasis.PER_100_G -> "100 g"
                    OcrBasis.PER_100_ML -> "100 ml"
                    else -> ""
                }
            }

            fun refreshBasisHint() {
                val text = when {
                    active.basis == OcrBasis.UNKNOWN -> ""
                    active.basisNotice.isNotEmpty() -> L.t("ocr_convert_basis_scaled", active.basisNotice)
                    else -> L.t("ocr_convert_basis_hint")
                }
                basisHintView.text = text
                basisHintView.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
            }

            fun refreshPrintedHint() {
                val text = if (active.basis == active.originalBasis) {
                    when {
                        active.original.energyKj.isNotBlank() && active.original.energyKcal.isNotBlank() ->
                            L.t("ocr_convert_printed_both", active.original.energyKj, active.original.energyKcal)
                        active.original.energyKj.isNotBlank() ->
                            L.t("ocr_convert_printed_kj_only", active.original.energyKj)
                        active.original.energyKcal.isNotBlank() ->
                            L.t("ocr_convert_printed_kcal_only", active.original.energyKcal)
                        else -> ""
                    }
                } else ""
                printedHintView.text = text
                printedHintView.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
            }

            var refreshEnergyGroup: () -> Unit = {}
            var refreshBasisGroup: () -> Unit = {}
            var refreshUnitChips: () -> Unit = {}

            fun refreshEnergyUi(syncField: Boolean) {
                if (syncField) {
                    setFieldText(
                        kcalField,
                        if (active.energyUnit == OcrEnergyUnit.KJ) active.draft.energyKj else active.draft.kcal
                    )
                }
                val label = L.t(
                    if (active.energyUnit == OcrEnergyUnit.KJ) "ocr_convert_energy_kj" else "energy_kcal"
                )
                energyLabelView.text = label
                kcalField.contentDescription =
                    if (energyNeedsReview) label + ", " + L.t("ocr_needs_review") else label
                refreshEnergyGroup()
            }

            fun switchEnergyUnit(target: OcrEnergyUnit) {
                if (target == active.energyUnit) return
                val text = kcalField.text.toString().trim()
                if (text.isNotEmpty() && OcrConversions.parseDecimal(text) == null) {
                    showHelperError(L.t("ocr_convert_energy_invalid"))
                    return
                }
                clearTransientMessages()
                active.energyUnit = target
                refreshEnergyUi(syncField = true)
            }

            fun applyScaledValues(converted: OcrFormValues, newBasis: OcrBasis, amountNorm: String) {
                val energyKcal = if (active.energyUnit == OcrEnergyUnit.KCAL) converted.energy
                else OcrConversions.kjToKcal(converted.energy)
                val energyKj = if (active.energyUnit == OcrEnergyUnit.KJ) converted.energy
                else OcrConversions.kcalToKj(converted.energy)
                setFieldText(kcalField, converted.energy)
                setFieldText(proteinField, converted.protein)
                setFieldText(carbsField, converted.carbs)
                setFieldText(fatField, converted.fat)
                setFieldText(sodiumField, converted.sodiumMg)
                setFieldText(servingAmountField, amountNorm)
                active.basis = newBasis
                active.servingAmountText = amountNorm
                active.lastValidServingAmount = amountNorm
                val servingText = servingTextFor(newBasis)
                setFieldText(servingField, servingText)
                active.draft = active.draft.copy(
                    kcal = energyKcal,
                    energyKj = energyKj,
                    protein = converted.protein,
                    carbs = converted.carbs,
                    fat = converted.fat,
                    sodiumMg = converted.sodiumMg,
                    basis = newBasis,
                    serving = servingText,
                    servingAmount = amountNorm,
                    servingUnit = active.unit
                )
                active.basisNotice = if (
                    newBasis != active.originalBasis ||
                    (active.originalBasis == OcrBasis.PER_SERVING &&
                        amountNorm != normalizeServingAmount(active.originalServingAmount))
                ) OcrConversions.servingDescription(amountNorm, active.unit) else ""
                refreshBasisGroup()
                refreshPrintedHint()
                refreshBasisHint()
            }

            fun switchBasis(target: OcrBasis) {
                if (target == active.basis || target == OcrBasis.UNKNOWN ||
                    active.basis == OcrBasis.UNKNOWN
                ) return
                val amountNorm = normalizeServingAmount(servingAmountField.text.toString())
                if (amountNorm == null) {
                    showHelperError(L.t("ocr_convert_serving_size_invalid"))
                    return
                }
                val converted = OcrConversions.convertBasis(currentValues(), active.basis, target, amountNorm)
                if (converted == null) {
                    showHelperError(L.t("ocr_convert_values_invalid"))
                    return
                }
                clearTransientMessages()
                applyScaledValues(converted, target, amountNorm)
            }

            /** Scales every editable nutrient by numerator/denominator; blank stays blank. */
            fun rescaleFields(numerator: String, denominator: String): Boolean {
                fun scaled(text: String): String? =
                    if (text.isBlank()) "" else OcrConversions.scale(text.trim(), numerator, denominator)
                val energy = scaled(kcalField.text.toString()) ?: return false
                val protein = scaled(proteinField.text.toString()) ?: return false
                val carbs = scaled(carbsField.text.toString()) ?: return false
                val fat = scaled(fatField.text.toString()) ?: return false
                val sodium = scaled(sodiumField.text.toString()) ?: return false
                setFieldText(kcalField, energy)
                setFieldText(proteinField, protein)
                setFieldText(carbsField, carbs)
                setFieldText(fatField, fat)
                setFieldText(sodiumField, sodium)
                val energyKcal = if (active.energyUnit == OcrEnergyUnit.KCAL) energy
                else OcrConversions.kjToKcal(energy)
                val energyKj = if (active.energyUnit == OcrEnergyUnit.KJ) energy
                else OcrConversions.kcalToKj(energy)
                active.draft = active.draft.copy(
                    kcal = energyKcal,
                    energyKj = energyKj,
                    protein = protein,
                    carbs = carbs,
                    fat = fat,
                    sodiumMg = sodium
                )
                return true
            }

            fun onServingAmountChanged(raw: String) {
                clearTransientMessages()
                val text = raw.trim()
                active.servingAmountText = text
                active.draft = active.draft.copy(servingAmount = text)
                val normalized = normalizeServingAmount(text) ?: return
                val old = active.lastValidServingAmount
                if (active.basis != OcrBasis.PER_SERVING) {
                    active.lastValidServingAmount = normalized
                    return
                }
                if (old.isNotEmpty() && old != normalized) {
                    if (!rescaleFields(normalized, old)) {
                        showHelperError(L.t("ocr_convert_values_invalid"))
                        return
                    }
                    active.basisNotice = OcrConversions.servingDescription(normalized, active.unit)
                }
                active.lastValidServingAmount = normalized
                active.servingAmountText = normalized
                val servingText = servingTextFor(OcrBasis.PER_SERVING)
                setFieldText(servingField, servingText)
                active.draft = active.draft.copy(
                    serving = servingText,
                    servingAmount = normalized,
                    servingUnit = active.unit
                )
                refreshBasisHint()
            }

            fun changeServingUnit(unit: OcrServingUnit) {
                if (unit == active.unit) return
                active.unit = unit
                clearTransientMessages()
                active.draft = active.draft.copy(servingUnit = unit)
                val normalized = normalizeServingAmount(active.servingAmountText)
                if (active.basis == OcrBasis.PER_SERVING) {
                    if (normalized != null) {
                        val servingText = servingTextFor(OcrBasis.PER_SERVING)
                        setFieldText(servingField, servingText)
                        active.draft = active.draft.copy(serving = servingText, servingUnit = unit)
                        if (active.basisNotice.isNotEmpty()) {
                            active.basisNotice = OcrConversions.servingDescription(normalized, unit)
                        }
                    }
                } else if (active.basis == OcrBasis.PER_100_G || active.basis == OcrBasis.PER_100_ML) {
                    val target = if (unit == OcrServingUnit.MILLILITER) OcrBasis.PER_100_ML else OcrBasis.PER_100_G
                    active.basis = target
                    val servingText = servingTextFor(target)
                    setFieldText(servingField, servingText)
                    active.draft = active.draft.copy(basis = target, serving = servingText, servingUnit = unit)
                    if (active.basisNotice.isNotEmpty() && normalized != null) {
                        active.basisNotice = OcrConversions.servingDescription(normalized, unit)
                    }
                }
                refreshUnitChips()
                refreshBasisGroup()
                refreshPrintedHint()
                refreshBasisHint()
            }

            /**
             * User-triggered GB 28050 backfill. Blank current fields with a recognized NRV% are
             * filled on the label's original basis, scaled to the basis currently shown when it
             * differs, written into the fields, marked Review (64) and flagged with the notice.
             */
            fun fillFromNrv() {
                clearTransientMessages()
                val energyText = kcalField.text.toString().trim()
                val canonicalEnergy = when {
                    energyText.isBlank() -> ""
                    active.energyUnit == OcrEnergyUnit.KCAL -> energyText
                    else -> OcrConversions.kjToKcal(energyText).ifEmpty { energyText }
                }
                val probe = active.draft.copy(
                    kcal = canonicalEnergy,
                    protein = proteinField.text.toString().trim(),
                    carbs = carbsField.text.toString().trim(),
                    fat = fatField.text.toString().trim(),
                    sodiumMg = sodiumField.text.toString().trim()
                )
                val filled = OcrConversions.fillMissingFromNrv(probe)
                if (filled.filled.isEmpty()) {
                    showNrvMessage(L.t("ocr_convert_nrv_none"))
                    return
                }
                val amountForScale = normalizeServingAmount(servingAmountField.text.toString())
                    ?: normalizeServingAmount(active.lastValidServingAmount)
                fun rawToCurrent(raw: String): String? {
                    if (raw.isBlank()) return null
                    if (active.originalBasis == active.basis) return raw
                    if (amountForScale == null) return null
                    return OcrConversions.convertBasisValue(raw, active.originalBasis, active.basis, amountForScale)
                }
                fun withinMax(value: String, max: Double): Boolean {
                    val number = OcrConversions.parseDecimal(value) ?: return false
                    return number <= java.math.BigDecimal.valueOf(max)
                }
                var newDraft = active.draft
                var anyFilled = false
                if (OcrNutrient.ENERGY in filled.filled) {
                    val scaledKcal = rawToCurrent(filled.draft.kcal)
                    val scaledKj = rawToCurrent(filled.draft.energyKj)
                    if (scaledKcal != null && withinMax(scaledKcal, OcrConversions.MAX_KCAL)) {
                        val shown: String
                        val energyKcal: String
                        val energyKj: String
                        if (active.energyUnit == OcrEnergyUnit.KJ && scaledKj != null) {
                            shown = scaledKj
                            energyKj = scaledKj
                            energyKcal = OcrConversions.kjToKcal(scaledKj)
                        } else {
                            shown = scaledKcal
                            energyKcal = scaledKcal
                            energyKj = OcrConversions.kcalToKj(scaledKcal)
                        }
                        setFieldText(kcalField, shown)
                        newDraft = newDraft.copy(
                            kcal = energyKcal,
                            energyKj = energyKj,
                            kcalConfidence = OcrConversions.REVIEW_CONFIDENCE
                        )
                        anyFilled = true
                    }
                }
                if (OcrNutrient.PROTEIN in filled.filled) {
                    val value = rawToCurrent(filled.draft.protein)
                    if (value != null && withinMax(value, OcrConversions.MAX_MACRO_G)) {
                        setFieldText(proteinField, value)
                        newDraft = newDraft.copy(
                            protein = value, proteinConfidence = OcrConversions.REVIEW_CONFIDENCE
                        )
                        anyFilled = true
                    }
                }
                if (OcrNutrient.CARBS in filled.filled) {
                    val value = rawToCurrent(filled.draft.carbs)
                    if (value != null && withinMax(value, OcrConversions.MAX_MACRO_G)) {
                        setFieldText(carbsField, value)
                        newDraft = newDraft.copy(
                            carbs = value, carbsConfidence = OcrConversions.REVIEW_CONFIDENCE
                        )
                        anyFilled = true
                    }
                }
                if (OcrNutrient.FAT in filled.filled) {
                    val value = rawToCurrent(filled.draft.fat)
                    if (value != null && withinMax(value, OcrConversions.MAX_MACRO_G)) {
                        setFieldText(fatField, value)
                        newDraft = newDraft.copy(
                            fat = value, fatConfidence = OcrConversions.REVIEW_CONFIDENCE
                        )
                        anyFilled = true
                    }
                }
                if (OcrNutrient.SODIUM in filled.filled) {
                    val value = rawToCurrent(filled.draft.sodiumMg)
                    if (value != null && withinMax(value, OcrConversions.MAX_SODIUM_MG)) {
                        setFieldText(sodiumField, value)
                        newDraft = newDraft.copy(
                            sodiumMg = value, sodiumConfidence = OcrConversions.REVIEW_CONFIDENCE
                        )
                        anyFilled = true
                    }
                }
                if (!anyFilled) {
                    showNrvMessage(L.t("ocr_convert_nrv_none"))
                    return
                }
                newDraft = newDraft.copy(notices = newDraft.notices + OcrNotice.NRV_BACKFILLED)
                active.draft = newDraft
                nrvNoticeView.visibility = View.VISIBLE
                heroMainView.text = L.t(
                    "ocr_found_summary", active.draft.presentCount(), active.draft.needsReviewCount()
                )
            }

            // Keep the live draft in sync with every field edit.
            nameField.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (updating) return
                    active.draft = active.draft.copy(name = s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            servingField.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (updating) return
                    active.draft = active.draft.copy(serving = s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            kcalField.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (updating) return
                    clearTransientMessages()
                    val text = s?.toString().orEmpty()
                    active.draft = if (active.energyUnit == OcrEnergyUnit.KCAL) {
                        active.draft.copy(
                            kcal = text,
                            energyKj = if (text.isBlank()) "" else OcrConversions.kcalToKj(text)
                        )
                    } else {
                        active.draft.copy(
                            energyKj = text,
                            kcal = if (text.isBlank()) "" else OcrConversions.kjToKcal(text)
                        )
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            fun attachNutrientWatcher(field: EditText, apply: (OcrDraft, String) -> OcrDraft) {
                field.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        if (updating) return
                        clearTransientMessages()
                        active.draft = apply(active.draft, s?.toString().orEmpty())
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })
            }
            attachNutrientWatcher(proteinField) { d, text -> d.copy(protein = text) }
            attachNutrientWatcher(carbsField) { d, text -> d.copy(carbs = text) }
            attachNutrientWatcher(fatField) { d, text -> d.copy(fat = text) }
            attachNutrientWatcher(sodiumField) { d, text -> d.copy(sodiumMg = text) }
            servingAmountField.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (updating) return
                    onServingAmountChanged(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            val energyGroupHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            refreshEnergyGroup = {
                energyGroupHolder.removeAllViews()
                val energyLabels = listOf(L.t("kcal_unit"), L.t("ocr_convert_unit_kj"))
                val selected = if (active.energyUnit == OcrEnergyUnit.KCAL) 0 else 1
                energyGroupHolder.addView(
                    m3ConnectedButtonGroup(energyLabels, selected, c) { picked ->
                        switchEnergyUnit(if (picked == 0) OcrEnergyUnit.KCAL else OcrEnergyUnit.KJ)
                    },
                    LinearLayout.LayoutParams(MATCH, WRAP)
                )
            }
            val basisGroupHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            fun basisTargetFor(picked: Int): OcrBasis = if (picked == 1) {
                OcrBasis.PER_SERVING
            } else if (active.unit == OcrServingUnit.MILLILITER) {
                OcrBasis.PER_100_ML
            } else {
                OcrBasis.PER_100_G
            }
            refreshBasisGroup = {
                basisGroupHolder.removeAllViews()
                if (active.basis != OcrBasis.UNKNOWN) {
                    val basisLabels = listOf(
                        if (active.unit == OcrServingUnit.MILLILITER) L.t("ocr_convert_per_100_ml")
                        else L.t("ocr_convert_per_100_g"),
                        L.t("ocr_convert_per_serving")
                    )
                    val selected = if (active.basis == OcrBasis.PER_SERVING) 1 else 0
                    basisGroupHolder.addView(
                        m3ConnectedButtonGroup(basisLabels, selected, c) { picked ->
                            switchBasis(basisTargetFor(picked))
                        },
                        LinearLayout.LayoutParams(MATCH, WRAP)
                    )
                }
            }
            val unitChipHolder = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            refreshUnitChips = {
                unitChipHolder.removeAllViews()
                fun addUnitChip(unit: OcrServingUnit, label: String) {
                    unitChipHolder.addView(
                        m3InputChip(label, active.unit == unit, c) { changeServingUnit(unit) },
                        LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(Space.s) }
                    )
                }
                addUnitChip(OcrServingUnit.GRAM, L.t("ocr_convert_serving_unit_g"))
                addUnitChip(OcrServingUnit.MILLILITER, L.t("ocr_convert_serving_unit_ml"))
            }
            refreshEnergyUi(syncField = false)
            refreshBasisGroup()
            refreshUnitChips()
            refreshPrintedHint()
            refreshBasisHint()

            val hasNrv = listOf(
                draft.energyNrvPercent, draft.proteinNrvPercent, draft.carbsNrvPercent,
                draft.fatNrvPercent, draft.sodiumNrvPercent
            ).any { it.isNotBlank() }
            val nrvButton = m3Button(
                L.t("ocr_convert_nrv_action"), ButtonStyle.OUTLINED, c, R.drawable.ic_refresh
            ) { fillFromNrv() }

            val helpersCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
            helpersCard.addView(
                txt(L.t("ocr_convert_section"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true)
            )
            helpersCard.addView(
                txt(L.t("ocr_convert_energy_unit"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
            )
            helpersCard.addView(
                energyGroupHolder,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
            )
            helpersCard.addView(
                printedHintView,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
            )
            if (active.basis != OcrBasis.UNKNOWN) {
                helpersCard.addView(
                    txt(L.t("ocr_convert_basis"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
                )
                helpersCard.addView(
                    basisGroupHolder,
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
                )
                val servingRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                servingRow.addView(
                    txt(
                        L.t("ocr_convert_serving_size"), TypeRole.LabelLarge.size,
                        c.onSurfaceVariant, heavy = true
                    ),
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                servingRow.addView(
                    servingAmountField,
                    LinearLayout.LayoutParams(dp(96f), dp(Size.textField)).apply { marginStart = dp(Space.s) }
                )
                if (active.unitLocked) {
                    servingRow.addView(
                        txt(
                            if (active.unit == OcrServingUnit.MILLILITER) L.t("ocr_convert_serving_unit_ml")
                            else L.t("ocr_convert_serving_unit_g"),
                            TypeRole.BodyLarge.size, c.onSurfaceVariant, medium = true
                        ),
                        LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(Space.s) }
                    )
                }
                helpersCard.addView(
                    servingRow,
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
                )
                if (!active.unitLocked) {
                    helpersCard.addView(
                        unitChipHolder,
                        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
                    )
                }
                helpersCard.addView(
                    basisHintView,
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
                )
            } else {
                helpersCard.addView(
                    basisUnknownView,
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
                )
            }
            helpersCard.addView(helperErrorView, LinearLayout.LayoutParams(MATCH, WRAP))
            if (hasNrv) {
                helpersCard.addView(
                    txt(L.t("ocr_convert_nrv_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
                )
                helpersCard.addView(
                    nrvButton,
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
                )
                helpersCard.addView(nrvNoticeView, LinearLayout.LayoutParams(MATCH, WRAP))
                helpersCard.addView(nrvMessageView, LinearLayout.LayoutParams(MATCH, WRAP))
            }

            col.addView(helpersCard, margin(bottom = Space.m))
            col.addView(formCard)

            val save = m3Button(
                L.t("ocr_save_continue"), ButtonStyle.FILLED, c, R.drawable.ic_check
            ) {
                // The app stores kcal. When the field is showing kJ, convert the validated
                // input back to kcal for the custom-food record (2-decimal HALF_UP, as above).
                val rawEnergy = kcalField.text.toString().trim()
                val kcalForSave = when {
                    active.energyUnit != OcrEnergyUnit.KJ || rawEnergy.isBlank() -> rawEnergy
                    else -> OcrConversions.kjToKcal(rawEnergy)
                }
                if (active.energyUnit == OcrEnergyUnit.KJ && rawEnergy.isNotBlank() &&
                    kcalForSave.isEmpty()
                ) {
                    error.text = L.t("ocr_convert_energy_invalid")
                    error.visibility = View.VISIBLE
                    return@m3Button
                }
                when (
                    val result = IntakeRules.validateCustomFood(
                        nameField.text.toString(),
                        servingField.text.toString(),
                        kcalForSave,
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

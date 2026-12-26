package com.kiokunominamo.intake

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.text.InputType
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
import java.io.InputStream
import java.io.InputStreamReader
import java.time.LocalDate

/** Activity-level AI draft: edits, selection and scroll survive local dialog rebuilds. */
internal class AiImportSession(
    var envelope: AiEnvelope,
    val existing: List<AiExistingRecord>,
    val inputName: String,
    var selected: Set<Int>,
    var scrollY: Int = 0
)

internal object AiImportPage {
    fun startFromText(act: MainActivity, raw: String, inputName: String = "") {
        val existing = AiImport.existingRecords(act.store.allEntries())
        when (val result = AiImport.parse(raw, existing)) {
            is AiParseResult.Success -> {
                val env = result.envelope
                act.aiImportSession = AiImportSession(
                    envelope = env,
                    existing = existing,
                    inputName = inputName,
                    selected = env.records.filter {
                        it.valid && !(it.estimated && it.confidence == "low")
                    }.map { it.index }.toSet()
                )
                act.screen = Screen.AI_IMPORT
                act.render(true)
            }
            is AiParseResult.Failure -> {
                MdDialog(act, act.c)
                    .title(L.t("ai_error_title"))
                    .body(errorMessage(result))
                    .positive(L.t("ai_done_action"))
                    .show()
            }
        }
    }

    private fun errorMessage(failure: AiParseResult.Failure): String = when (failure.code) {
        AiParseCode.EMPTY -> L.t("ai_err_empty")
        AiParseCode.TOO_LARGE -> L.t("ai_err_too_large")
        AiParseCode.NO_JSON -> L.t("ai_err_no_json")
        AiParseCode.SCHEMA_MISSING -> L.t("ai_err_schema_missing")
        AiParseCode.SCHEMA_UNSUPPORTED -> L.t("ai_err_schema_unsupported", failure.detail)
        AiParseCode.RECORDS_MISSING -> L.t("ai_err_records_missing")
        AiParseCode.RECORDS_NOT_ARRAY -> L.t("ai_err_records_not_array")
        AiParseCode.RECORDS_EMPTY -> L.t("ai_err_records_empty")
    }

    fun importFromClipboard(act: MainActivity) {
        val text = try {
            val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = cm?.primaryClip
            if (clip == null || clip.itemCount == 0) null
            else clip.getItemAt(0).coerceToText(act)?.toString()
        } catch (e: Exception) {
            null
        }
        if (text.isNullOrBlank()) {
            act.toast(L.t("ai_clipboard_empty"))
            return
        }
        startFromText(act, text, "clipboard")
    }

    fun importFromUri(act: MainActivity, uri: Uri) {
        Thread {
            val raw = try {
                act.contentResolver.openInputStream(uri)?.use { readBounded(it) }
            } catch (e: Exception) {
                null
            }
            act.runOnUiThread {
                if (act.isDestroyed) return@runOnUiThread
                if (raw == null) act.toast(L.t("ai_file_read_fail"))
                else startFromText(act, raw, "file")
            }
        }.start()
    }

    /** Reads UTF-8 up to the protocol limit + 1 char; larger files are rejected as TOO_LARGE. */
    private fun readBounded(input: InputStream): String {
        val limit = AiImport.MAX_INPUT_CHARS + 1
        val reader = InputStreamReader(input, Charsets.UTF_8)
        val builder = StringBuilder()
        val buffer = CharArray(8192)
        while (builder.length < limit) {
            val n = reader.read(buffer)
            if (n < 0) break
            val take = minOf(n, limit - builder.length)
            builder.append(buffer, 0, take)
            if (take < n) break
        }
        return builder.toString()
    }

    fun openPromptBuilder(act: MainActivity) = with(act) {
        var selection = AiPromptSelection()
        val foods = store.foods()
        val context = AiPromptContext(
            todayIso = LocalDate.now().toString(),
            builtIns = foods.filter { it.isBuiltIn },
            customFoods = foods.filter { !it.isBuiltIn }
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(
            txt(L.t("ai_mode_title"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true)
        )
        column.addView(
            m3ConnectedButtonGroup(
                listOf(L.t("ai_mode_label"), L.t("ai_mode_estimate")),
                if (selection.mode == AiPromptMode.ESTIMATE) 1 else 0,
                c
            ) { picked ->
                selection = selection.copy(
                    mode = if (picked == 1) AiPromptMode.ESTIMATE else AiPromptMode.LABEL
                )
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
        column.addView(
            txt(L.t("ai_mode_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(Space.xs)
                bottomMargin = dp(Space.s)
            }
        )

        fun addContextToggle(
            title: String,
            supporting: String,
            initial: Boolean,
            onChange: (Boolean) -> Unit
        ) {
            var value = initial
            val toggle = ToggleView(this).apply {
                progress = if (value) 1f else 0f
                trackOn = c.primary
                trackOff = c.surfaceContainerHighest
                knobOn = c.onPrimary
                knobOff = c.outline
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Size.listRowTwoLine)
                setPadding(dp(Space.m), dp(Space.s), dp(Space.m), dp(Space.s))
                background = rippleBg(
                    c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED)
                )
                isClickable = true
                isFocusable = true
                isSelected = value
                contentDescription = title
                a11yState(L.t(if (value) "a11y_selected" else "a11y_not_selected"))
                setOnClickListener {
                    value = !value
                    toggle.progress = if (value) 1f else 0f
                    isSelected = value
                    a11yState(L.t(if (value) "a11y_selected" else "a11y_not_selected"))
                    onChange(value)
                }
            }
            val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            textCol.addView(txt(title, TypeRole.BodyLarge.size, c.onSurface, medium = true))
            textCol.addView(
                txt(supporting, TypeRole.BodySmall.size, c.onSurfaceVariant),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
            )
            row.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(
                toggle,
                LinearLayout.LayoutParams(dp(Size.switchWidth), dp(Size.switchHeight)).apply {
                    marginStart = dp(Space.m)
                }
            )
            column.addView(
                row,
                LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    topMargin = dp(if (column.childCount == 0) 0f else Space.s)
                }
            )
        }

        addContextToggle(
            L.t("ai_ctx_date"), context.todayIso, selection.currentDate
        ) { selection = selection.copy(currentDate = it) }
        addContextToggle(
            L.t("ai_ctx_builtin"), L.t("food_count_format", context.builtIns.size), selection.builtInFoods
        ) { selection = selection.copy(builtInFoods = it) }
        addContextToggle(
            L.t("ai_ctx_custom"),
            L.t("food_count_format", context.customFoods.size) + " · " + L.t("ai_ctx_custom_desc"),
            selection.customFoods
        ) { selection = selection.copy(customFoods = it) }

        val scroll = ScrollView(this).apply {
            addView(column, FrameLayout.LayoutParams(MATCH, WRAP))
            isFillViewport = false
        }
        MdDialog(this, c)
            .title(L.t("ai_prompt_title"))
            .body(L.t("ai_prompt_hint"))
            .content(scroll)
            .negative(L.t("cancel"))
            .positive(L.t("ai_prompt_copy_action")) {
                val prompt = AiPrompt.build(context, selection)
                val copied = try {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Kioku Intake AI prompt", prompt))
                    true
                } catch (e: Exception) {
                    false
                }
                toast(L.t(if (copied) "ai_prompt_copied" else "ai_prompt_copy_failed"))
            }
            .show()
    }
}

/** Entry block shown in Settings; it never calls a model or requests network access. */
internal fun MainActivity.aiImportSettingsSection(): View {
    val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    wrap.addView(m3SectionHeader(L.t("ai_import_section"), "", c))
    wrap.addView(
        txt(L.t("ai_import_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
    )
    val card = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
    card.addView(
        m3Button(L.t("ai_copy_prompt"), ButtonStyle.FILLED, c, R.drawable.ic_scan) {
            AiImportPage.openPromptBuilder(this)
        },
        LinearLayout.LayoutParams(MATCH, WRAP)
    )
    card.addView(
        m3Button(L.t("ai_import_clipboard"), ButtonStyle.TONAL, c, R.drawable.ic_gallery) {
            AiImportPage.importFromClipboard(this)
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    card.addView(
        m3Button(L.t("ai_import_file"), ButtonStyle.TEXT, c) {
            startAiFilePicker()
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    wrap.addView(
        card,
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
    )
    return wrap
}

internal fun MainActivity.leaveAiImport() {
    aiImportSession = null
    screen = Screen.SETTINGS
    render(true)
}

private fun AiIssue.fieldLabel(): String = L.t(
    when (field) {
        "date" -> "ai_field_date"
        "meal" -> "ai_field_meal"
        "food" -> "ai_field_food"
        "serving" -> "ai_field_serving"
        "servings" -> "ai_field_servings"
        "kcal" -> "ai_field_kcal"
        "protein_g" -> "ai_field_protein"
        "carbs_g" -> "ai_field_carbs"
        "fat_g" -> "ai_field_fat"
        "sodium_mg" -> "ai_field_sodium"
        "note" -> "ai_field_note"
        "time" -> "ai_field_time"
        "confidence" -> "ai_field_confidence"
        "estimated" -> "ai_field_estimated"
        else -> "ai_field_record"
    }
)

private fun aiReasonText(issue: AiIssue): String = when (issue.code) {
    AiIssueCode.MISSING -> L.t("ai_reason_missing", issue.fieldLabel())
    AiIssueCode.INVALID -> L.t(
        "ai_reason_invalid", issue.fieldLabel(), issue.value.ifEmpty { "—" }
    )
    AiIssueCode.UNSUPPORTED_MEAL -> L.t("ai_reason_unsupported_meal", issue.value)
    AiIssueCode.NOT_OBJECT -> L.t("ai_reason_not_object")
}

/** One page, one primaryContainer hero: the validated/rejected draft counts. */
internal fun MainActivity.buildAiImportPage(): View {
    val session = aiImportSession
    if (session == null) {
        screen = Screen.SETTINGS
        return buildSettingsPage()
    }
    val (scroll, col) = pageScroll()
    scroll.setOnScrollChangeListener { _, _, y, _, _ -> session.scrollY = y }
    val env = session.envelope

    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    top.addView(
        iconButton(R.drawable.ic_back, L.t("a11y_back"), c.onSurface) { leaveAiImport() },
        LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
    )
    top.addView(
        txt(L.t("ai_preview_title"), TypeRole.HeadlineSmall.size, c.onSurface, heavy = true),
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
        txt(L.t("ai_draft_label"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true)
    )
    heroBody.addView(
        txt(
            L.t("ai_ready_count", env.validCount),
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
        txt(
            L.t("ai_review_count", env.rejectedCount),
            TypeRole.BodyMedium.size,
            c.onPrimaryContainer,
            medium = true
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    env.source?.let { source ->
        heroBody.addView(
            txt(
                L.t("ai_source_format", source),
                TypeRole.BodySmall.size,
                c.onPrimaryContainer
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    hero.addView(heroBody, FrameLayout.LayoutParams(MATCH, WRAP))
    val orb = ImageView(this).apply {
        setImageResource(R.drawable.ic_check_circle)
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
        txt(L.t("ai_preview_hint"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.l) }
    )

    if (env.expectedMismatch) {
        val mismatch = m3Card(c.errorContainer, Shape.XL, Space.card)
        mismatch.addView(
            txt(
                L.t("ai_total_mismatch", fmtKcal(env.totalKcal), fmtKcal(env.expectedKcal ?: 0.0)),
                TypeRole.BodyMedium.size,
                c.onErrorContainer,
                heavy = true
            )
        )
        mismatch.addView(
            txt(
                L.t("ai_expected_kcal") + " " + fmtKcal(env.expectedKcal ?: 0.0) + " kcal · " +
                    L.t("ai_detail_kcal") + " " + fmtKcal(env.totalKcal) + " kcal",
                TypeRole.BodySmall.size,
                c.onErrorContainer
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
        col.addView(mismatch, margin(bottom = Space.l))
    }

    // -------- Valid rows --------
    col.addView(
        m3SectionHeader(L.t("ai_valid_section", env.validCount), "", c),
        margin(bottom = Space.s)
    )
    val validRows = env.records.filter { it.valid }
    if (validRows.isNotEmpty()) {
        val selectionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        selectionRow.addView(
            m3Button(L.t("ai_select_all"), ButtonStyle.TEXT, c) {
                session.selected = env.records.filter { it.valid }.map { it.index }.toSet()
                session.scrollY = scroll.scrollY
                render(false)
            },
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        selectionRow.addView(
            m3Button(L.t("ai_select_none"), ButtonStyle.TEXT, c) {
                session.selected = emptySet()
                session.scrollY = scroll.scrollY
                render(false)
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(Space.xs) }
        )
        col.addView(
            selectionRow,
            LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.s) }
        )
        for (r in validRows) {
            col.addView(
                aiValidCard(session, r, r.index in session.selected, scroll),
                margin(bottom = Space.m)
            )
        }
    } else {
        val empty = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.s)
        empty.addView(
            txt(L.t("ai_import_none"), TypeRole.BodyMedium.size, c.onSurfaceVariant, medium = true).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        col.addView(empty, margin(bottom = Space.m))
    }

    // -------- Rows that still need local completion --------
    if (env.rejectedCount > 0) {
        col.addView(
            m3SectionHeader(L.t("ai_rejected_section", env.rejectedCount), "", c),
            margin(top = Space.s, bottom = Space.m)
        )
        for (r in env.records.filter { !it.valid }) {
            col.addView(aiRejectedCard(session, r, scroll), margin(bottom = Space.m))
        }
    }

    val selectedCount = env.records.count { it.valid && it.index in session.selected }
    col.addView(
        m3Button(
            L.t("ai_import_selected", selectedCount), ButtonStyle.FILLED, c, R.drawable.ic_check
        ) {
            if (selectedCount == 0) {
                toast(L.t("ai_import_none"))
            } else {
                confirmImport(session, scroll)
            }
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.sectionGap) }
    )
    scroll.post { scroll.scrollTo(0, session.scrollY) }
    return scroll
}

private fun MainActivity.aiValidCard(
    session: AiImportSession,
    r: AiRecord,
    selected: Boolean,
    scroll: ScrollView
): View {
    val total = r.total ?: return TextView(this)
    val card = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
    val head = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val meal = r.meal!!
    head.addView(
        ImageView(this).apply {
            setImageResource(mealIcon(meal))
            setColorFilter(c.primary)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },
        LinearLayout.LayoutParams(dp(Size.buttonIcon), dp(Size.buttonIcon))
    )
    val headText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    headText.addView(
        txt(
            L.mealLabel(meal) + " · " + displayDate(r.epochDay!!),
            TypeRole.LabelLarge.size,
            c.onSurfaceVariant,
            heavy = true
        ),
        LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(Space.s) }
    )
    head.addView(headText, LinearLayout.LayoutParams(0, WRAP, 1f))
    val toggle = ToggleView(this).apply {
        progress = if (selected) 1f else 0f
        trackOn = c.primary
        trackOff = c.surfaceContainerHighest
        knobOn = c.onPrimary
        knobOff = c.outline
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    val toggleHit = FrameLayout(this).apply {
        minimumWidth = dp(Size.touchMin)
        minimumHeight = dp(Size.touchMin)
        isClickable = true
        isFocusable = true
        isSelected = selected
        contentDescription = L.t("ai_select_row_format", r.food)
        a11yState(L.t(if (selected) "a11y_selected" else "a11y_not_selected"))
        background = rippleBg(Color.TRANSPARENT, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
        setOnClickListener {
            session.selected = if (selected) session.selected - r.index else session.selected + r.index
            session.scrollY = scroll.scrollY
            render(false)
        }
        addView(
            toggle,
            FrameLayout.LayoutParams(dp(Size.switchWidth), dp(Size.switchHeight), Gravity.CENTER)
        )
    }
    head.addView(toggleHit)
    card.addView(head)

    val foodRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    foodRow.addView(
        txt(r.food, TypeRole.TitleLarge.size, c.onSurface, heavy = true),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    foodRow.addView(
        txt(L.t("ai_card_total_kcal_format", fmtKcal(total.kcal)), TypeRole.TitleMedium.size, c.onSurface, heavy = true),
        LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(Space.s) }
    )
    card.addView(foodRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) })
    val qty = r.quantity!!
    val scaledServing = IntakeRules.scaledServingAmount(r.serving, qty)
    val servingLine = when {
        scaledServing != null -> fmtGrams(scaledServing.value) + " " + scaledServing.unit +
            if (qty != 1.0) " · ×" + formatQuantity(qty) else ""
        qty != 1.0 -> formatQuantity(qty) + " × " + r.serving
        else -> r.serving
    }
    card.addView(
        txt(
            servingLine,
            TypeRole.BodyMedium.size,
            c.onSurfaceVariant
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    card.addView(
        txt(
            if (r.sodiumKnown) L.t(
                "ai_card_nutrients_format",
                fmtGrams(total.proteinG), fmtGrams(total.carbsG), fmtGrams(total.fatG),
                fmtGrams(total.sodiumMg)
            ) else L.t(
                "ai_card_nutrients_unknown_format",
                fmtGrams(total.proteinG), fmtGrams(total.carbsG), fmtGrams(total.fatG)
            ),
            TypeRole.BodySmall.size,
            c.onSurfaceVariant
        ),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    if (r.estimated) {
        val confidenceLabel = when (r.confidence) {
            "low" -> L.t("ai_confidence_low")
            "medium" -> L.t("ai_confidence_medium")
            "high" -> L.t("ai_confidence_high")
            else -> ""
        }
        val label = L.t("estimated_tag") +
            if (confidenceLabel.isNotEmpty()) " · " + L.t("ai_confidence_format", confidenceLabel) else ""
        card.addView(
            m3StatusPill(label, withAlpha(c.onSurface, 0.10f), c.onSurfaceVariant),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    r.eatenMinute?.let { minute ->
        card.addView(
            txt(
                L.t("eaten_time_label") + " " + IntakeRules.formatEatenMinute(minute),
                TypeRole.BodySmall.size,
                c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    if (r.note.isNotBlank()) {
        card.addView(
            txt(r.note, TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
    }
    if (r.suspectedDuplicate) {
        card.addView(
            m3StatusPill(
                L.t("ai_suspected_duplicate"), c.tertiaryContainer, c.onTertiaryContainer
            ),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    if (r.ignored.isNotEmpty()) {
        card.addView(
            txt(
                L.t("ai_ignored_prefix") + " " + r.ignored.joinToString { "${it.field}=${it.value}" },
                TypeRole.BodySmall.size,
                c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    card.addView(
        m3Button(L.t("ai_row_edit"), ButtonStyle.TEXT, c, R.drawable.ic_edit) {
            openAiRowEditor(session, r, scroll)
        },
        LinearLayout.LayoutParams(WRAP, WRAP).apply {
            gravity = Gravity.END
            topMargin = dp(Space.xs)
        }
    )
    return card
}

private fun MainActivity.aiRejectedCard(
    session: AiImportSession,
    r: AiRecord,
    scroll: ScrollView
): View {
    val card = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
    val head = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    head.addView(
        ImageView(this).apply {
            setImageResource(R.drawable.ic_warning)
            setColorFilter(c.error)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },
        LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon))
    )
    val title = r.food.ifBlank { L.t("ai_row_label_format", r.index + 1) }
    head.addView(
        txt(title, TypeRole.TitleMedium.size, c.onSurface, heavy = true),
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(Space.s) }
    )
    card.addView(head)
    val meta = listOf(r.dateRaw, r.mealRaw).filter { it.isNotBlank() }.joinToString(" · ")
    if (meta.isNotEmpty()) {
        card.addView(
            txt(meta, TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
    }
    for (reason in r.reasons) {
        card.addView(
            txt("• " + aiReasonText(reason), TypeRole.BodyMedium.size, c.error, medium = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    if (r.ignored.isNotEmpty()) {
        card.addView(
            txt(
                L.t("ai_ignored_prefix") + " " + r.ignored.joinToString { "${it.field}=${it.value}" },
                TypeRole.BodySmall.size,
                c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
    }
    card.addView(
        m3Button(L.t("ai_manual_fill"), ButtonStyle.TONAL, c, R.drawable.ic_edit) {
            openAiRowEditor(session, r, scroll)
        },
        LinearLayout.LayoutParams(WRAP, WRAP).apply {
            gravity = Gravity.END
            topMargin = dp(Space.m)
        }
    )
    return card
}

/** Simple equal-weight chip group that updates its own selected visuals before validation. */
internal fun MainActivity.aiMealPicker(initial: Meal?, onPick: (Meal) -> Unit): LinearLayout {
    val seg = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    var picked = initial
    val cells = ArrayList<Pair<LinearLayout, TextView>>()
    fun paint() {
        for ((i, pair) in cells.withIndex()) {
            val on = Meal.entries[i] == picked
            val (cell, label) = pair
            val fg = if (on) c.onSecondaryContainer else c.onSurfaceVariant
            cell.background = rippleBg(
                if (on) c.secondaryContainer else c.surfaceContainerHigh,
                Shape.FULL,
                withAlpha(fg, StateLayer.PRESSED)
            )
            cell.isSelected = on
            cell.a11yState(L.t(if (on) "a11y_selected" else "a11y_not_selected"))
            label.setTextColor(fg)
        }
    }
    for (meal in Meal.entries) {
        val label = txt(L.mealLabel(meal), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
        }
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(Size.button)
            setPadding(dp(Space.xs), 0, dp(Space.xs), 0)
            contentDescription = L.mealLabel(meal)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                picked = meal
                paint()
                onPick(meal)
            }
            pressScale(0.97f)
        }
        cell.addView(label)
        cells.add(cell to label)
        seg.addView(
            cell,
            LinearLayout.LayoutParams(0, dp(Size.button), 1f).apply {
                if (meal != Meal.SNACK) marginEnd = dp(Space.xs)
            }
        )
    }
    paint()
    return seg
}

private fun MainActivity.openAiRowEditor(
    session: AiImportSession,
    record: AiRecord,
    pageScroll: ScrollView
) {
    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun addField(labelKey: String, field: android.widget.EditText, first: Boolean = false) {
        column.addView(
            txt(L.t(labelKey), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(if (first) 0f else Space.m)
            }
        )
        column.addView(
            field,
            LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
        )
    }
    val decimal = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    val dateField = fullRoundField(c, record.dateRaw, "YYYY-MM-DD", InputType.TYPE_CLASS_TEXT)
    val foodField = fullRoundField(c, record.food, L.t("food_name_hint"), InputType.TYPE_CLASS_TEXT)
    val servingField = fullRoundField(c, record.serving, L.t("serving_hint"), InputType.TYPE_CLASS_TEXT)
    val servingsField = fullRoundField(c, record.servingsRaw, "1", decimal)
    val kcalField = fullRoundField(c, record.kcalRaw, "0", decimal)
    val proteinField = fullRoundField(c, record.proteinRaw, "0", decimal)
    val carbsField = fullRoundField(c, record.carbsRaw, "0", decimal)
    val fatField = fullRoundField(c, record.fatRaw, "0", decimal)
    val sodiumField = fullRoundField(c, record.sodiumRaw, "0", decimal)
    val noteField = fullRoundField(c, record.noteRaw, L.t("note_hint"), InputType.TYPE_CLASS_TEXT)
    val timeField = fullRoundField(c, record.timeRaw, L.t("eaten_time_hint"), InputType.TYPE_CLASS_TEXT)
    val confidenceField = fullRoundField(
        c, record.confidenceRaw, "low / medium / high", InputType.TYPE_CLASS_TEXT
    )

    addField("ai_date_field", dateField, first = true)
    column.addView(
        txt(L.t("meal"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
    )
    var pickedMeal: Meal? = record.meal
    val mealPicker = aiMealPicker(pickedMeal) { pickedMeal = it }
    column.addView(
        mealPicker,
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )
    addField("food_name", foodField)
    addField("serving_label", servingField)
    addField("ai_servings_field", servingsField)
    column.addView(
        txt(L.t("ai_per_serving_hint"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
    )
    addField("energy_kcal", kcalField)
    addField("protein_g", proteinField)
    addField("carbs_g", carbsField)
    addField("fat_g", fatField)
    addField("sodium_mg", sodiumField)
    if (session.envelope.schemaVersion >= 2) {
        column.addView(
            txt(L.t("ai_sodium_optional_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
    }
    addField("note_label", noteField)
    addField("eaten_time_label", timeField)
    addField("ai_field_confidence", confidenceField)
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
    var validated: AiRecord? = null
    fun collect(): Map<String, String> = mapOf(
        "date" to dateField.text.toString(),
        "meal" to (pickedMeal?.key ?: ""),
        "food" to foodField.text.toString(),
        "serving" to servingField.text.toString(),
        "servings" to servingsField.text.toString(),
        "kcal" to kcalField.text.toString(),
        "protein_g" to proteinField.text.toString(),
        "carbs_g" to carbsField.text.toString(),
        "fat_g" to fatField.text.toString(),
        "sodium_mg" to sodiumField.text.toString(),
        "note" to noteField.text.toString(),
        "time" to timeField.text.toString(),
        "confidence" to confidenceField.text.toString(),
        "estimated" to record.estimated.toString()
    )
    MdDialog(this, c)
        .title(L.t("ai_row_edit"))
        .content(scroll)
        .negative(L.t("cancel"))
        .positive(L.t("save")) {
            val candidate = validated ?: return@positive
            val updated = AiImport.replaceRecord(session.envelope, candidate, session.existing)
            session.envelope = updated
            session.selected = if (candidate.valid) session.selected + candidate.index
            else session.selected - candidate.index
            session.scrollY = pageScroll.scrollY
            validated = null
            render(false)
        }
        .positiveGuard {
            val candidate = AiImport.recordFromText(
                record.index, collect(), session.existing, session.envelope.schemaVersion
            )
            if (!candidate.valid) {
                error.text = L.t("ai_edit_invalid") + "\n" +
                    candidate.reasons.joinToString("\n") { "• " + aiReasonText(it) }
                error.visibility = View.VISIBLE
                validated = null
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                false
            } else {
                error.visibility = View.GONE
                validated = candidate
                true
            }
        }
        .show()
}

private fun MainActivity.confirmImport(session: AiImportSession, scroll: ScrollView) {
    val chosen = session.envelope.records.filter { it.valid && it.index in session.selected }
    if (chosen.isEmpty()) {
        toast(L.t("ai_import_none"))
        return
    }
    MdDialog(this, c)
        .title(L.t("ai_confirm_title"))
        .body(
            L.t("ai_confirm_body", chosen.size) +
                chosen.count { it.estimated }.let { n ->
                    if (n > 0) "\n\n" + L.t("ai_confirm_estimate_note", n) else ""
                }
        )
        .negative(L.t("cancel"))
        .positive(L.t("ai_import_action")) { doAiImport(session, chosen, scroll) }
        .show()
}

private fun MainActivity.doAiImport(
    session: AiImportSession,
    chosen: List<AiRecord>,
    scroll: ScrollView
) {
    try {
        // All rows were already revalidated through IntakeRules; toEntry also requires validity.
        val base = System.currentTimeMillis()
        val entries = chosen.mapIndexed { i, r -> r.toEntry(base + i) }
        val count = store.insertEntries(entries)
        aiImportSession = null
        selectedEpochDay = if (entries.any { it.epochDay == todayEpochDay }) todayEpochDay
        else entries.firstOrNull()?.epochDay ?: todayEpochDay
        screen = Screen.TODAY
        render(false)
        MdDialog(this, c)
            .title(L.t("ai_import_done_title"))
            .body(L.t("ai_import_result", count))
            .positive(L.t("ai_done_action"))
            .show()
    } catch (e: Exception) {
        MdDialog(this, c)
            .title(L.t("ai_error_title"))
            .body(L.t("ai_import_fail"))
            .positive(L.t("ai_done_action"))
            .show()
    }
}

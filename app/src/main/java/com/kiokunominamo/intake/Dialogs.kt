package com.kiokunominamo.intake

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import com.kiokunominamo.design.Colors
import com.kiokunominamo.design.M3ESpring
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.TypeRole

internal fun intakeErrorText(error: IntakeError): String = when (error) {
    IntakeError.QUANTITY_FORMAT, IntakeError.QUANTITY_OUT_OF_RANGE -> L.t("error_invalid_quantity")
    IntakeError.PLAN_KCAL_FORMAT, IntakeError.PLAN_KCAL_OUT_OF_RANGE -> L.t("error_plan_kcal")
    IntakeError.PLAN_PROTEIN_FORMAT, IntakeError.PLAN_PROTEIN_OUT_OF_RANGE,
    IntakeError.PLAN_CARBS_FORMAT, IntakeError.PLAN_CARBS_OUT_OF_RANGE,
    IntakeError.PLAN_FAT_FORMAT, IntakeError.PLAN_FAT_OUT_OF_RANGE -> L.t("error_plan_macro")
    IntakeError.PLAN_SODIUM_FORMAT, IntakeError.PLAN_SODIUM_OUT_OF_RANGE -> L.t("error_plan_sodium")
    IntakeError.FOOD_NAME_BLANK, IntakeError.FOOD_NAME_TOO_LONG -> L.t("error_food_name")
    IntakeError.FOOD_SERVING_BLANK, IntakeError.FOOD_SERVING_TOO_LONG -> L.t("error_food_serving")
    IntakeError.FOOD_KCAL_FORMAT, IntakeError.FOOD_KCAL_OUT_OF_RANGE -> L.t("error_food_energy")
    IntakeError.FOOD_SODIUM_FORMAT, IntakeError.FOOD_SODIUM_OUT_OF_RANGE -> L.t("error_food_sodium")
    IntakeError.FOOD_UNIT_LABEL -> L.t("error_unit_label")
    IntakeError.FOOD_UNIT_AMOUNT_FORMAT, IntakeError.FOOD_UNIT_AMOUNT_OUT_OF_RANGE -> L.t("error_unit_amount")
    IntakeError.NOTE_TOO_LONG -> L.t("error_note_too_long")
    IntakeError.TIME_FORMAT -> L.t("error_time_format")
    else -> L.t("error_food_macro")
}

/**
 * Hand-built M3E dialog: 28dp container, HeadlineSmall 500 title, BodyMedium copy,
 * LabelLarge actions and enter spring on default spatial + fast effects curves.
 */
internal class MdDialog(private val act: Activity, private val c: Colors) {
    private var titleText = ""
    private var bodyText = ""
    private var contentView: View? = null
    private var positiveLabel = ""
    private var positiveDanger = false
    private var negativeLabel = ""
    private var guard: (() -> Boolean)? = null
    private var onPositive: (() -> Unit)? = null
    private var dialog: Dialog? = null

    fun title(value: String): MdDialog { titleText = value; return this }
    fun body(value: String): MdDialog { bodyText = value; return this }
    fun content(value: View): MdDialog { contentView = value; return this }
    fun negative(label: String): MdDialog { negativeLabel = label; return this }
    fun positive(label: String, danger: Boolean = false, action: (() -> Unit)? = null): MdDialog {
        positiveLabel = label
        positiveDanger = danger
        onPositive = action
        return this
    }
    fun positiveGuard(check: () -> Boolean): MdDialog { guard = check; return this }

    fun show(): Dialog {
        val d = Dialog(act)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = act.roundBg(c.surfaceContainerHigh, Shape.XL)
            clipToOutline = true
            setPadding(act.dp(Space.xl), act.dp(Space.xl), act.dp(Space.xl), act.dp(Space.m))
        }
        root.addView(act.txt(titleText, TypeRole.HeadlineSmall.size, c.onSurface, heavy = true))
        if (bodyText.isNotEmpty()) {
            root.addView(
                act.txt(bodyText, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    setPadding(0, act.dp(Space.s), 0, 0)
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
        }
        contentView?.let {
            // A tall form can request its own bounded viewport (e.g. AI row editor); otherwise
            // keep the original wrap-content sizing used by existing dialogs.
            val requestedHeight = it.layoutParams?.height ?: WRAP
            root.addView(
                it,
                LinearLayout.LayoutParams(MATCH, if (requestedHeight > 0) requestedHeight else WRAP)
                    .apply { topMargin = act.dp(Space.l) }
            )
        }
        val actions = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(0, act.dp(Space.s), 0, 0)
        }
        if (negativeLabel.isNotEmpty()) {
            actions.addView(
                act.m3Button(negativeLabel, ButtonStyle.TEXT, c) { d.dismiss() }
            )
        }
        if (positiveLabel.isNotEmpty()) {
            actions.addView(
                act.m3Button(
                    positiveLabel, ButtonStyle.TEXT, c, danger = positiveDanger
                ) {
                    if (guard == null || guard!!.invoke()) {
                        onPositive?.invoke()
                        d.dismiss()
                    }
                },
                LinearLayout.LayoutParams(WRAP, WRAP).apply {
                    if (negativeLabel.isNotEmpty()) marginStart = act.dp(Space.xs)
                }
            )
        }
        root.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))
        d.setContentView(root)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(0.32f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog = d
        d.show()
        d.window?.setLayout(
            minOf(
                act.resources.displayMetrics.widthPixels - act.dp(Space.xxl),
                act.dp(Size.dialogMax)
            ),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        val decor = d.window?.decorView
        if (decor != null && Motion.enabled(act)) {
            decor.alpha = 0f
            decor.scaleX = 0.9f
            decor.scaleY = 0.9f
            MotionSpec.runSprings(
                act,
                spatial = M3ESpring.expressiveDefaultSpatial,
                effects = M3ESpring.expressiveFastEffects
            ) { sp, ef ->
                decor.alpha = ef.coerceIn(0f, 1f)
                decor.scaleX = 0.9f + 0.1f * sp
                decor.scaleY = 0.9f + 0.1f * sp
            }
        }
        return d
    }
}

internal fun MainActivity.confirmDeleteEntry(entryId: Long) {
    MdDialog(this, c)
        .title(L.t("delete_entry_title"))
        .body(L.t("delete_entry_body"))
        .negative(L.t("cancel"))
        .positive(L.t("delete"), danger = true) {
            if (store.deleteEntry(entryId) > 0) toast(L.t("entry_deleted"))
            screen = Screen.TODAY
            render(false)
        }
        .show()
}

internal fun MainActivity.customFoodForm(initial: Food?, sodiumOptional: Boolean = false): View {
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }
    val nameField = fullRoundField(
        c,
        initial?.name ?: "",
        L.t("food_name_hint"),
        android.text.InputType.TYPE_CLASS_TEXT
    )
    val servingField = fullRoundField(
        c,
        initial?.serving ?: "",
        L.t("serving_hint"),
        android.text.InputType.TYPE_CLASS_TEXT
    )
    val decimal = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
    val kcalField = fullRoundField(c, initial?.let { formatQuantity(it.unit.kcal) } ?: "", "0", decimal)
    val proteinField = fullRoundField(c, initial?.let { formatQuantity(it.unit.proteinG) } ?: "", "0", decimal)
    val carbsField = fullRoundField(c, initial?.let { formatQuantity(it.unit.carbsG) } ?: "", "0", decimal)
    val fatField = fullRoundField(c, initial?.let { formatQuantity(it.unit.fatG) } ?: "", "0", decimal)
    val sodiumField = fullRoundField(c, initial?.let { formatQuantity(it.unit.sodiumMg) } ?: "", "0", decimal)

    fun addField(labelKey: String, field: android.widget.EditText, first: Boolean = false) {
        column.addView(
            txt(L.t(labelKey), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(if (first) 0f else Space.m) }
        )
        column.addView(
            field,
            LinearLayout.LayoutParams(MATCH, dp(Size.textField)).apply { topMargin = dp(Space.xs) }
        )
    }
    addField("food_name", nameField, first = true)
    addField("serving_label", servingField)
    addField("energy_kcal", kcalField)
    addField("protein_g", proteinField)
    addField("carbs_g", carbsField)
    addField("fat_g", fatField)
    addField("sodium_mg", sodiumField)
    if (sodiumOptional) {
        column.addView(
            txt(L.t("snapshot_sodium_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
    }
    val error = txt("", TypeRole.BodyMedium.size, c.error, medium = true).apply {
        visibility = View.GONE
        setPadding(0, dp(Space.s), 0, 0)
    }
    column.addView(error, LinearLayout.LayoutParams(MATCH, WRAP))
    val scroll = ScrollView(this).apply {
        addView(column, android.widget.FrameLayout.LayoutParams(MATCH, WRAP))
        isFillViewport = false
    }
    scroll.tag = FormRefs(nameField, servingField, kcalField, proteinField, carbsField, fatField, sodiumField, error)
    return scroll
}

internal data class FormRefs(
    val name: android.widget.EditText,
    val serving: android.widget.EditText,
    val kcal: android.widget.EditText,
    val protein: android.widget.EditText,
    val carbs: android.widget.EditText,
    val fat: android.widget.EditText,
    val sodium: android.widget.EditText,
    val error: android.widget.TextView
)

internal fun MainActivity.openCustomFoodDialog(existing: Food? = null) {
    val form = customFoodForm(existing)
    val refs = form.tag as FormRefs
    var validated: Food? = null
    val dialog = MdDialog(this, c)
        .title(L.t(if (existing == null) "new_custom_food" else "edit_custom_food"))
        .content(form)
        .negative(L.t("cancel"))
        .positive(L.t("save")) {
            val base = validated ?: return@positive
            val toSave = if (existing != null) base.copy(id = existing.id) else base
            try {
                store.saveCustomFood(toSave)
                toast(L.t("food_saved"))
                render(false)
            } catch (e: Exception) {
                toast(e.message ?: L.t("error_food_macro"))
            }
        }
        .positiveGuard {
            when (
                val result = IntakeRules.validateCustomFood(
                    refs.name.text.toString(),
                    refs.serving.text.toString(),
                    refs.kcal.text.toString(),
                    refs.protein.text.toString(),
                    refs.carbs.text.toString(),
                    refs.fat.text.toString(),
                    refs.sodium.text.toString()
                )
            ) {
                is IntakeResult.Valid -> {
                    validated = result.value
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
    dialog.show()
}

internal fun MainActivity.confirmDeleteCustomFood(food: Food) {
    MdDialog(this, c)
        .title(L.t("delete_food_title"))
        .body(L.t("delete_food_body"))
        .negative(L.t("cancel"))
        .positive(L.t("delete"), danger = true) {
            if (store.deleteCustomFood(food.id) == 1) toast(L.t("food_deleted"))
            render(false)
        }
        .show()
}

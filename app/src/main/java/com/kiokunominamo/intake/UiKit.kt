package com.kiokunominamo.intake

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.kiokunominamo.design.Colors
import com.kiokunominamo.design.M3ESpring
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.StateLayer
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha

val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun View.a11yState(text: String) {
    if (Build.VERSION.SDK_INT >= 30) stateDescription = text
}

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density
fun Context.dimen(v: Int): Int = dp(v.toFloat())

/** Bundled Roboto → Noto Sans SC → Noto Sans JP fallback chain, same as Kioku Ledger. */
object Font {
    private val cache = HashMap<Int, Typeface>()
    private var cacheLang = ""

    fun of(ctx: Context, weight: Int): Typeface {
        if (cacheLang != L.lang) {
            cache.clear()
            cacheLang = L.lang
        }
        return cache.getOrPut(weight) { build(ctx, weight) }
    }

    private fun build(ctx: Context, weight: Int): Typeface {
        val w = when {
            weight >= 600 -> 700
            weight >= 500 -> 500
            else -> 400
        }
        val latinRes = when (w) {
            700 -> R.font.roboto_bold
            500 -> R.font.roboto_medium
            else -> R.font.roboto_regular
        }
        val scRes = if (w >= 500) R.font.noto_sc_medium else R.font.noto_sc_regular
        val jpRes = if (w >= 500) R.font.noto_jp_medium else R.font.noto_jp_regular
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val latin = android.graphics.fonts.FontFamily.Builder(
                    android.graphics.fonts.Font.Builder(ctx.resources, latinRes).build()
                ).build()
                val primary = android.graphics.fonts.FontFamily.Builder(
                    android.graphics.fonts.Font.Builder(ctx.resources, scRes).build()
                ).build()
                val fallback = android.graphics.fonts.FontFamily.Builder(
                    android.graphics.fonts.Font.Builder(ctx.resources, jpRes).build()
                ).build()
                val builder = Typeface.CustomFallbackBuilder(latin).addCustomFallback(primary)
                if (jpRes != scRes) builder.addCustomFallback(fallback)
                return builder.build()
            } catch (e: Exception) {
                // Fall through to the single bundled CJK font.
            }
        }
        return load(ctx, scRes) ?: load(ctx, latinRes)
            ?: Typeface.create(Typeface.SANS_SERIF, if (w >= 500) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun load(ctx: Context, res: Int): Typeface? = try {
        ctx.resources.getFont(res)
    } catch (e: Exception) {
        null
    }
}

/**
 * The only text factory. Size always comes from a TypeRole snapped to its nearest role;
 * emphasized weights follow the shared M3E rule (large roles 500, small roles 700).
 */
fun Context.txt(
    s: CharSequence,
    sizeSp: Float,
    color: Int,
    medium: Boolean = false,
    heavy: Boolean = false
): TextView {
    val role = TypeRole.snap(sizeSp)
    val weight = when {
        heavy -> role.emphasizedWeight()
        medium || role.medium -> 500
        else -> 400
    }
    return TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, role.size)
        setTextColor(color)
        typeface = Font.of(this@txt, weight)
        includeFontPadding = false
        setLineSpacing(0f, role.line / role.size)
        letterSpacing = role.letter / role.size
    }
}

fun Context.roundBg(color: Int, radius: Float, strokeColor: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = dpf(radius)
        if (strokeColor != null) setStroke(dp(Size.hairline).coerceAtLeast(1), strokeColor)
    }

fun Context.roundBgCorners(color: Int, radii: FloatArray, strokeColor: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        // TL, TR, BR, BL — eight floats, x/y identical per corner.
        cornerRadii = FloatArray(8) { dpf(radii.getOrElse(it / 2) { 0f }) }
        if (strokeColor != null) setStroke(dp(Size.hairline).coerceAtLeast(1), strokeColor)
    }

fun Context.rippleBg(fill: Int, radius: Float, ripple: Int): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(ripple), roundBg(fill, radius), null)

fun Context.rippleOutlineBg(radius: Float, ripple: Int, stroke: Int): RippleDrawable =
    RippleDrawable(
        ColorStateList.valueOf(ripple),
        roundBg(Color.TRANSPARENT, radius, stroke),
        null
    )

fun Context.rippleBgCorners(fill: Int, radii: FloatArray, ripple: Int): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(ripple), roundBgCorners(fill, radii), null)

fun Context.overlayFieldBg(c: Colors, fill: Int = c.surfaceContainerHigh): Drawable =
    StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), roundBg(fill, Shape.FULL, c.primary))
        addState(intArrayOf(), roundBg(fill, Shape.FULL, c.outlineVariant))
    }

/** M3E full-round filled text field. Call setSingleLine before minHeight to avoid collapse. */
fun Context.fullRoundField(
    c: Colors,
    text: String = "",
    hintText: String = "",
    inputType: Int = InputType.TYPE_CLASS_TEXT,
    fill: Int = c.surfaceContainerHigh
): EditText = EditText(this).apply {
    setSingleLine(true)
    minHeight = dp(Size.textField)
    setText(text)
    hint = hintText
    this.inputType = inputType
    setTextColor(c.onSurface)
    setHintTextColor(c.onSurfaceVariant)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
    typeface = Font.of(this@fullRoundField, 400)
    includeFontPadding = false
    gravity = Gravity.CENTER_VERTICAL
    setPadding(dp(Space.l), 0, dp(Space.l), 0)
    background = overlayFieldBg(c, fill)
}

/** Capsule progress bar; colors are supplied by the caller from Colors roles. */
class BarView(ctx: Context) : View(ctx) {
    var ratio: Float = 0f
        set(v) {
            field = v
            invalidate()
        }
    var trackColor: Int = 0
        set(v) {
            field = v
            invalidate()
        }
    var fillColor: Int = 0
        set(v) {
            field = v
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val r = h / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = trackColor
        canvas.drawRoundRect(0f, 0f, width.toFloat(), h, r, r, p)
        val w = width * ratio.coerceIn(0f, 1f)
        if (w > 1.5f) {
            p.color = fillColor
            val rr = minOf(r, w / 2f)
            canvas.drawRoundRect(0f, 0f, w, h, rr, rr, p)
        }
    }
}

/** M3-style switch rendered with role colors; progress is spring driven by ToggleRow. */
class ToggleView(ctx: Context) : View(ctx) {
    var progress: Float = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    var trackOn: Int = 0
    var trackOff: Int = 0
    var knobOn: Int = 0
    var knobOff: Int = 0

    override fun onDraw(canvas: Canvas) {
        val w = context.dpf(Size.switchWidth)
        val h = context.dpf(Size.switchHeight)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = blend(trackOff, trackOn, progress)
        canvas.drawRoundRect(0f, 0f, w, h, h / 2f, h / 2f, p)
        val knob = context.dpf(Size.switchKnob)
        val inset = (h - knob) / 2f
        val cx = inset + knob / 2f + progress * (w - 2f * inset - knob)
        p.color = blend(knobOff, knobOn, progress)
        canvas.drawCircle(cx, h / 2f, knob / 2f, p)
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(shift: Int): Int {
            val ca = (a ushr shift) and 0xFF
            val cb = (b ushr shift) and 0xFF
            return (ca + (cb - ca) * k).toInt().coerceIn(0, 255)
        }
        return Color.argb(255, ch(16), ch(8), ch(0))
    }
}

fun View.pressScale(pressed: Float = 0.96f) {
    val state = SpringValue(1f)
    fun run(target: Float) {
        state.animateTo(context, M3ESpring.expressiveFastSpatial, target, onUpdate = { s ->
            scaleX = s
            scaleY = s
        })
    }
    setOnTouchListener { _, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> run(pressed)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> run(1f)
        }
        false
    }
}

/** Scale + actual corner-radius morph on a RippleDrawable(GradientDrawable) background. */
fun View.pressMorph(radiusFromPx: Float, radiusToPx: Float, pressed: Float = 0.94f) {
    val layer = (background as? RippleDrawable)?.getDrawable(0) as? GradientDrawable
    if (layer == null) {
        pressScale(pressed)
        return
    }
    val scaleState = SpringValue(1f)
    val radiusState = SpringValue(layer.cornerRadius)
    fun run(targetScale: Float, targetRadius: Float) {
        scaleState.animateTo(context, M3ESpring.expressiveFastSpatial, targetScale, onUpdate = { s ->
            scaleX = s
            scaleY = s
        })
        radiusState.animateTo(context, M3ESpring.expressiveFastSpatial, targetRadius, onUpdate = { r ->
            layer.cornerRadius = r
        })
    }
    setOnTouchListener { _, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> run(pressed, radiusToPx)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> run(1f, radiusFromPx)
        }
        false
    }
}

fun Context.iconButton(
    res: Int,
    desc: String,
    tint: Int,
    onClick: () -> Unit
): ImageView = ImageView(this).apply {
    setImageResource(res)
    setColorFilter(tint)
    contentDescription = desc
    val p = dp((Size.touchMin - Size.icon) / 2f)
    setPadding(p, p, p, p)
    background = rippleBg(Color.TRANSPARENT, Shape.FULL, withAlpha(tint, StateLayer.PRESSED))
    isClickable = true
    isFocusable = true
    setOnClickListener { onClick() }
    pressScale(0.94f)
}

enum class ButtonStyle { FILLED, TONAL, OUTLINED, TEXT }

/** 40dp visual M3E button inside a 48dp touch target; LabelLarge 700, FULL pill. */
fun Context.m3Button(
    label: String,
    style: ButtonStyle,
    c: Colors,
    iconRes: Int? = null,
    onPrimary: Boolean = false,
    danger: Boolean = false,
    /** Stretch the pill to the caller's width (used by the paired Home quick actions). */
    fillWidth: Boolean = false,
    onClick: () -> Unit
): FrameLayout {
    val baseFg = when (style) {
        ButtonStyle.FILLED -> c.onPrimary
        ButtonStyle.TONAL -> c.onSecondaryContainer
        else -> if (onPrimary) c.onPrimary else c.primary
    }
    val fg = if (danger) c.error else baseFg
    val bg = when (style) {
        ButtonStyle.FILLED -> if (danger) c.error else c.primary
        ButtonStyle.TONAL -> c.secondaryContainer
        else -> Color.TRANSPARENT
    }
    val outer = FrameLayout(this).apply {
        minimumHeight = dp(Size.touchMin)
        isClickable = true
        isFocusable = true
        contentDescription = label
        setOnClickListener { onClick() }
        pressScale(0.97f)
    }
    val visual = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        minimumHeight = dp(Size.button)
        setPadding(
            dp(if (iconRes != null) Space.l else Space.xl), 0,
            dp(if (iconRes != null) Space.l else Space.xl), 0
        )
        background = if (style == ButtonStyle.OUTLINED) {
            rippleOutlineBg(Shape.FULL, withAlpha(fg, StateLayer.PRESSED), withAlpha(fg, 0.55f))
        } else {
            rippleBg(bg, Shape.FULL, withAlpha(fg, StateLayer.PRESSED))
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    if (iconRes != null) {
        visual.addView(
            ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(fg)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.buttonIcon), dp(Size.buttonIcon)).apply {
                rightMargin = dp(Space.s)
            }
        )
    }
    visual.addView(txt(label, TypeRole.LabelLarge.size, fg, heavy = true))
    outer.addView(
        visual,
        FrameLayout.LayoutParams(if (fillWidth) MATCH else WRAP, dp(Size.button), Gravity.CENTER)
    )
    return outer
}

/** M3E input / filter chip. Unselected M 12 outline, selected FULL secondaryContainer + check. */
fun Context.m3InputChip(
    label: String,
    selected: Boolean,
    c: Colors,
    onClick: () -> Unit
): FrameLayout {
    val outer = FrameLayout(this).apply {
        minimumHeight = dp(Size.touchMin)
        isClickable = true
        isFocusable = true
        isSelected = selected
        contentDescription = label
        a11yState(L.t(if (selected) "a11y_selected" else "a11y_not_selected"))
        setOnClickListener { onClick() }
        pressScale(0.97f)
    }
    val fg = if (selected) c.onSecondaryContainer else c.onSurfaceVariant
    val chip = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        minimumHeight = dp(Size.chip)
        setPadding(dp(Space.m), 0, dp(Space.l), 0)
        background = if (selected) {
            rippleBg(c.secondaryContainer, Shape.FULL, withAlpha(c.onSecondaryContainer, StateLayer.PRESSED))
        } else {
            rippleOutlineBg(Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED), c.outlineVariant)
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    if (selected) {
        chip.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_check)
                setColorFilter(fg)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon)).apply {
                rightMargin = dp(Space.xs)
            }
        )
    }
    chip.addView(txt(label, TypeRole.LabelLarge.size, fg, heavy = true))
    outer.addView(chip, FrameLayout.LayoutParams(WRAP, dp(Size.chip), Gravity.CENTER))
    return outer
}

/** M3E connected button group for mutually exclusive choices. */
fun Context.m3ConnectedButtonGroup(
    labels: List<String>,
    selected: Int,
    c: Colors,
    onPick: (Int) -> Unit
): LinearLayout {
    val r = Size.button / 2f
    val seg = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
    }
    for (i in labels.indices) {
        val on = i == selected
        val first = i == 0
        val last = i == labels.lastIndex
        val inner = Size.buttonGroupInner
        val radii = if (on) floatArrayOf(r, r, r, r) else floatArrayOf(
            if (first) r else inner, if (last) r else inner,
            if (last) r else inner, if (first) r else inner
        )
        val fill = if (on) c.secondaryContainer else c.surfaceContainerHigh
        val fg = if (on) c.onSecondaryContainer else c.onSurfaceVariant
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rippleBgCorners(fill, radii, withAlpha(fg, StateLayer.PRESSED))
            isClickable = true
            isFocusable = true
            isSelected = on
            contentDescription = labels[i]
            a11yState(L.t(if (on) "a11y_selected" else "a11y_not_selected"))
            setOnClickListener { onPick(i) }
            pressScale(0.97f)
        }
        cell.addView(
            txt(labels[i], TypeRole.LabelLarge.size, fg, heavy = true).apply {
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(dp(Space.xs), 0, dp(Space.xs), 0)
            },
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        seg.addView(cell, LinearLayout.LayoutParams(0, dp(Size.button), 1f).apply {
            if (!last) rightMargin = dp(Space.xxs)
        })
    }
    return seg
}

/** Expressive editorial section header: primary 4×20 mark + TitleLarge + optional trailing value. */
fun Context.m3SectionHeader(title: String, trailing: String, c: Colors): LinearLayout {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    row.addView(
        View(this).apply { background = roundBg(c.primary, Shape.FULL) },
        LinearLayout.LayoutParams(dp(Size.sectionMarkW), dp(Size.sectionMarkH))
    )
    row.addView(
        txt(title, TypeRole.TitleLarge.size, c.onSurface, heavy = true),
        LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
    )
    if (trailing.isNotEmpty()) {
        row.addView(
            txt(trailing, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.s), 0, 0, 0)
            }
        )
    }
    return row
}

fun Context.m3Card(fill: Int, shape: Float = Shape.XL, padding: Float = Space.card): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(fill, shape)
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
    }

fun Context.m3StatusPill(label: String, container: Int, on: Int): TextView =
    txt(label, TypeRole.LabelSmall.size, on, heavy = true).apply {
        gravity = Gravity.CENTER
        background = roundBg(container, Shape.FULL)
        setPadding(dp(Space.s), 0, dp(Space.s), 0)
        minHeight = dp(Size.pill)
        includeFontPadding = false
    }

fun Context.margin(top: Float = 0f, bottom: Float = 0f, start: Float = 0f, end: Float = 0f): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(MATCH, WRAP).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
        marginStart = dp(start)
        marginEnd = dp(end)
    }

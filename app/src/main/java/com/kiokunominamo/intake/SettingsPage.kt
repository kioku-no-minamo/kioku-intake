package com.kiokunominamo.intake

import android.graphics.Color
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.kiokunominamo.design.AppearanceRules
import com.kiokunominamo.design.ColorMode
import com.kiokunominamo.design.M3ESpring
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.StateLayer
import com.kiokunominamo.design.ThemePreset
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha
import java.util.Locale

private fun MainActivity.colorModeLabel(mode: ColorMode): String = when (mode) {
    ColorMode.SYSTEM -> L.t("mode_system")
    ColorMode.LIGHT -> L.t("mode_light")
    ColorMode.DARK -> L.t("mode_dark")
}

internal fun MainActivity.buildSettingsPage(): View {
    val (scroll, col) = pageScroll()
    val preset = ThemePreset.of(settings.themeId)
    val mode = settings.colorMode
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val dynamicActive = AppearanceRules.dynamicActive(dynamicSupported, settings.dynamicEnabled)
    col.addView(pageTitle(L.t("settings_title")), margin(bottom = Space.l))

    // Single primaryContainer hero: current appearance conclusion.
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
        txt(L.t("appearance_hero_label"), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true)
    )
    heroBody.addView(
        txt(L.t(preset.nameKey), TypeRole.DisplaySmall.size, c.onPrimaryContainer, heavy = true).apply {
            maxLines = 1
            setAutoSizeTextTypeUniformWithPresetSizes(
                intArrayOf(TypeRole.HeadlineSmall.size.toInt(), TypeRole.DisplaySmall.size.toInt()),
                android.util.TypedValue.COMPLEX_UNIT_SP
            )
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(Space.s)
            marginEnd = dp(Size.heroOrb + Space.m)
        }
    )
    val parts = ArrayList<String>()
    parts.add(colorModeLabel(mode))
    if (dynamicActive) parts.add(L.t("dynamic_color"))
    if (AppearanceRules.amoledFor(c.dark, settings.amoled)) parts.add("AMOLED")
    heroBody.addView(
        txt(parts.joinToString(" · "), TypeRole.BodyMedium.size, c.onPrimaryContainer, medium = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    hero.addView(heroBody, FrameLayout.LayoutParams(MATCH, WRAP))
    val orb = ImageView(this).apply {
        setImageResource(R.drawable.ic_theme)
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

    // -------- Appearance --------
    col.addView(m3SectionHeader(L.t("appearance"), "", c), margin(bottom = Space.m))
    val appearance = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
    appearance.addView(
        txt(L.t("theme"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true)
    )
    fun themedRow(items: List<ThemePreset>) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val presets = ThemePreset.entries
    val row1 = themedRow(presets.take(4))
    for (p in presets.take(4)) {
        row1.addView(
            m3InputChip(L.t(p.nameKey), settings.themeId == p.id, c) {
                settings.themeId = p.id
                settings.dynamicEnabled = false
                rebuildAfterAppearanceChange()
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(Space.xs) }
        )
    }
    val row2 = themedRow(presets.drop(4))
    for (p in presets.drop(4)) {
        row2.addView(
            m3InputChip(L.t(p.nameKey), settings.themeId == p.id, c) {
                settings.themeId = p.id
                settings.dynamicEnabled = false
                rebuildAfterAppearanceChange()
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(Space.xs) }
        )
    }
    appearance.addView(row1, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) })
    appearance.addView(row2, LinearLayout.LayoutParams(MATCH, WRAP))

    appearance.addView(
        txt(L.t("color_mode"), TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
    )
    val modes = ColorMode.entries
    appearance.addView(
        m3ConnectedButtonGroup(modes.map { colorModeLabel(it) }, modes.indexOf(mode), c) { picked ->
            settings.colorMode = modes[picked]
            rebuildAfterAppearanceChange()
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
    )

    fun toggleRow(
        title: String,
        supporting: String,
        on: Boolean,
        enabled: Boolean,
        onClick: () -> Unit
    ): LinearLayout {
        val fg = if (enabled) c.onSurface else c.onSurfaceVariant
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.l), dp(Space.s))
            background = rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(fg, StateLayer.PRESSED))
            isClickable = true
            isFocusable = true
            isSelected = on
            contentDescription = title
            a11yState(L.t(if (on) "a11y_selected" else "a11y_not_selected"))
            setOnClickListener { onClick() }
            pressScale(0.985f)
        }
        val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textCol.addView(txt(title, TypeRole.BodyLarge.size, fg, medium = true))
        textCol.addView(
            txt(supporting, TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        row.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        val toggle = ToggleView(this).apply {
            progress = if (on) 1f else 0f
            trackOn = c.primary
            trackOff = c.surfaceContainerHighest
            knobOn = c.onPrimary
            knobOff = c.outline
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(
            toggle,
            LinearLayout.LayoutParams(dp(Size.switchWidth), dp(Size.switchHeight)).apply { marginStart = dp(Space.m) }
        )
        return row
    }

    appearance.addView(
        toggleRow(
            L.t("dynamic_color"),
            if (dynamicSupported) L.t("dynamic_color_desc") else L.t("dynamic_unavailable"),
            dynamicActive,
            dynamicSupported
        ) {
            if (!dynamicSupported) {
                toast(L.t("dynamic_unavailable"))
            } else {
                settings.dynamicEnabled = !settings.dynamicEnabled
                rebuildAfterAppearanceChange()
            }
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
    )
    appearance.addView(
        toggleRow(
            L.t("amoled"),
            L.t("amoled_desc"),
            settings.amoled,
            true
        ) {
            settings.amoled = !settings.amoled
            rebuildAfterAppearanceChange()
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    col.addView(appearance, margin(bottom = Space.sectionGap))

    // -------- Language --------
    col.addView(m3SectionHeader(L.t("language"), "", c), margin(bottom = Space.m))
    val languageCard = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
    val langKeys = listOf("system", "zh", "en")
    val langIndex = langKeys.indexOf(settings.language).coerceAtLeast(0)
    languageCard.addView(
        m3ConnectedButtonGroup(
            listOf(L.t("language_system"), L.t("language_zh"), L.t("language_en")),
            langIndex,
            c
        ) { picked ->
            settings.language = langKeys[picked]
            settings.resolveLanguage(Locale.getDefault().toLanguageTag())
            rebuildAfterAppearanceChange()
        },
        LinearLayout.LayoutParams(MATCH, WRAP)
    )
    col.addView(languageCard, margin(bottom = Space.sectionGap))

    // -------- AI intake import (external model; app stays offline) --------
    col.addView(aiImportSettingsSection(), margin(bottom = Space.sectionGap))

    // -------- Permission-free SAF backup / CSV export --------
    col.addView(backupSettingsSection(), margin(bottom = Space.sectionGap))

    // -------- About --------
    col.addView(m3SectionHeader(L.t("about"), "", c), margin(bottom = Space.m))
    val about = m3Card(c.surfaceContainerLow, Shape.XL, Space.card + Space.s)
    val head = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val brand = ImageView(this).apply {
        setImageResource(R.drawable.brand_kioku_mark)
        setColorFilter(c.onSecondaryContainer)
        val p = dp(Space.l)
        setPadding(p, p, p, p)
        background = roundBg(c.secondaryContainer, Shape.LPlus)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    head.addView(brand, LinearLayout.LayoutParams(dp(Size.brandMark), dp(Size.brandMark)))
    val brandText = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(Space.l), 0, 0, 0)
    }
    brandText.addView(txt(L.t("app_name"), TypeRole.TitleLarge.size, c.onSurface, heavy = true))
    val version = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "0.1.0"
    } catch (e: Exception) {
        "0.1.0"
    }
    brandText.addView(
        txt(L.t("version_format", version), TypeRole.BodyMedium.size, c.onSurfaceVariant),
        LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
    )
    head.addView(brandText, LinearLayout.LayoutParams(0, WRAP, 1f))
    about.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
    about.addView(
        txt(L.t("about_description"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
    )
    about.addView(
        txt(L.t("license_label") + " · kioku-no-minamo", TypeRole.LabelLarge.size, c.primary, heavy = true),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
    )
    col.addView(about)
    return scroll
}

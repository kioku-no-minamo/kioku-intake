package com.kiokunominamo.intake

import android.content.Context
import android.os.Build
import com.kiokunominamo.design.Colors
import com.kiokunominamo.design.Ramp
import com.kiokunominamo.design.Ramps
import com.kiokunominamo.design.ThemePreset
import com.kiokunominamo.design.ThemeResolver

/**
 * Android-side bridge to the shared design kernel. All color math, presets and
 * AMOLED rules live in kioku-design; this only reads system Dynamic Color ramps.
 */
object AppTheme {
    private fun dynamicRamps(ctx: Context): Ramps? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null

        fun ramp(vararg ids: Int): Ramp? {
            val colors = ArrayList<Int>(ids.size)
            for (id in ids) {
                try {
                    colors.add(ctx.getColor(id))
                } catch (e: Exception) {
                    // Unsupported on a customized ROM: fall back to the selected preset.
                    return null
                }
            }
            return if (colors.size >= 5) Ramp(colors.toIntArray()) else null
        }

        val a1 = ramp(
            android.R.color.system_accent1_0, android.R.color.system_accent1_10,
            android.R.color.system_accent1_50, android.R.color.system_accent1_100,
            android.R.color.system_accent1_200, android.R.color.system_accent1_300,
            android.R.color.system_accent1_400, android.R.color.system_accent1_500,
            android.R.color.system_accent1_600, android.R.color.system_accent1_700,
            android.R.color.system_accent1_800, android.R.color.system_accent1_900,
            android.R.color.system_accent1_1000
        ) ?: return null
        val a2 = ramp(
            android.R.color.system_accent2_0, android.R.color.system_accent2_10,
            android.R.color.system_accent2_50, android.R.color.system_accent2_100,
            android.R.color.system_accent2_200, android.R.color.system_accent2_300,
            android.R.color.system_accent2_400, android.R.color.system_accent2_500,
            android.R.color.system_accent2_600, android.R.color.system_accent2_700,
            android.R.color.system_accent2_800, android.R.color.system_accent2_900,
            android.R.color.system_accent2_1000
        ) ?: return null
        val a3 = ramp(
            android.R.color.system_accent3_0, android.R.color.system_accent3_10,
            android.R.color.system_accent3_50, android.R.color.system_accent3_100,
            android.R.color.system_accent3_200, android.R.color.system_accent3_300,
            android.R.color.system_accent3_400, android.R.color.system_accent3_500,
            android.R.color.system_accent3_600, android.R.color.system_accent3_700,
            android.R.color.system_accent3_800, android.R.color.system_accent3_900,
            android.R.color.system_accent3_1000
        ) ?: return null
        val n1 = ramp(
            android.R.color.system_neutral1_0, android.R.color.system_neutral1_10,
            android.R.color.system_neutral1_50, android.R.color.system_neutral1_100,
            android.R.color.system_neutral1_200, android.R.color.system_neutral1_300,
            android.R.color.system_neutral1_400, android.R.color.system_neutral1_500,
            android.R.color.system_neutral1_600, android.R.color.system_neutral1_700,
            android.R.color.system_neutral1_800, android.R.color.system_neutral1_900,
            android.R.color.system_neutral1_1000
        ) ?: return null
        val n2 = ramp(
            android.R.color.system_neutral2_0, android.R.color.system_neutral2_10,
            android.R.color.system_neutral2_50, android.R.color.system_neutral2_100,
            android.R.color.system_neutral2_200, android.R.color.system_neutral2_300,
            android.R.color.system_neutral2_400, android.R.color.system_neutral2_500,
            android.R.color.system_neutral2_600, android.R.color.system_neutral2_700,
            android.R.color.system_neutral2_800, android.R.color.system_neutral2_900,
            android.R.color.system_neutral2_1000
        ) ?: return null
        return Ramps(a1, a2, a3, n1, n2)
    }

    fun of(
        ctx: Context,
        dark: Boolean,
        themeId: String = ThemePreset.DEFAULT.id,
        dynamicEnabled: Boolean = true,
        amoled: Boolean = false
    ): Colors {
        val preset = ThemePreset.of(themeId)
        val systemRamps = if (dynamicEnabled) dynamicRamps(ctx) else null
        return ThemeResolver.resolve(dark, preset, systemRamps, amoled)
    }
}

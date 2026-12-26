package com.kiokunominamo.intake

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.kiokunominamo.design.TypeRole
import kotlin.math.max
import kotlin.math.min

/** Native Canvas bars for the 7/30-day calorie trend, with a dashed plan-goal line. */
class CalorieBarChartView(ctx: Context) : View(ctx) {
    var points: List<TrendPoint> = emptyList()
    var target: Double = 2000.0
    var barColor: Int = 0
    var textColor: Int = 0
    var targetColor: Int = 0
    var goalText: String = ""

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val left = 4f * density
        val right = 4f * density
        val top = 24f * density
        val bottom = 26f * density
        val baseline = h - bottom
        val plotH = (baseline - top).coerceAtLeast(1f)
        val maxDaily = points.maxOfOrNull { it.kcal } ?: 0.0
        val scaleMax = max(1.0, max(target, maxDaily) * 1.15)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = TypeRole.LabelSmall.size * resources.displayMetrics.scaledDensity

        paint.color = textColor
        paint.textAlign = Paint.Align.LEFT
        paint.style = Paint.Style.FILL
        canvas.drawText(fmtKcal(scaleMax), left, top - 7f * density, paint)

        if (target > 0.0) {
            val y = baseline - (target / scaleMax * plotH).toFloat()
            paint.color = targetColor
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.4f * density
            paint.pathEffect = DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
            canvas.drawLine(left, y, w - right, y, paint)
            paint.pathEffect = null
            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(goalText, w - right, y - 4f * density, paint)
        }

        paint.color = targetColor
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f * density
        canvas.drawLine(left, baseline, w - right, baseline, paint)
        paint.style = Paint.Style.FILL

        if (points.isNotEmpty()) {
            val plotW = (w - left - right).coerceAtLeast(1f)
            val slot = plotW / points.size
            val barW = min(20f * density, slot * 0.58f)
            val radius = min(5f * density, barW / 2f)
            for ((index, point) in points.withIndex()) {
                if (point.kcal > 0.0) {
                    val barH = (point.kcal / scaleMax * plotH).toFloat().coerceAtLeast(1.5f * density)
                    val cx = left + slot * index + slot / 2f
                    paint.color = barColor
                    canvas.drawRoundRect(
                        RectF(cx - barW / 2f, baseline - barH, cx + barW / 2f, baseline),
                        radius, radius, paint
                    )
                }
            }
            val labelStep = if (points.size <= 7) 1 else 5
            paint.color = textColor
            paint.textAlign = Paint.Align.CENTER
            for ((index, point) in points.withIndex()) {
                if (index % labelStep != 0 && index != points.lastIndex) continue
                val cx = left + slot * index + slot / 2f
                canvas.drawText(TrendMath.dayLabel(point.epochDay), cx, h - 6f * density, paint)
            }
        }
    }
}

/** Native Canvas stacked share bar; colors come from existing Material roles only. */
class MacroShareBarView(ctx: Context) : View(ctx) {
    var shares: MacroShares = MacroShares(0.0, 0.0, 0.0)
    var proteinColor: Int = 0
    var carbsColor: Int = 0
    var fatColor: Int = 0
    var trackColor: Int = 0

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val rect = RectF(0f, 0f, w, h)
        val radius = h / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        paint.color = trackColor
        canvas.drawRoundRect(rect, radius, radius, paint)
        val total = shares.proteinPct + shares.carbsPct + shares.fatPct
        if (!(total > 0.0)) return
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        var x = 0f
        val segments = listOf(
            shares.proteinPct to proteinColor,
            shares.carbsPct to carbsColor,
            shares.fatPct to fatColor
        )
        for ((pct, color) in segments) {
            val segW = (w * pct / 100.0).toFloat()
            if (segW > 0f) {
                paint.color = color
                canvas.drawRect(x, 0f, x + segW, h, paint)
            }
            x += segW
        }
        canvas.restore()
    }
}

/** Minimal native Canvas line for body-weight entries in the selected period. */
class WeightLineChartView(ctx: Context) : View(ctx) {
    var series: List<Pair<Long, Double>> = emptyList()
    var lineColor: Int = 0
    var textColor: Int = 0
    var gridColor: Int = 0

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0 || series.isEmpty()) return
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val left = 34f * density
        val right = 8f * density
        val top = 12f * density
        val bottom = 22f * density
        val plotW = (w - left - right).coerceAtLeast(1f)
        val plotH = (h - top - bottom).coerceAtLeast(1f)
        val values = series.map { it.second }
        var minV = values.minOrNull() ?: return
        var maxV = values.maxOrNull() ?: return
        if (minV == maxV) {
            minV -= 0.5
            maxV += 0.5
        } else {
            val pad = (maxV - minV) * 0.15
            minV -= pad
            maxV += pad
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = TypeRole.LabelSmall.size * resources.displayMetrics.scaledDensity
        paint.color = textColor
        paint.textAlign = Paint.Align.RIGHT
        paint.style = Paint.Style.FILL
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gridColor
            strokeWidth = 1f * density
            style = Paint.Style.STROKE
        }
        for (step in 0..2) {
            val y = top + plotH * step / 2f
            canvas.drawLine(left, y, w - right, y, grid)
            val v = maxV - (maxV - minV) * step / 2.0
            canvas.drawText(String.format(java.util.Locale.US, "%.1f", v), left - 5f * density, y + 3f * density, paint)
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lineColor
            strokeWidth = 2.2f * density
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val firstDay = series.first().first
        val lastDay = series.last().first
        val span = (lastDay - firstDay).coerceAtLeast(1L).toFloat()
        val path = Path()
        for ((index, pair) in series.withIndex()) {
            val x = left + if (series.size == 1) plotW / 2f else plotW * ((pair.first - firstDay) / span)
            val y = top + plotH * (1f - ((pair.second - minV) / (maxV - minV)).toFloat())
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, line)
        paint.color = lineColor
        paint.style = Paint.Style.FILL
        for (pair in series) {
            val x = left + if (series.size == 1) plotW / 2f else plotW * ((pair.first - firstDay) / span)
            val y = top + plotH * (1f - ((pair.second - minV) / (maxV - minV)).toFloat())
            canvas.drawCircle(x, y, 3.2f * density, paint)
        }
        paint.color = textColor
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(TrendMath.dayLabel(firstDay), left, h - 5f * density, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(TrendMath.dayLabel(lastDay), w - right, h - 5f * density, paint)
    }
}

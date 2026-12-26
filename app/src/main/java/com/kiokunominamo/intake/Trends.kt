package com.kiokunominamo.intake

import java.time.LocalDate
import kotlin.math.abs

/** One day in the trend window; zero values mean no intake was logged that day. */
data class TrendPoint(
    val epochDay: Long,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val sodiumMg: Double,
    val logged: Boolean
)

/** Energy share of the three macros; values sum to 100 when positive energy exists. */
data class MacroShares(val proteinPct: Double, val carbsPct: Double, val fatPct: Double)

data class TrendSummary(
    val days: Int,
    val points: List<TrendPoint>,
    val loggedDays: Int,
    val total: Nutrition,
    val averageKcal: Double,
    val sodiumAverageMg: Double?,
    val sodiumLoggedDays: Int = 0
) {
    val macroShares: MacroShares get() = TrendMath.macroShares(total)
}

/** Pure trend aggregation used by the Canvas page and JVM tests. */
object TrendMath {
    fun build(
        entries: List<IntakeEntry>,
        todayEpochDay: Long,
        days: Int
    ): TrendSummary {
        val span = days.coerceIn(1, 366)
        val start = todayEpochDay - span + 1
        val byDay = entries.filter { it.epochDay in start..todayEpochDay }.groupBy { it.epochDay }
        val points = (start..todayEpochDay).map { day ->
            val rows = byDay[day].orEmpty()
            val total = IntakeMath.summarize(rows)
            TrendPoint(
                epochDay = day,
                kcal = total.kcal,
                proteinG = total.proteinG,
                carbsG = total.carbsG,
                fatG = total.fatG,
                sodiumMg = total.sodiumMg,
                logged = rows.isNotEmpty()
            )
        }
        val total = IntakeMath.summarize(entries.filter { it.epochDay in start..todayEpochDay })
        val loggedDays = points.count { it.logged }
        val sodiumLoggedDays = byDay.values.count { rows -> rows.any { it.sodiumKnown } }
        return TrendSummary(
            days = span,
            points = points,
            loggedDays = loggedDays,
            total = total,
            averageKcal = if (loggedDays > 0) total.kcal / loggedDays else 0.0,
            sodiumAverageMg = if (sodiumLoggedDays > 0) total.sodiumMg / sodiumLoggedDays else null,
            sodiumLoggedDays = sodiumLoggedDays
        )
    }

    fun macroShares(total: Nutrition): MacroShares {
        val p = total.proteinG.coerceAtLeast(0.0) * 4.0
        val c = total.carbsG.coerceAtLeast(0.0) * 4.0
        val f = total.fatG.coerceAtLeast(0.0) * 9.0
        val sum = p + c + f
        if (!(sum > 0.0) || !sum.isFinite()) return MacroShares(0.0, 0.0, 0.0)
        return MacroShares(p * 100.0 / sum, c * 100.0 / sum, f * 100.0 / sum)
    }

    fun weightSeries(logs: List<BodyLog>): List<Pair<Long, Double>> =
        logs.filter { it.weightKg != null }.sortedBy { it.epochDay }
            .map { it.epochDay to it.weightKg!! }

    fun waterAverage(logs: List<BodyLog>): Double? {
        val values = logs.mapNotNull { it.waterMl }
        return if (values.isEmpty()) null else values.sum() / values.size
    }

    fun weightChange(series: List<Pair<Long, Double>>): Double? =
        if (series.size < 2) null else series.last().second - series.first().second

    fun same(a: Double, b: Double): Boolean = abs(a - b) < 1e-9

    fun dayLabel(epochDay: Long): String {
        val d = LocalDate.ofEpochDay(epochDay)
        return "${d.monthValue}/${d.dayOfMonth}"
    }
}

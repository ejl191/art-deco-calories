package com.ejl191.calories.core

import java.time.LocalDate

/** One day's totals beside the goals that applied then. [eaten] is null when nothing was logged. */
data class DayTotal(val date: LocalDate, val eaten: Nutrients?, val goals: Goals, val waterMl: Double = 0.0) {
    /** Within half a kilocalorie of the limit still counts as meeting it. */
    val over get() = eaten != null && eaten.kcal > goals.kcal + 0.5
}

data class WeighIn(val date: LocalDate, val kg: Double)

/** Averages leave out days with nothing logged, so a forgotten day does not look like a fast. */
class Summary(days: List<DayTotal>) {
    private val logged = days.filter { it.eaten != null }
    private val watered = days.filter { it.waterMl > 0 }
    val daysLogged = logged.size
    val daysOver = logged.count { it.over }
    val daysWithin = daysLogged - daysOver
    val average: Nutrients? = if (logged.isEmpty()) null else logged.map { it.eaten!! }.total() * (1.0 / logged.size)
    val averageGoals: Goals? = if (logged.isEmpty()) null else logged.map { it.goals }.let { g ->
        Goals(g.map { it.kcal }.average(), g.map { it.protein }.average(), g.map { it.carbs }.average(), g.map { it.fat }.average(), g.map { it.waterMl }.average())
    }
    val averageWater: Double? = if (watered.isEmpty()) null else watered.map { it.waterMl }.average()
}

package com.ejl191.calories.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

@Serializable enum class Sex(val label: String) { FEMALE("Female"), MALE("Male") }

/** Multipliers commonly used with the Mifflin-St Jeor equation. */
@Serializable
enum class Activity(val label: String, val detail: String, val factor: Double) {
    SITTING("Mostly sitting", "Little or no exercise", 1.2),
    LIGHT("Lightly active", "Light exercise 1 to 3 days a week", 1.375),
    MODERATE("Moderately active", "Exercise 3 to 5 days a week", 1.55),
    VERY("Very active", "Hard exercise 6 or 7 days a week", 1.725),
    EXTREME("Extremely active", "Physical job and daily training", 1.9),
}

@Serializable
data class Profile(
    val sex: Sex,
    val birthYear: Int,
    val heightCm: Double,
    val activity: Activity = Activity.LIGHT,
    val targetKg: Double,
    /** How fast to change weight, in kg per week. Always positive; the target sets the direction. */
    val pace: Double = 0.5,
)

@Serializable
enum class MacroPreset(val label: String, val carbs: Int, val protein: Int, val fat: Int) {
    BALANCED("Balanced", 45, 25, 30),
    HIGH_PROTEIN("High protein", 35, 35, 30),
    LOW_CARB("Low carb", 20, 35, 45),
    KETO("Keto", 5, 25, 70),
    CUSTOM("My own", 0, 0, 0),
}

/** What the person chose. [Goals] is what it works out to on a given day. */
@Serializable
data class Plan(
    val profile: Profile? = null,
    /** The person's own daily limit in kcal. Null follows the suggestion. */
    val limit: Double? = null,
    val macros: MacroPreset = MacroPreset.BALANCED,
    /** Grams, used by [MacroPreset.CUSTOM]. */
    val protein: Double = 125.0,
    val carbs: Double = 225.0,
    val fat: Double = 65.0,
    val waterMl: Double = 2000.0,
) {
    fun goals(weightKg: Double?, today: LocalDate): Goals {
        val kcal = limit ?: profile?.let { p -> weightKg?.let { Targets.suggest(p, it, today).kcal } } ?: DEFAULT_LIMIT
        return if (macros == MacroPreset.CUSTOM) Goals(kcal, protein, carbs, fat, waterMl)
        else Goals(kcal, kcal * macros.protein / 400, kcal * macros.carbs / 400, kcal * macros.fat / 900, waterMl)
    }

    companion object {
        /** The reference intake printed on US labels, until the person sets something better. */
        const val DEFAULT_LIMIT = 2000.0
    }
}

@Serializable
data class Goals(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val waterMl: Double)

enum class Caution {
    /** The equations are for adults. */
    UNDER_18,
    /** The target weight is under a BMI of 18.5. */
    TARGET_UNDERWEIGHT,
    /** The chosen pace would need less than the lowest limit, so the plan is slower. */
    SLOWED,
}

/**
 * @property kcal Suggested daily limit, or null when the app should not suggest one.
 * @property maintenance Estimated daily use at the present weight.
 * @property pace Expected change in kg per week, positive. Zero at the target.
 */
data class Suggestion(val kcal: Double?, val maintenance: Double?, val pace: Double, val finish: LocalDate?, val cautions: Set<Caution>)

object Targets {
    /** Energy in a kilogram of body fat, the usual planning figure. Real change varies. */
    private const val KCAL_PER_KG = 7700.0

    /** Below this, a diet needs medical supervision. */
    fun lowest(sex: Sex) = if (sex == Sex.MALE) 1500.0 else 1200.0

    fun age(p: Profile, today: LocalDate) = today.year - p.birthYear
    fun bmi(kg: Double, cm: Double) = kg / (cm / 100 * cm / 100)

    /** Resting energy by the Mifflin-St Jeor equation. */
    fun resting(p: Profile, kg: Double, today: LocalDate) =
        10 * kg + 6.25 * p.heightCm - 5 * age(p, today) + if (p.sex == Sex.MALE) 5 else -161

    fun suggest(p: Profile, kg: Double, today: LocalDate): Suggestion {
        if (age(p, today) < 18) return Suggestion(null, null, 0.0, null, setOf(Caution.UNDER_18))
        val maintenance = resting(p, kg, today) * p.activity.factor
        val change = p.targetKg - kg
        if (abs(change) < 0.25) return Suggestion(round(maintenance), maintenance, 0.0, null, emptySet())
        if (change < 0 && bmi(p.targetKg, p.heightCm) < 18.5) return Suggestion(null, maintenance, 0.0, null, setOf(Caution.TARGET_UNDERWEIGHT))

        val daily = p.pace * KCAL_PER_KG / 7
        if (change > 0) return Suggestion(round(maintenance + daily), maintenance, p.pace, finish(change, p.pace, today), emptySet())
        val floor = lowest(p.sex)
        val wanted = maintenance - daily
        if (wanted >= floor) return Suggestion(round(wanted), maintenance, p.pace, finish(change, p.pace, today), emptySet())
        // Eating the lowest limit still loses weight, only more slowly. If it would not, there is nothing safe to suggest beyond it.
        val pace = ((maintenance - floor) * 7 / KCAL_PER_KG).coerceAtLeast(0.0)
        return Suggestion(floor, maintenance, pace, finish(change, pace, today), setOf(Caution.SLOWED))
    }

    private fun finish(change: Double, pace: Double, today: LocalDate): LocalDate? =
        if (pace < 0.05) null else today.plusDays(ceil(abs(change) / pace * 7).toLong())

    private fun round(kcal: Double) = (kcal / 10).roundToInt() * 10.0
}

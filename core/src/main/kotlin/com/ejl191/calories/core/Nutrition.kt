package com.ejl191.calories.core

import kotlinx.serialization.Serializable
import java.util.UUID

/** Energy in kilocalories, sodium in milligrams, everything else in grams. Null means the source did not say. */
@Serializable
data class Nutrients(
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
    val fiber: Double? = null,
    val sugar: Double? = null,
    val saturated: Double? = null,
    val sodium: Double? = null,
) {
    operator fun times(k: Double) =
        Nutrients(kcal * k, protein * k, carbs * k, fat * k, fiber?.times(k), sugar?.times(k), saturated?.times(k), sodium?.times(k))

    operator fun plus(o: Nutrients) = Nutrients(
        kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat,
        add(fiber, o.fiber), add(sugar, o.sugar), add(saturated, o.saturated), add(sodium, o.sodium),
    )

    /** Energy the macros account for, at 4, 4 and 9 kcal per gram. */
    val fromMacros: Double get() = protein * 4 + carbs * 4 + fat * 9

    private fun add(a: Double?, b: Double?) = if (a == null && b == null) null else (a ?: 0.0) + (b ?: 0.0)
}

fun Iterable<Nutrients>.total() = fold(Nutrients()) { a, b -> a + b }

/** What a food is measured in: grams, milliliters, or whole servings when the label gives no size. */
@Serializable
enum class Basis { MASS, VOLUME, SERVING }

/** A way to measure a food. [size] is in grams, milliliters or servings, following the food's [Basis]. */
@Serializable
data class Measure(val label: String, val size: Double)

/** An amount of a food, such as 1.5 × "cup, diced". */
@Serializable
data class Serving(val amount: Double, val measure: Measure) {
    val size get() = amount * measure.size
}

@Serializable
enum class Source(val label: String) { USDA("USDA"), OPEN_FOOD_FACTS("Open Food Facts"), OWN("Yours") }

@Serializable
data class Food(
    val id: String,
    val name: String,
    val brand: String = "",
    val basis: Basis = Basis.MASS,
    /** The quantity that [nutrients] describe, in the units of [basis]. */
    val per: Double = 100.0,
    val nutrients: Nutrients = Nutrients(),
    /** Household measures, most useful first. */
    val portions: List<Measure> = emptyList(),
    val barcode: String? = null,
    val source: Source = Source.OWN,
) {
    fun nutrients(serving: Serving): Nutrients = nutrients * (serving.size / per)

    /** Every way to measure this food, with the person's preferred units ahead of the rest. */
    fun measures(units: Units): List<Measure> = when (basis) {
        Basis.MASS -> portions + units.massMeasures
        Basis.VOLUME -> portions + units.volumeMeasures
        Basis.SERVING -> portions.ifEmpty { listOf(Measure(SERVING, 1.0)) }
    }.distinctBy { it.label }

    /** A sensible first amount: one household portion, or 100 g or its nearest equivalent. */
    fun usual(units: Units): Serving {
        portions.firstOrNull()?.let { return Serving(1.0, it) }
        return when (basis) {
            Basis.MASS -> units.massMeasures.first().let { Serving(if (it.size == 1.0) 100.0 else 4.0, it) }
            Basis.VOLUME -> units.volumeMeasures.first().let { Serving(if (it.size == 1.0) 250.0 else if (it.size > 100) 1.0 else 8.0, it) }
            Basis.SERVING -> Serving(1.0, Measure(SERVING, 1.0))
        }
    }

    companion object {
        const val SERVING = "serving"
        fun newId() = "own:${UUID.randomUUID()}"
    }
}

@Serializable
enum class Meal(val label: String) {
    BREAKFAST("Breakfast"), LUNCH("Lunch"), DINNER("Dinner"), SNACKS("Snacks");

    companion object {
        fun at(hour: Int) = when (hour) {
            in 4..10 -> BREAKFAST
            in 11..14 -> LUNCH
            in 17..21 -> DINNER
            else -> SNACKS
        }
    }
}

/** A food with an amount, on its own or inside a saved meal. */
@Serializable
data class Item(val food: Food, val serving: Serving) {
    val nutrients get() = food.nutrients(serving)
}

/** Something eaten. It keeps its own copy of the food, so later edits to the food leave history alone. */
@Serializable
data class Entry(
    val id: String = UUID.randomUUID().toString(),
    /** ISO date. */
    val date: String,
    val meal: Meal,
    val item: Item,
    /** When it was logged, in epoch milliseconds. Sets the order within a meal. */
    val added: Long = System.currentTimeMillis(),
) {
    val nutrients get() = item.nutrients
}

/** Foods that are eaten together, logged in one tap. */
@Serializable
data class SavedMeal(val id: String = UUID.randomUUID().toString(), val name: String, val items: List<Item>) {
    val nutrients get() = items.map { it.nutrients }.total()
}

package com.ejl191.calories

import com.ejl191.calories.core.*
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Screens that open over the tabs. They survive the phone closing the app while its camera is open. */
@Serializable
sealed interface Page {
    val date: String
    val meal: Meal

    /** Find a food. */
    @Serializable data class Add(override val date: String, override val meal: Meal) : Page

    /** Choose how much. [entry] is set when changing something already logged. */
    @Serializable data class Amount(override val date: String, override val meal: Meal, val item: Item, val entry: Entry? = null) : Page

    /** Make or edit a food. */
    @Serializable data class Edit(override val date: String, override val meal: Meal, val food: Food? = null, val barcode: String? = null, val note: String? = null) : Page

    /** Log or change a saved meal. */
    @Serializable data class Combo(override val date: String, override val meal: Meal, val saved: SavedMeal) : Page
}

/** What the Add screen lists. */
data class Finds(
    val query: String = "",
    val favorites: List<KnownFood> = emptyList(),
    val recent: List<KnownFood> = emptyList(),
    val own: List<KnownFood> = emptyList(),
    val meals: List<SavedMeal> = emptyList(),
    /** Matches for [query] among foods already used or made. */
    val known: List<KnownFood> = emptyList(),
    /** Matches for [query] in the USDA list. */
    val library: List<Food> = emptyList(),
    /** Ids of every favorite, whatever is listed. */
    val starred: Set<String> = emptySet(),
)

/** Packaged foods found online for one search. */
data class Online(val query: String = "", val busy: Boolean = false, val foods: List<Food> = emptyList(), val message: String? = null)

/** A label photo on its way to becoming a food. [number] tells one photo from the next. */
data class Label(val number: Int = 0, val photo: String? = null, val busy: Boolean = false, val reading: LabelReading? = null, val message: String? = null)

/** A short note at the bottom of the screen. */
data class Notice(val text: String, val undo: (() -> Unit)? = null)

data class Trends(val days: Int, val totals: List<DayTotal>, val weights: List<WeighIn>)

/** What screens can ask for. Tests replace the parts they check. */
interface Actions {
    fun open(page: Page) {}
    fun back() {}
    fun goTo(date: LocalDate) {}
    /** Adds foods to a meal, then returns to the day unless told to [stay]. */
    fun log(items: List<Item>, date: String, meal: Meal, name: String, stay: Boolean = false) {}
    fun change(entry: Entry) {}
    fun remove(entry: Entry) {}
    fun star(food: Food, on: Boolean) {}
    /** Saves [food] and moves on to choosing an amount. */
    fun saveFood(food: Food, page: Page.Edit) {}
    fun forgetFood(food: Food) {}
    fun saveMeal(meal: SavedMeal) {}
    fun removeMeal(meal: SavedMeal) {}
    fun find(query: String) {}
    fun findOnline() {}
    fun scan() {}
    fun barcode(code: String) {}
    fun takePhoto() {}
    fun pickPhoto() {}
    fun addWater(date: LocalDate, ml: Double) {}
    fun putWeight(date: LocalDate, kg: Double) {}
    fun removeWeight(date: LocalDate) {}
    fun update(change: (Settings) -> Settings) {}
    fun showDays(count: Int) {}
}

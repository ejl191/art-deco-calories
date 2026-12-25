package com.ejl191.calories

import com.ejl191.calories.core.*
import java.time.LocalDate

/** A made-up person's food and weight. Nutrient values are typical, for layout and arithmetic only. */
object Fixtures {
    val today: LocalDate = LocalDate.of(2026, 12, 25)
    private fun food(id: String, name: String, n: Nutrients, vararg portions: Measure, brand: String = "", source: Source = Source.USDA, basis: Basis = Basis.MASS, barcode: String? = null) =
        Food(id, name, brand, basis, if (basis == Basis.SERVING) 1.0 else 100.0, n, portions.toList(), barcode, source)

    val oatmeal = food("usda:1", "Oatmeal, cooked with water", Nutrients(71.0, 2.5, 12.0, 1.5, 1.7, 0.3, 0.3, 4.0), Measure("cup", 234.0))
    val blueberries = food("usda:2", "Blueberries, raw", Nutrients(57.0, 0.7, 14.5, 0.3, 2.4, 10.0, 0.0, 1.0), Measure("cup", 148.0))
    val coffee = food("usda:3", "Coffee with milk", Nutrients(20.0, 1.0, 1.6, 1.0), Measure("mug", 240.0))
    val chicken = food("usda:4", "Chicken breast, roasted, skin not eaten", Nutrients(165.0, 31.0, 0.0, 3.6, 0.0, 0.0, 1.0, 74.0), Measure("breast", 172.0), Measure("cup, diced", 140.0))
    val rice = food("usda:5", "Rice, brown, cooked", Nutrients(123.0, 2.7, 25.6, 1.0, 1.6), Measure("cup", 202.0))
    val bar = food("off:0123", "Dark Chocolate Sea Salt Bar", Nutrients(480.0, 15.0, 40.0, 38.0, 17.5, 12.5, 8.0, 350.0), Measure("serving (1 bar)", 40.0), brand = "Example Snacks", source = Source.OPEN_FOOD_FACTS, barcode = "0123456789012")
    val soup = food("own:1", "Grandmother's minestrone", Nutrients(210.0, 9.0, 32.0, 5.0), Measure("serving (1 bowl)", 1.0), source = Source.OWN, basis = Basis.SERVING)

    fun Food.of(amount: Double, portion: Int = 0) = Item(this, Serving(amount, portions[portion]))
    private fun entry(id: Int, meal: Meal, item: Item, date: LocalDate = today) = Entry("e$id", "$date", meal, item, id.toLong())

    val entries = listOf(
        entry(1, Meal.BREAKFAST, oatmeal.of(1.5)), entry(2, Meal.BREAKFAST, blueberries.of(0.5)), entry(3, Meal.BREAKFAST, coffee.of(1.0)),
        entry(4, Meal.LUNCH, chicken.of(1.0)), entry(5, Meal.LUNCH, rice.of(1.0)), entry(6, Meal.SNACKS, bar.of(1.0)),
    )
    val profile = Profile(Sex.FEMALE, 1988, 168.0, Activity.LIGHT, targetKg = 64.0, pace = 0.45359237)
    val goals = Plan(profile).goals(74.0, today)
    val day = Day(today, entries, goals, 1420.0)
    val breakfast = SavedMeal("m1", "Weekday breakfast", entries.take(3).map { it.item })

    val weights = (0..12).map { WeighIn(today.minusDays(90L - it * 7), 78.6 - it * 0.4 + (it * 7 % 5) * 0.15) }

    fun totals(days: Int) = (days - 1 downTo 0).map { n ->
        val eaten = if (n % 9 == 4) null else day.eaten * (0.85 + (n * 37 % 23) / 40.0)
        DayTotal(today.minusDays(n.toLong()), eaten, goals.copy(kcal = goals.kcal + if (n > days / 2) 120 else 0), if (n % 3 == 0) 1800.0 else 0.0)
    }

    val finds = Finds(
        favorites = listOf(KnownFood(oatmeal, true, Serving(1.5, oatmeal.portions[0])), KnownFood(chicken, true, Serving(150.0, Measure("g", 1.0))), KnownFood(bar, true, Serving(1.0, bar.portions[0]))),
        recent = listOf(KnownFood(rice, false, Serving(1.0, rice.portions[0]))), own = listOf(KnownFood(soup, false, null)), meals = listOf(breakfast),
        starred = setOf(oatmeal.id, chicken.id, bar.id),
    )
}

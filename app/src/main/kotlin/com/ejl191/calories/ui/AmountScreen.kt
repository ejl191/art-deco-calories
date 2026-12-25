package com.ejl191.calories.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ejl191.calories.Actions
import com.ejl191.calories.Page
import com.ejl191.calories.core.*

/** Choose how much of a food, and see what that comes to. */
@Composable
fun AmountScreen(page: Page.Amount, u: Units, starred: Boolean, actions: Actions) {
    val food = page.item.food
    val measures = remember(page.item, u) { (food.measures(u) + page.item.serving.measure).distinctBy { it.label } }
    var amount by rememberSaveable { mutableStateOf(u.editable(page.item.serving.amount)) }
    var label by rememberSaveable { mutableStateOf(page.item.serving.measure.label) }
    var meal by rememberSaveable { mutableStateOf(page.meal) }
    var more by rememberSaveable { mutableStateOf(false) }
    val measure = measures.firstOrNull { it.label == label } ?: measures.first()
    val count = Units.parse(amount)?.takeIf { it > 0 }
    val item = Item(food, Serving(count ?: 0.0, measure))

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle(food.name, listOf(food.brand, if (food.source == Source.OWN) "" else food.source.label).filter { it.isNotEmpty() }.joinToString(", "), actions::back) {
            StarButton(food.name, starred) { actions.star(food, it) }
        }
        Panel("How Much") {
            NumberField(amount, { amount = it }, "Amount", Modifier.fillMaxWidth().padding(bottom = 8.dp), required = true)
            // Long lists start with the food's own portions and the preferred units.
            val short = measures.take(maxOf(6, food.portions.size.coerceAtMost(8)))
            val shown = if (more || measures.size <= short.size + 1) measures else (short + measure).distinctBy { it.label }
            Chips(shown, measure, { it.label }) { picked ->
                // Keep the quantity sensible: 1 cup becomes 240 g, not 1 g.
                if (count != null && isUnit(picked) != isUnit(measure)) amount = u.editable(if (isUnit(picked)) roundTo(count * measure.size / picked.size, picked) else 1.0)
                label = picked.label
            }
            if (shown.size < measures.size) TextButton({ more = true }) { Text("More units") }
        }
        Panel("What It Comes To") {
            val n = item.nutrients
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(u.energyNumber(n.kcal), style = MaterialTheme.typography.displaySmall)
                Text(u.energyUnit, Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.titleMedium)
            }
            NutrientFacts(n, u)
        }
        Panel("Meal") { Chips(Meal.entries, meal, { it.label }) { meal = it } }
        if (page.entry == null) MainButton("Add to ${meal.label.lowercase()}", count != null) { actions.log(listOf(item), page.date, meal, food.name) }
        else MainButton("Save changes", count != null) { actions.change(page.entry.copy(meal = meal, item = item)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            if (page.entry != null) TextButton({ actions.remove(page.entry) }) { Text("Remove", color = Deco.Warning) }
            TextButton({ actions.open(Page.Edit(page.date, page.meal, food)) }) { Text(if (food.source == Source.OWN) "Edit food" else "Make my own version") }
        }
    }
}

private val UnitLabels = Units(UnitChoice()).run { massMeasures + volumeMeasures }.map { it.label }.toSet() + "cup (250 ml)"
private fun isUnit(m: Measure) = m.label in UnitLabels

private fun roundTo(v: Double, m: Measure) = if (m.size == 1.0) kotlin.math.round(v).coerceAtLeast(1.0) else v

@Composable
internal fun NutrientFacts(n: Nutrients, u: Units) = Facts(
    "Protein" to u.grams(n.protein), "Carbs" to u.grams(n.carbs), "Fat" to u.grams(n.fat),
    "Fiber" to n.fiber?.let(u::grams), "Sugar" to n.sugar?.let(u::grams), "Saturated fat" to n.saturated?.let(u::grams),
    "Sodium" to n.sodium?.let { "${u.number(it, 0)} mg" },
)

/** Log a saved meal, all of it or a share. */
@Composable
fun ComboScreen(page: Page.Combo, u: Units, actions: Actions) {
    var saved by remember { mutableStateOf(page.saved) }
    var portions by rememberSaveable { mutableStateOf("1") }
    var meal by rememberSaveable { mutableStateOf(page.meal) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    val share = Units.parse(portions)?.takeIf { it > 0 }
    val items = saved.items.map { it.copy(serving = it.serving.copy(amount = it.serving.amount * (share ?: 1.0))) }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle(saved.name, "Saved meal", actions::back) { TextButton({ renaming = !renaming }) { Text("Rename") } }
        if (renaming) NameEditor("Name", saved.name, { renaming = false }) {
            saved = saved.copy(name = it)
            actions.saveMeal(saved)
            renaming = false
        }
        Panel("Foods") {
            items.forEachIndexed { i, it ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(it.food.name, style = MaterialTheme.typography.bodyLarge)
                        Text("${u.serving(it.serving)}, ${u.energy(it.nutrients.kcal)}", style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
                    }
                    if (items.size > 1) TextButton({
                        saved = saved.copy(items = saved.items.filterIndexed { j, _ -> j != i })
                        actions.saveMeal(saved)
                    }) { Text("Remove") }
                }
            }
            NumberField(portions, { portions = it }, "Portions of this meal", Modifier.fillMaxWidth().padding(top = 12.dp), required = true)
        }
        Panel("What It Comes To") {
            val n = items.map { it.nutrients }.total()
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(u.energyNumber(n.kcal), style = MaterialTheme.typography.displaySmall)
                Text(u.energyUnit, Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.titleMedium)
            }
            NutrientFacts(n, u)
        }
        Panel("Meal") { Chips(Meal.entries, meal, { it.label }) { meal = it } }
        MainButton("Add to ${meal.label.lowercase()}", share != null) { actions.log(items, page.date, meal, saved.name) }
        TextButton({ actions.removeMeal(saved) }, Modifier.align(Alignment.CenterHorizontally)) { Text("Delete meal", color = Deco.Warning) }
    }
}

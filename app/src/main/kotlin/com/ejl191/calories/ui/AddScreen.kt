package com.ejl191.calories.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ejl191.calories.*
import com.ejl191.calories.core.*

private enum class Shelf(val label: String) { FAVORITES("Favorites"), RECENT("Recent"), MEALS("Meals"), OWN("My foods") }

private val Barcode = Regex("\\d{8,14}")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddScreen(page: Page.Add, u: Units, finds: Finds, online: Online, actions: Actions) {
    var query by rememberSaveable { mutableStateOf("") }
    // Opens on whichever list is likely to help, and stays put after a choice.
    var chosen by rememberSaveable { mutableStateOf<Shelf?>(null) }
    val shelf = chosen ?: if (finds.favorites.isEmpty() && finds.recent.isNotEmpty()) Shelf.RECENT else Shelf.FAVORITES
    val focus = LocalFocusManager.current
    fun open(food: Food, last: Serving?) = actions.open(Page.Amount(page.date, page.meal, Item(food, last ?: food.usual(u))))

    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(16.dp)) {
        item(key = "title") { PageTitle("Add to ${page.meal.label}", null, actions::back) }
        item(key = "search") {
            OutlinedTextField(
                query, { query = it; actions.find(it) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                label = { Text("Search foods or type a barcode") }, singleLine = true, shape = MaterialTheme.shapes.extraSmall,
                trailingIcon = if (query.isEmpty()) null else ({ TextButton({ query = ""; actions.find("") }) { Text("Clear") } }),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focus.clearFocus()
                    if (Barcode.matches(query.trim())) actions.barcode(query.trim()) else actions.findOnline()
                }),
            )
        }
        item(key = "ways") {
            val tight = PaddingValues(horizontal = 14.dp)
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                OutlinedButton(actions::scan, shape = MaterialTheme.shapes.extraSmall, contentPadding = tight) { Text("Scan barcode") }
                OutlinedButton({ actions.open(Page.Edit(page.date, page.meal)); actions.takePhoto() }, shape = MaterialTheme.shapes.extraSmall, contentPadding = tight) { Text("Photo of label") }
                OutlinedButton({ actions.open(Page.Edit(page.date, page.meal)) }, shape = MaterialTheme.shapes.extraSmall, contentPadding = tight) { Text("Type it in") }
            }
        }
        if (online.busy) item(key = "busy") { LinearProgressIndicator(Modifier.fillMaxWidth()) }

        @Composable
        fun Known(k: KnownFood) = FoundRow(k.food, k.last, k.food.id in finds.starred, u, actions, onQuickAdd = k.last?.let { { actions.log(listOf(Item(k.food, it)), page.date, page.meal, k.food.name, stay = true) } }) { open(k.food, k.last) }

        if (query.isBlank()) {
            item(key = "shelves") { Chips(Shelf.entries, shelf, { it.label }, Modifier.padding(bottom = 4.dp)) { chosen = it } }
            when (shelf) {
                Shelf.FAVORITES -> foods(finds.favorites, "Tap the star beside a food to keep it here.") { Known(it) }
                Shelf.RECENT -> foods(finds.recent, "Foods you log will appear here.") { Known(it) }
                Shelf.OWN -> foods(finds.own, "Foods you type in or photograph will appear here.") { Known(it) }
                Shelf.MEALS -> if (finds.meals.isEmpty()) item { Empty("Log two or more foods together, then choose Save as meal on that day.") }
                else items(finds.meals, key = { it.id }) { m ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { actions.open(Page.Combo(page.date, page.meal, m)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${m.items.size} foods, ${u.energy(m.nutrients.kcal)}", style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
                        }
                        TextButton({ actions.log(m.items, page.date, page.meal, m.name, stay = true) }) { Text("Add") }
                    }
                }
            }
        } else {
            val code = query.trim()
            if (Barcode.matches(code)) item(key = "code") { MainButton("Look up barcode $code", !online.busy) { focus.clearFocus(); actions.barcode(code) } }
            // Results for an earlier query are on their way out.
            if (finds.query == query) {
                if (finds.known.isNotEmpty()) {
                    item(key = "known") { Heading("Used before") }
                    items(finds.known, key = { "known ${it.food.id}" }) { Known(it) }
                }
                if (finds.library.isNotEmpty()) {
                    item(key = "library") { Heading("Everyday foods") }
                    items(finds.library, key = { "library ${it.id}" }) { f -> FoundRow(f, null, f.id in finds.starred, u, actions, null) { open(f, null) } }
                }
                if (finds.known.isEmpty() && finds.library.isEmpty() && !Barcode.matches(code)) item { Empty("No everyday foods match.") }
            }
            item(key = "packaged") { Heading("Packaged foods") }
            items(online.foods, key = { "online ${it.id}" }) { f -> FoundRow(f, null, f.id in finds.starred, u, actions, null) { open(f, null) } }
            online.message?.let { item(key = "message") { Empty(it) } }
            if (online.foods.isEmpty() && !online.busy) item(key = "online") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    TextButton({ focus.clearFocus(); actions.findOnline() }) { Text("Search Open Food Facts") }
                }
            }
        }
    }
}

private fun LazyListScope.foods(all: List<KnownFood>, empty: String, row: @Composable (KnownFood) -> Unit) =
    if (all.isEmpty()) item { Empty(empty) } else items(all, key = { it.food.id }) { row(it) }

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Deco.Accent)

@Composable
private fun Empty(text: String) = Text(text, Modifier.fillMaxWidth().padding(vertical = 20.dp, horizontal = 12.dp), color = Deco.Muted, textAlign = TextAlign.Center)

@Composable
private fun FoundRow(food: Food, last: Serving?, starred: Boolean, u: Units, actions: Actions, onQuickAdd: (() -> Unit)?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically,
) {
    val serving = last ?: food.usual(u)
    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
        Text(food.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            listOf(food.brand, u.serving(serving), u.energy(food.nutrients(serving).kcal)).filter { it.isNotEmpty() }.joinToString(", "),
            style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
    StarButton(food.name, starred) { actions.star(food, it) }
    if (onQuickAdd != null) TextButton(onQuickAdd) { Text("Add") }
}

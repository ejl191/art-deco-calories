package com.ejl191.calories.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.calories.Actions
import com.ejl191.calories.Day
import com.ejl191.calories.Page
import com.ejl191.calories.core.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val Weekday = DateTimeFormatter.ofPattern("EEEE")
internal val MonthDay = DateTimeFormatter.ofPattern("MMMM d")

internal fun LocalDate.title(today: LocalDate) = when (this) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    today.plusDays(1) -> "Tomorrow"
    else -> format(Weekday)
}

@Composable
fun TodayScreen(day: Day, today: LocalDate, hour: Int, u: Units, actions: Actions) {
    var naming by rememberSaveable { mutableStateOf<Meal?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "top") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton({ actions.goTo(day.date.minusDays(1)) }) { Text("Earlier") }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(day.date.title(today), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Deco.Accent)
                    Text(day.date.format(MonthDay), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted)
                }
                // A week ahead leaves room for planning meals.
                TextButton({ actions.goTo(day.date.plusDays(1)) }, enabled = day.date < today.plusDays(7)) { Text("Later") }
            }
        }
        item(key = "fan") { Fan(day, u) }
        item(key = "macros") { Macros(day.eaten, day.goals, u) }
        item(key = "add") {
            val meal = Meal.at(hour)
            MainButton("Add to ${meal.label.lowercase()}") { actions.open(Page.Add("${day.date}", meal)) }
        }
        for (meal in Meal.entries) item(key = meal.name) {
            MealPanel(
                meal, day.entries.filter { it.meal == meal }, u, naming == meal, onAdd = { actions.open(Page.Add("${day.date}", meal)) },
                onNaming = { naming = if (it) meal else null }, onSave = { name, items -> actions.saveMeal(SavedMeal(name = name, items = items)); naming = null },
            ) {
                actions.open(Page.Amount(it.date, it.meal, it.item, it))
            }
        }
        item(key = "water") { Water(day, u, actions) }
    }
}

@Composable
private fun Fan(day: Day, u: Units) {
    val left = day.goals.kcal - day.eaten.kcal
    val over = left < -0.5
    val number = u.energyNumber(abs(left))
    val under = "${u.energyUnit} ${if (over) "over" else "left"}"
    val sum = "${u.energyNumber(day.eaten.kcal)} eaten of ${u.energy(day.goals.kcal)}"
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$number $under. $sum." }, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(Modifier.widthIn(max = 440.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            val radius = maxWidth / 2 - 10.dp
            // The number belongs to the drawing, so it follows the fan's size and not the phone's text size.
            val room = with(LocalDensity.current) { (radius * if (number.length > 5) 0.36f else 0.42f).toSp() }
            Canvas(Modifier.fillMaxWidth().height(radius + 12.dp)) {
                drawIntoCanvas {
                    Glyphs.fan(
                        it.nativeCanvas, center.x, size.height, radius.toPx() * 0.6f, radius.toPx(), day.eaten.kcal, day.goals.kcal,
                        Deco.Accent.toArgb(), Deco.Line.copy(alpha = 0.55f).toArgb(), Deco.Warning.toArgb(), 1.2f.dp.toPx(),
                    )
                }
            }
            Text(number, style = MaterialTheme.typography.displayMedium.copy(fontSize = room, lineHeight = room), color = if (over) Deco.Warning else Deco.Ink, maxLines = 1)
        }
        Text(under, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleMedium, color = if (over) Deco.Warning else Deco.Ink)
        Text(sum, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted)
    }
}

@Composable
internal fun Macros(eaten: Nutrients, goals: Goals, u: Units) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
    Macro("Protein", eaten.protein, goals.protein, u, Modifier.weight(1f))
    Macro("Carbs", eaten.carbs, goals.carbs, u, Modifier.weight(1f))
    Macro("Fat", eaten.fat, goals.fat, u, Modifier.weight(1f))
}

@Composable
private fun Macro(name: String, grams: Double, goal: Double, u: Units, modifier: Modifier) = Column(
    modifier.clearAndSetSemantics { contentDescription = "$name, ${u.grams(grams)} of ${u.grams(goal)}" }, horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(name, style = MaterialTheme.typography.labelMedium, color = Deco.Muted)
    Text(u.grams(grams), style = MaterialTheme.typography.titleMedium, maxLines = 1)
    Bar(grams, goal, Modifier.padding(vertical = 6.dp).fillMaxWidth())
    Text("of ${u.grams(goal)}", style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 1)
}

/** Progress toward a goal. Full at the goal; the words beside it say how far past. */
@Composable
internal fun Bar(value: Double, goal: Double, modifier: Modifier = Modifier) = Canvas(modifier.height(5.dp)) {
    drawLine(Deco.Line.copy(alpha = 0.5f), Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
    val part = if (goal > 0) (value / goal).coerceIn(0.0, 1.0).toFloat() else 0f
    if (part > 0) drawRoundRect(Deco.Accent, size = Size((size.width * part).coerceAtLeast(size.height), size.height), cornerRadius = CornerRadius(size.height / 2))
}

@Composable
private fun MealPanel(
    meal: Meal, entries: List<Entry>, u: Units, naming: Boolean, onAdd: () -> Unit, onNaming: (Boolean) -> Unit, onSave: (String, List<Item>) -> Unit, onOpen: (Entry) -> Unit,
) = Panel(meal.label) {
    val total = entries.map { it.nutrients }.total()
    entries.forEach { e -> FoodRow(e.item.food.name, u.serving(e.item.serving), u.energyNumber(e.nutrients.kcal)) { onOpen(e) } }
    if (entries.size > 1) Text(
        "${u.energy(total.kcal)}, ${u.grams(total.protein)} protein, ${u.grams(total.carbs)} carbs, ${u.grams(total.fat)} fat",
        Modifier.fillMaxWidth().padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted, textAlign = TextAlign.Center,
    )
    if (naming && entries.isNotEmpty()) NameEditor(
        "Name for this meal", entries.first().item.food.name.substringBefore(',') + if (entries.size > 1) " and ${entries.size - 1} more" else "", { onNaming(false) },
    ) { onSave(it, entries.map { e -> e.item }) }
    else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton(onAdd) { Text("Add food") }
        if (entries.size > 1) TextButton({ onNaming(true) }) { Text("Save as meal") }
    }
}

@Composable
internal fun FoodRow(name: String, detail: String, end: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClickLabel = "Change", onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(name, style = MaterialTheme.typography.bodyLarge)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
    }
    Text(end, style = MaterialTheme.typography.bodyLarge)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Water(day: Day, u: Units, actions: Actions) = Panel("Water") {
    Text("${u.volume(day.waterMl)} of ${u.volume(day.goals.waterMl)}", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Bar(day.waterMl, day.goals.waterMl, Modifier.padding(vertical = 10.dp).fillMaxWidth())
    // Remembers this visit's taps, so a slip can be taken back exactly.
    val taps = remember(day.date) { mutableStateListOf<Double>() }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        u.waterSteps.forEach { ml ->
            OutlinedButton({ taps += ml; actions.addWater(day.date, ml) }, shape = MaterialTheme.shapes.extraSmall, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("+ ${u.volume(ml)}") }
        }
    }
    val back = taps.lastOrNull() ?: u.waterSteps.first()
    if (day.waterMl > 0) TextButton({ taps.removeLastOrNull(); actions.addWater(day.date, -back) }, Modifier.align(Alignment.CenterHorizontally)) { Text("Take back ${u.volume(minOf(back, day.waterMl))}") }
}

/** Asks for a name in place, below what it names. */
@Composable
internal fun NameEditor(label: String, suggestion: String, onCancel: () -> Unit, onSave: (String) -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
    var name by rememberSaveable { mutableStateOf(suggestion) }
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = MaterialTheme.shapes.extraSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton(onCancel) { Text("Cancel") }
        TextButton({ onSave(name.trim()) }, enabled = name.isNotBlank()) { Text("Save") }
    }
}

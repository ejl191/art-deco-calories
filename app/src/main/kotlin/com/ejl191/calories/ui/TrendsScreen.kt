package com.ejl191.calories.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ejl191.calories.Actions
import com.ejl191.calories.Settings
import com.ejl191.calories.Trends
import com.ejl191.calories.core.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val DayAndYear = DateTimeFormatter.ofPattern("MMM d, yyyy")

@Composable
fun TrendsScreen(t: Trends, settings: Settings, today: LocalDate, u: Units, actions: Actions) {
    val s = remember(t) { Summary(t.totals) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Trends", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Deco.Accent)
                Chips(listOf(7, 30, 90, 365), t.days, { if (it == 365) "Year" else "$it days" }, Modifier.padding(top = 8.dp), onPick = actions::showDays)
            }
        }
        item {
            Panel(if (u.choice.energy == EnergyUnit.KCAL) "Calories" else "Energy") {
                val summary = s.average?.let {
                    "Average ${u.energy(it.kcal)} a day. " + when {
                        s.daysLogged == 1 -> if (s.daysOver == 1) "One day logged, over the limit." else "One day logged, within the limit."
                        else -> "${s.daysWithin} of ${s.daysLogged} logged days within the limit."
                    }
                } ?: "Nothing logged in this time."
                EnergyChart(t.totals, summary, u)
            }
        }
        s.average?.let { n ->
            item {
                Panel("Average Day") {
                    Macros(n, s.averageGoals!!, u)
                    Spacer(Modifier.height(16.dp))
                    Facts("Days logged" to "${s.daysLogged} of ${t.totals.size}", "Days over the limit" to "${s.daysOver}", "Water" to s.averageWater?.let(u::volume))
                }
            }
        }
        item { WeightPanel(t, settings, today, u, actions) }
    }
}

@Composable
private fun WeightPanel(t: Trends, settings: Settings, today: LocalDate, u: Units, actions: Actions) = Panel("Weight") {
    var logging by rememberSaveable { mutableStateOf(false) }
    val from = today.minusDays(t.days - 1L)
    val shown = t.weights.filter { it.date in from..today }
    val latest = t.weights.lastOrNull()
    val target = settings.plan.profile?.targetKg
    val summary = when {
        latest == null -> "Log your weight to follow it here."
        shown.size < 2 -> "${u.weight(latest.kg)} on ${latest.date.format(MonthDay)}."
        else -> {
            val change = shown.last().kg - shown.first().kg
            if (abs(change) < 0.05) "${u.weight(latest.kg)}, unchanged over this time." else "${u.weight(latest.kg)}, ${if (change < 0) "down" else "up"} ${u.weightChange(change)} over this time."
        }
    } + if (latest != null && target != null && abs(latest.kg - target) >= 0.05) " ${u.weightChange(latest.kg - target)} to go." else ""
    WeightChart(t.weights, from, today, target, u, summary)
    if (logging) WeightEditor(latest?.kg, today, u, { logging = false }) { date, kg -> actions.putWeight(date, kg); logging = false }
    else MainButton("Log weight", modifier = Modifier.padding(top = 12.dp)) { logging = true }
    t.weights.takeLast(5).reversed().forEach { w ->
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(w.date.format(DayAndYear), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted)
            Text(u.weight(w.kg), style = MaterialTheme.typography.bodyLarge)
            TextButton({ actions.removeWeight(w.date) }) { Text("Remove") }
        }
    }
}

@Composable
private fun WeightEditor(last: Double?, today: LocalDate, u: Units, onCancel: () -> Unit, onSave: (LocalDate, Double) -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
    var kg by remember { mutableStateOf(last) }
    var back by rememberSaveable { mutableIntStateOf(0) }
    val date = today.minusDays(back.toLong())
    WeightField("Weight", last, u) { kg = it }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TextButton({ back++ }) { Text("Earlier") }
        Text(if (back == 0) "Today" else date.format(DayAndYear), style = MaterialTheme.typography.bodyMedium)
        TextButton({ back-- }, enabled = back > 0) { Text("Later") }
    }
    MainButton("Save weight", kg != null) { onSave(date, kg!!) }
    TextButton(onCancel, Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel") }
}

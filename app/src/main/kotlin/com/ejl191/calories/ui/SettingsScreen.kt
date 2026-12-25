package com.ejl191.calories.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.calories.Actions
import com.ejl191.calories.Settings
import com.ejl191.calories.core.*

@Composable
fun SettingsScreen(settings: Settings, u: Units, actions: Actions) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    val units = settings.units
    fun set(change: UnitChoice) = actions.update { it.copy(units = change) }
    Text("Settings", Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Deco.Accent, textAlign = TextAlign.Center)
    Panel("Units") {
        Help("Start from a standard")
        Chips(UnitPreset.entries, UnitPreset.entries.firstOrNull { it.choice == units }, { it.label }) { set(it.choice) }
        Help("Energy", Modifier.padding(top = 10.dp))
        Chips(EnergyUnit.entries, units.energy, { if (it == EnergyUnit.KCAL) "Calories (kcal)" else "Kilojoules (kJ)" }) { set(units.copy(energy = it)) }
        Help("Body weight", Modifier.padding(top = 10.dp))
        Chips(BodyUnit.entries, units.body, { it.label }) { set(units.copy(body = it)) }
        Help("Height", Modifier.padding(top = 10.dp))
        Chips(HeightUnit.entries, units.height, { it.label }) { set(units.copy(height = it)) }
        Help("Food weight", Modifier.padding(top = 10.dp))
        Chips(MassUnit.entries, units.mass, { it.label }) { set(units.copy(mass = it)) }
        Help("Drinks and water", Modifier.padding(top = 10.dp))
        Chips(VolumeUnit.entries, units.volume, { it.label }) { set(units.copy(volume = it)) }
        Help("You can still pick any unit when you add a food. Macros are in grams everywhere.", Modifier.padding(top = 10.dp))
    }
    Panel("Colors") {
        Chips(Look.entries, settings.look, { it.label }) { look -> actions.update { it.copy(look = look) } }
        if (settings.look == Look.CLOCK) Help("Ivory by day, copper early and late, midnight at night.")
    }
    Panel("Your Data") {
        Text("Everything you log stays on this phone, apart from the backup Android makes to your Google account if you have that turned on.", style = MaterialTheme.typography.bodyMedium)
        Text("Searches and barcodes go to Open Food Facts when you look up a packaged food. Label photos are read on the phone and never uploaded. Google's text and barcode readers may send Google statistics about how well they work.", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
    }
    Panel("Sources") {
        Text("Everyday foods: US Department of Agriculture, FoodData Central. \"Typical\" marks an average, for when you do not know the details.", style = MaterialTheme.typography.bodyMedium)
        Text("Packaged foods: Open Food Facts (openfoodfacts.org), under the Open Database License. Volunteers enter these, so check them against the label.", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

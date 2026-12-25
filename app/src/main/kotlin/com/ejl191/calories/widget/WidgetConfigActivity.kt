package com.ejl191.calories.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ejl191.calories.CaloriesApp
import com.ejl191.calories.Day
import com.ejl191.calories.core.Units
import com.ejl191.calories.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(Activity.RESULT_CANCELED, result) // Backing out cancels the placement.
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        enableEdgeToEdge()
        val diary = (application as CaloriesApp).diary
        setContent {
            val settings by diary.settings.collectAsState()
            val palette = remember(settings.look) { settings.look.palette(LocalTime.now()) }
            LaunchedEffect(palette) { window.matchBars(palette) }
            DecoTheme(palette) {
                var config by remember { mutableStateOf(diary.widget(id)) }
                val day by produceState<Day?>(null) { value = withContext(Dispatchers.IO) { diary.day(LocalDate.now()) } }
                day?.let {
                    WidgetCustomizer(config, it, Units(settings.units, Locale.getDefault()), onChange = { c -> config = c }) {
                        diary.putWidget(id, config)
                        CaloriesWidget.redraw(this, AppWidgetManager.getInstance(this), id)
                        setResult(Activity.RESULT_OK, result)
                        finish()
                    }
                }
            }
        }
    }
}

@Composable
fun WidgetCustomizer(config: WidgetConfig, day: Day, units: Units, onChange: (WidgetConfig) -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val renderer = remember { WidgetRenderer(context) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
            val density = LocalDensity.current.density
            val width = maxWidth.value
            val art = remember(config, day, width) { renderer.render(day, config, units, width, 170f, density).asImageBitmap() }
            Image(art, "Widget preview", Modifier.fillMaxWidth().height(170.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel("Contents") {
                Toggle("Macros", config.macros) { onChange(config.copy(macros = it)) }
                Toggle("Water", config.water) { onChange(config.copy(water = it)) }
            }
            Panel("Style") {
                Chips(Metal.entries, config.metal, { it.label }) { onChange(config.copy(metal = it)) }
                Toggle("Frame", config.frame) { onChange(config.copy(frame = it)) }
                Text("Background ${(config.opacity * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                Slider(config.opacity, { onChange(config.copy(opacity = it)) })
            }
        }
        MainButton("Save widget", modifier = Modifier.padding(vertical = 12.dp), onClick = onDone)
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    Switch(on, null)
}

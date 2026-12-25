package com.ejl191.calories.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ejl191.calories.core.Units

/** A number as the person types it. The text is theirs until they leave; it only changes when they change it. */
@Composable
fun NumberField(
    text: String, onText: (String) -> Unit, label: String, modifier: Modifier = Modifier, unit: String = "", help: String? = null, required: Boolean = false,
) {
    val bad = if (text.isBlank()) required else Units.parse(text) == null
    OutlinedTextField(
        text, onText, modifier, label = { Text(label, maxLines = 1) }, singleLine = true, shape = MaterialTheme.shapes.extraSmall,
        suffix = if (unit.isEmpty()) null else ({ Text(unit, color = Deco.Muted) }),
        supportingText = if (text.isNotBlank() && bad) ({ Text("Enter a number") }) else help?.let { { Text(it) } },
        isError = text.isNotBlank() && bad, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/**
 * A number kept in the settings, saved as it is typed. The text starts over when [key] changes, such as when units do.
 * [onValue] receives only usable numbers.
 */
@Composable
fun SettingField(key: Any?, value: String, label: String, modifier: Modifier = Modifier, unit: String = "", help: String? = null, onValue: (Double) -> Unit) {
    var text by rememberSaveable(key) { mutableStateOf(value) }
    NumberField(text, { text = it; Units.parse(it)?.takeIf { v -> v > 0 }?.let(onValue) }, label, modifier, unit, help, required = true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(options: List<T>, selected: T?, label: (T) -> String, modifier: Modifier = Modifier, onPick: (T) -> Unit) =
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onPick(it) }, { Text(label(it)) }) }
    }

@Composable
fun StarButton(name: String, on: Boolean, onChange: (Boolean) -> Unit) = Box(
    Modifier.size(48.dp).toggleable(on, role = Role.Checkbox, onValueChange = onChange).semantics { contentDescription = "Favorite, $name" },
    contentAlignment = Alignment.Center,
) {
    Canvas(Modifier.size(22.dp)) {
        val path = Glyphs.star(center.x, center.y, size.minDimension / 2).asComposePath()
        if (on) drawPath(path, Deco.Accent) else drawPath(path, Deco.Muted, style = Stroke(1.3f.dp.toPx()))
    }
}

/** Small muted text that explains something. */
@Composable
fun Help(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = Deco.Muted)

@Composable
fun Facts(vararg facts: Pair<String, String?>) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    facts.filter { it.second != null }.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { (label, value) ->
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
                    Text(value!!, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** The buttons at the bottom of a page. */
@Composable
fun MainButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = MaterialTheme.shapes.extraSmall) { Text(text) }

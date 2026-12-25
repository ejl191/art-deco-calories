package com.ejl191.calories.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.calories.Actions
import com.ejl191.calories.Label
import com.ejl191.calories.Page
import com.ejl191.calories.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val PerNames = mapOf(LabelPer.SERVING to "One serving", LabelPer.HUNDRED_G to "100 g", LabelPer.HUNDRED_ML to "100 ml")

/** The form's text, exactly as typed. */
data class Draft(
    val name: String = "", val brand: String = "", val per: LabelPer = LabelPer.SERVING,
    val servingName: String = "", val servingSize: String = "", val inMl: Boolean = false,
    val energy: String = "", val protein: String = "", val carbs: String = "", val fat: String = "",
    val fiber: String = "", val sugar: String = "", val saturated: String = "", val sodium: String = "",
) {
    private val numbers get() = listOf(servingSize, energy, protein, carbs, fat, fiber, sugar, saturated, sodium)
    val ready get() = name.isNotBlank() && Units.parse(energy) != null && numbers.all { it.isBlank() || Units.parse(it) != null } &&
        (servingSize.isBlank() || Units.parse(servingSize)!! > 0)

    /** Keeps the id, barcode and other portions of the food being edited. A food from a database becomes a new one of the person's own. */
    fun food(old: Food?, barcode: String?, u: Units): Food {
        fun n(s: String) = Units.parse(s)
        val size = n(servingSize)
        val volume = if (per == LabelPer.SERVING) inMl else per == LabelPer.HUNDRED_ML
        val basis = if (per == LabelPer.SERVING && size == null) Basis.SERVING else if (volume) Basis.VOLUME else Basis.MASS
        val label = if (servingName.isBlank()) Food.SERVING else "${Food.SERVING} (${servingName.trim()})"
        val serving = if (basis == Basis.SERVING) Measure(label, 1.0) else size?.let { Measure(label, it) }
        return Food(
            id = old?.takeIf { it.source == Source.OWN }?.id ?: Food.newId(), name = name.trim(), brand = brand.trim(), basis = basis,
            per = if (basis == Basis.SERVING) 1.0 else if (per == LabelPer.SERVING) size!! else 100.0,
            nutrients = Nutrients(u.kcal(n(energy) ?: 0.0), n(protein) ?: 0.0, n(carbs) ?: 0.0, n(fat) ?: 0.0, n(fiber), n(sugar), n(saturated), n(sodium)),
            portions = listOfNotNull(serving) + old?.portions.orEmpty().drop(1).takeIf { old?.basis == basis }.orEmpty(),
            barcode = old?.barcode ?: barcode,
        )
    }

    /** Fills in what a photo gave, leaving anything it did not. */
    fun with(r: LabelReading, u: Units): Draft {
        fun t(v: Double?, old: String) = v?.let { u.editable(it) } ?: old
        return copy(
            per = r.per, servingName = r.servingName ?: servingName, servingSize = t(r.servingSize, servingSize),
            inMl = if (r.servingSize != null) r.servingInMl else inMl,
            energy = r.kcal?.let { u.editable(u.energyValue(it), 0) } ?: energy, protein = t(r.protein, protein), carbs = t(r.carbs, carbs), fat = t(r.fat, fat),
            fiber = t(r.fiber, fiber), sugar = t(r.sugar, sugar), saturated = t(r.saturated, saturated), sodium = r.sodium?.let { u.editable(it, 0) } ?: sodium,
        )
    }

    companion object {
        fun of(f: Food, u: Units): Draft {
            fun t(v: Double?) = v?.let { u.editable(it) }.orEmpty()
            val n = f.nutrients
            val serving = f.portions.firstOrNull()
            val hundred = f.basis != Basis.SERVING && f.per == 100.0 && serving?.size != 100.0
            return Draft(
                f.name, f.brand, if (!hundred) LabelPer.SERVING else if (f.basis == Basis.VOLUME) LabelPer.HUNDRED_ML else LabelPer.HUNDRED_G,
                serving?.label.orEmpty().let { if (it == Food.SERVING) "" else it.removePrefix("${Food.SERVING} (").let { s -> if (s != it) s.removeSuffix(")") else s } },
                if (f.basis == Basis.SERVING) "" else t(serving?.size ?: f.per.takeIf { !hundred }), f.basis == Basis.VOLUME,
                u.editable(u.energyValue(n.kcal), 1), t(n.protein), t(n.carbs), t(n.fat), t(n.fiber), t(n.sugar), t(n.saturated), t(n.sodium),
            )
        }

        val Saver = listSaver<Draft, Any>(
            { listOf(it.name, it.brand, it.per.name, it.servingName, it.servingSize, it.inMl, it.energy, it.protein, it.carbs, it.fat, it.fiber, it.sugar, it.saturated, it.sodium) },
            { l -> fun s(i: Int) = l[i] as String
                Draft(s(0), s(1), LabelPer.valueOf(s(2)), s(3), s(4), l[5] as Boolean, s(6), s(7), s(8), s(9), s(10), s(11), s(12), s(13)) },
        )
    }
}

/** Type in a food, or let a photo of its label fill in the numbers. */
@Composable
fun FoodEditor(page: Page.Edit, u: Units, label: Label, actions: Actions) {
    val old = page.food
    var d by rememberSaveable(stateSaver = Draft.Saver) { mutableStateOf(old?.let { Draft.of(it, u) } ?: Draft()) }
    var applied by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(label) {
        if (label.reading != null && label.number != applied) {
            d = d.with(label.reading, u)
            applied = label.number
        }
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle(if (old == null) "New Food" else if (old.source == Source.OWN) "Edit Food" else "Your Version", page.barcode?.let { "Barcode $it" }, actions::back)
        page.note?.let { Text(it, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }

        Panel("Nutrition Label") {
            if (label.photo != null) Photo(label.photo)
            if (label.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
            Text(
                if (label.busy) "Reading the label…" else label.message ?: "Photograph the nutrition facts to fill in the numbers. The photo stays on your phone.",
                Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                color = if (label.message != null && label.reading == null) Deco.Warning else Deco.Ink,
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                OutlinedButton(actions::takePhoto, enabled = !label.busy, shape = MaterialTheme.shapes.extraSmall) { Text(if (label.photo == null) "Take photo" else "Retake") }
                OutlinedButton(actions::pickPhoto, enabled = !label.busy, shape = MaterialTheme.shapes.extraSmall) { Text("Choose photo") }
            }
        }
        Panel("Name") {
            OutlinedTextField(d.name, { d = d.copy(name = it) }, Modifier.fillMaxWidth(), label = { Text("Food") }, singleLine = true, shape = MaterialTheme.shapes.extraSmall)
            OutlinedTextField(d.brand, { d = d.copy(brand = it) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Brand, if any") }, singleLine = true, shape = MaterialTheme.shapes.extraSmall)
        }
        Panel("Serving") {
            Help("The numbers below are for")
            Chips(LabelPer.entries, d.per, { PerNames.getValue(it) }) { d = d.copy(per = it) }
            OutlinedTextField(
                d.servingName, { d = d.copy(servingName = it) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Serving, such as 2/3 cup") },
                singleLine = true, shape = MaterialTheme.shapes.extraSmall,
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val ml = if (d.per == LabelPer.SERVING) d.inMl else d.per == LabelPer.HUNDRED_ML
                NumberField(d.servingSize, { d = d.copy(servingSize = it) }, "Serving size", Modifier.weight(1f), if (ml) "ml" else "g")
                if (d.per == LabelPer.SERVING) Chips(listOf(false, true), d.inMl, { if (it) "ml" else "g" }) { d = d.copy(inMl = it) }
            }
            Help("Add the size to also measure this food by weight or volume.", Modifier.padding(top = 4.dp))
        }
        Panel("Numbers for ${if (d.per == LabelPer.SERVING) "One Serving" else PerNames.getValue(d.per)}") {
            NumberField(d.energy, { d = d.copy(energy = it) }, if (u.choice.energy == EnergyUnit.KCAL) "Calories" else "Energy", Modifier.fillMaxWidth(), u.energyUnit, required = true)
            Pair2({ NumberField(d.protein, { d = d.copy(protein = it) }, "Protein", it, "g") }, { NumberField(d.carbs, { d = d.copy(carbs = it) }, "Carbs", it, "g") })
            Pair2({ NumberField(d.fat, { d = d.copy(fat = it) }, "Fat", it, "g") }, { NumberField(d.saturated, { d = d.copy(saturated = it) }, "Saturated", it, "g") })
            Pair2({ NumberField(d.fiber, { d = d.copy(fiber = it) }, "Fiber", it, "g") }, { NumberField(d.sugar, { d = d.copy(sugar = it) }, "Sugar", it, "g") })
            NumberField(d.sodium, { d = d.copy(sodium = it) }, "Sodium", Modifier.fillMaxWidth().padding(top = 8.dp), "mg")
            Help("Only the name and ${if (u.choice.energy == EnergyUnit.KCAL) "calories" else "energy"} are needed.", Modifier.padding(top = 8.dp))
        }
        MainButton("Save food", d.ready) { actions.saveFood(d.food(old, page.barcode, u), page) }
        if (old?.source == Source.OWN) TextButton({ actions.forgetFood(old) }, Modifier.align(Alignment.CenterHorizontally)) { Text("Delete food", color = Deco.Warning) }
    }
}

@Composable
private fun Pair2(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { a(Modifier.weight(1f)); b(Modifier.weight(1f)) }

@Composable
private fun Photo(uri: String) {
    val context = LocalContext.current
    val picture by produceState<Bitmap?>(null, uri) { value = withContext(Dispatchers.IO) { runCatching { load(context, Uri.parse(uri)) }.getOrNull() } }
    picture?.let { Image(it.asImageBitmap(), "Your label photo", Modifier.fillMaxWidth().heightIn(max = 320.dp).padding(bottom = 10.dp), contentScale = ContentScale.Fit) }
}

/** Shrinks large photos while decoding, to spare memory. */
private fun load(context: Context, uri: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= 28) {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 1200).coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
} else {
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }) }
}

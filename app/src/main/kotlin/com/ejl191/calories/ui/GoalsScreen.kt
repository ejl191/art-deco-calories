package com.ejl191.calories.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.calories.Actions
import com.ejl191.calories.Settings
import com.ejl191.calories.core.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.floor

private val MonthYear = DateTimeFormatter.ofPattern("MMMM d, yyyy")
private val HealthyKg = 20.0..400.0

@Composable
fun GoalsScreen(settings: Settings, weight: WeighIn?, today: LocalDate, u: Units, actions: Actions) {
    val plan = settings.plan
    val goals = plan.goals(weight?.kg, today)
    fun update(change: (Plan) -> Plan) = actions.update { it.copy(plan = change(it.plan)) }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Goals", Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Deco.Accent, textAlign = TextAlign.Center)
        LimitPanel(plan, goals, weight, today, u, ::update)
        ProfilePanel(plan.profile, weight, today, u) { p, kg ->
            // Asking for a plan means wanting its limit, not a number typed earlier.
            update { it.copy(profile = p, limit = null) }
            if (weight == null || abs(weight.kg - kg) >= 0.05) actions.putWeight(today, kg)
        }
        MacroPanel(plan, goals, u, ::update)
        Panel("Water") {
            val v = u.choice.volume
            SettingField(v, u.editable(plan.waterMl / v.ml, if (v == VolumeUnit.ML) 0 else 1), "Daily water goal", Modifier.fillMaxWidth(), if (v == VolumeUnit.US_CUP || v == VolumeUnit.METRIC_CUP) "cups" else v.short) { typed ->
                (typed * v.ml).takeIf { it <= 20_000 }?.let { ml -> update { it.copy(waterMl = ml) } }
            }
        }
    }
}

@Composable
private fun LimitPanel(plan: Plan, goals: Goals, weight: WeighIn?, today: LocalDate, u: Units, update: ((Plan) -> Plan) -> Unit) = Panel("Daily Limit") {
    val profile = plan.profile
    val s = if (profile != null && weight != null) Targets.suggest(profile, weight.kg, today) else null
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(u.energyNumber(goals.kcal), style = MaterialTheme.typography.displaySmall)
        Text("${u.energyUnit} a day", style = MaterialTheme.typography.titleMedium)
    }
    val words = when {
        s == null -> "This is the amount food labels use as a reference. Fill in your weight goal below for a limit of your own."
        Caution.UNDER_18 in s.cautions -> "These calculations are for adults. A doctor or dietitian can set a goal that suits you."
        Caution.TARGET_UNDERWEIGHT in s.cautions -> "Your target is below the healthy range for your height, which starts at ${u.weight(18.5 * (profile!!.heightCm / 100).let { it * it })}. Choose a higher target to get a suggestion."
        s.pace == 0.0 && Caution.SLOWED !in s.cautions -> "You are at your target. About ${u.energy(s.maintenance!!)} a day should keep you there."
        else -> {
            val losing = profile!!.targetKg < weight!!.kg
            "You use about ${u.energy(s.maintenance!!)} a day. Eating ${u.energy(s.kcal!!)} should ${if (losing) "take off" else "add"} about ${u.weightChange(s.pace)} a week" +
                (s.finish?.let { ", reaching ${u.weight(profile.targetKg)} around ${it.format(MonthYear)}." } ?: ".")
        }
    }
    Text(words, Modifier.fillMaxWidth().padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    if (s != null && Caution.SLOWED in s.cautions) Caution("The pace you chose needs less than ${u.energy(Targets.lowest(profile!!.sex))} a day, which is only safe with medical supervision. This limit is slower but safer.")

    val own = plan.limit != null
    Chips(listOf(false, true), own, { if (it) "My own number" else if (s?.kcal != null) "Follow the suggestion" else "Use the standard" }, Modifier.padding(top = 12.dp)) { on ->
        update { it.copy(limit = if (on) goals.kcal else null) }
    }
    if (own) {
        SettingField(u.choice.energy, u.editable(u.energyValue(goals.kcal), 0), "Daily limit", Modifier.fillMaxWidth().padding(top = 4.dp), u.energyUnit) { typed ->
            u.kcal(typed).takeIf { it in 100.0..20_000.0 }?.let { kcal -> update { it.copy(limit = kcal) } }
        }
        val lowest = Targets.lowest(profile?.sex ?: Sex.FEMALE)
        if (goals.kcal < lowest - 0.5) Caution("Eating less than ${u.energy(lowest)} a day is only safe with medical supervision.")
    }
    Help("Estimates for healthy adults, not medical advice. Ask a doctor first if you are pregnant, have a health condition or have had an eating disorder.", Modifier.padding(top = 12.dp))
}

@Composable
private fun Caution(text: String) = Text(text, Modifier.fillMaxWidth().padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Warning, textAlign = TextAlign.Center)

@Composable
private fun ProfilePanel(profile: Profile?, weight: WeighIn?, today: LocalDate, u: Units, onSave: (Profile, Double) -> Unit) = Panel("Weight Goal") {
    var editing by rememberSaveable { mutableStateOf(false) }
    if (profile != null && weight != null && !editing) {
        Facts(
            "Weight now" to u.weight(weight.kg), "Target" to u.weight(profile.targetKg),
            "Pace" to "${u.weightChange(profile.pace)} a week", "Activity" to profile.activity.label,
            "Height" to u.height(profile.heightCm), "Born" to "${profile.birthYear}",
        )
        TextButton({ editing = true }, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)) { Text("Change") }
        return@Panel
    }
    var sex by rememberSaveable { mutableStateOf(profile?.sex) }
    var born by rememberSaveable { mutableStateOf(profile?.birthYear?.toString().orEmpty()) }
    var height by rememberSaveable { mutableStateOf(profile?.heightCm) }
    var now by rememberSaveable { mutableStateOf(weight?.kg) }
    var target by rememberSaveable { mutableStateOf(profile?.targetKg) }
    var activity by rememberSaveable { mutableStateOf(profile?.activity ?: Activity.LIGHT) }
    var pace by rememberSaveable { mutableDoubleStateOf(profile?.pace ?: if (u.choice.body == BodyUnit.KG) 0.5 else KG_PER_LB) }

    Help("Sex, as used by the energy equation")
    Chips(Sex.entries, sex, { it.label }) { sex = it }
    NumberField(born, { born = it }, "Year of birth", Modifier.fillMaxWidth())
    HeightField(height, u) { height = it }
    WeightField("Weight now", now, u) { now = it }
    WeightField("Target weight", target, u) { target = it }
    Help("Activity", Modifier.padding(top = 12.dp))
    Chips(Activity.entries, activity, { it.label }) { activity = it }
    Help(activity.detail)
    Help("Pace", Modifier.padding(top = 12.dp))
    val paces = if (u.choice.body == BodyUnit.KG) listOf(0.25, 0.5, 0.75, 1.0) else listOf(0.5, 1.0, 1.5, 2.0).map { it * KG_PER_LB }
    // A pace set in other units shows as its nearest neighbor here.
    Chips(paces, paces.minBy { abs(it - pace) }, { "${u.weightChange(it)} a week" }) { pace = it }

    val year = born.trim().toIntOrNull()?.takeIf { it in today.year - 115..today.year }
    val ready = sex != null && year != null && height != null && now != null && target != null
    MainButton("Work out my limit", ready, Modifier.padding(top = 12.dp)) {
        onSave(Profile(sex!!, year!!, height!!, activity, target!!, pace), now!!)
        editing = false
    }
    if (!ready) Help("Fill in every line to continue.", Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp))
}

/** Reports null while the text is not a possible weight. */
@Composable
internal fun WeightField(label: String, kg: Double?, u: Units, onKg: (Double?) -> Unit) {
    val unit = u.choice.body
    fun report(v: Double?) = onKg(v?.takeIf { it in HealthyKg })
    if (unit == BodyUnit.STONE) {
        val pounds = kg?.let { Math.round(it / KG_PER_LB * 10) / 10.0 }
        var st by rememberSaveable { mutableStateOf(pounds?.let { "${floor(it / 14).toInt()}" }.orEmpty()) }
        var lb by rememberSaveable { mutableStateOf(pounds?.let { u.editable(it % 14, 1) }.orEmpty()) }
        fun send() = report(Units.parse(st)?.let { s -> (s * 14 + (if (lb.isBlank()) 0.0 else Units.parse(lb) ?: return@let null)) * KG_PER_LB })
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(st, { st = it; send() }, label, Modifier.weight(1f), "st")
            NumberField(lb, { lb = it; send() }, "and", Modifier.weight(1f), "lb")
        }
    } else {
        val size = if (unit == BodyUnit.LB) KG_PER_LB else 1.0
        var text by rememberSaveable { mutableStateOf(kg?.let { u.editable(it / size, 1) }.orEmpty()) }
        NumberField(text, { text = it; report(Units.parse(it)?.times(size)) }, label, Modifier.fillMaxWidth().padding(top = 6.dp), unit.label)
    }
}

@Composable
private fun HeightField(cm: Double?, u: Units, onCm: (Double?) -> Unit) {
    fun report(v: Double?) = onCm(v?.takeIf { it in 90.0..260.0 })
    if (u.choice.height == HeightUnit.FEET) {
        val inches = cm?.let { Math.round(it / 2.54 * 2) / 2.0 }
        var ft by rememberSaveable { mutableStateOf(inches?.let { "${floor(it / 12).toInt()}" }.orEmpty()) }
        var inch by rememberSaveable { mutableStateOf(inches?.let { u.editable(it % 12, 1) }.orEmpty()) }
        fun send() = report(Units.parse(ft)?.let { f -> (f * 12 + (if (inch.isBlank()) 0.0 else Units.parse(inch) ?: return@let null)) * 2.54 })
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(ft, { ft = it; send() }, "Height", Modifier.weight(1f), "ft")
            NumberField(inch, { inch = it; send() }, "and", Modifier.weight(1f), "in")
        }
    } else {
        var text by rememberSaveable { mutableStateOf(cm?.let { u.editable(it, 1) }.orEmpty()) }
        NumberField(text, { text = it; report(Units.parse(it)) }, "Height", Modifier.fillMaxWidth().padding(top = 6.dp), "cm")
    }
}

@Composable
private fun MacroPanel(plan: Plan, goals: Goals, u: Units, update: ((Plan) -> Plan) -> Unit) = Panel("Macros") {
    Chips(MacroPreset.entries, plan.macros, { it.label }) { p ->
        // Start from what was showing, so choosing "My own" changes nothing by itself.
        update { if (p == MacroPreset.CUSTOM) it.copy(macros = p, protein = goals.protein, carbs = goals.carbs, fat = goals.fat) else it.copy(macros = p) }
    }
    if (plan.macros != MacroPreset.CUSTOM) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            listOf(Triple("Protein", goals.protein, plan.macros.protein), Triple("Carbs", goals.carbs, plan.macros.carbs), Triple("Fat", goals.fat, plan.macros.fat)).forEach { (name, grams, percent) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(name, style = MaterialTheme.typography.labelMedium, color = Deco.Muted)
                    Text(u.grams(grams), style = MaterialTheme.typography.titleMedium)
                    Text("$percent%", style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
                }
            }
        }
    } else {
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun ok(v: Double) = v <= 2000
            SettingField(null, u.editable(goals.protein, 0), "Protein", Modifier.weight(1f), "g") { v -> if (ok(v)) update { it.copy(protein = v) } }
            SettingField(null, u.editable(goals.carbs, 0), "Carbs", Modifier.weight(1f), "g") { v -> if (ok(v)) update { it.copy(carbs = v) } }
            SettingField(null, u.editable(goals.fat, 0), "Fat", Modifier.weight(1f), "g") { v -> if (ok(v)) update { it.copy(fat = v) } }
        }
        val sum = Nutrients(0.0, goals.protein, goals.carbs, goals.fat).fromMacros
        val gap = sum - goals.kcal
        Text(
            "Together these make ${u.energy(sum)}, " + if (abs(gap) <= goals.kcal * 0.03) "which matches your limit." else "${u.energyNumber(abs(gap))} ${if (gap > 0) "more" else "less"} than your limit.",
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = if (gap > goals.kcal * 0.03) Deco.Warning else Deco.Ink,
        )
    }
}

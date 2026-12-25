package com.ejl191.calories.core

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

const val KJ_PER_KCAL = 4.184
const val KG_PER_LB = 0.45359237
const val G_PER_OZ = 28.349523125
const val ML_PER_US_FL_OZ = 29.5735295625
const val ML_PER_IMPERIAL_FL_OZ = 28.4130625

@Serializable enum class EnergyUnit(val label: String) { KCAL("kcal"), KJ("kJ") }
@Serializable enum class BodyUnit(val label: String) { LB("lb"), KG("kg"), STONE("st and lb") }
@Serializable enum class HeightUnit(val label: String) { FEET("ft and in"), CM("cm") }
@Serializable enum class MassUnit(val label: String) { G("Grams"), OZ("Ounces") }

@Serializable
enum class VolumeUnit(val label: String, val short: String, val ml: Double) {
    ML("Milliliters", "ml", 1.0),
    US_FL_OZ("US fl oz", "fl oz", ML_PER_US_FL_OZ),
    US_CUP("US cups", "cup", ML_PER_US_FL_OZ * 8),
    IMPERIAL_FL_OZ("Imperial fl oz", "fl oz", ML_PER_IMPERIAL_FL_OZ),
    METRIC_CUP("Metric cups", "cup", 250.0),
}

/** Which units to show. Everything is stored in kcal, kg, cm, g and ml. */
@Serializable
data class UnitChoice(
    val energy: EnergyUnit = EnergyUnit.KCAL,
    val body: BodyUnit = BodyUnit.LB,
    val height: HeightUnit = HeightUnit.FEET,
    val mass: MassUnit = MassUnit.G,
    val volume: VolumeUnit = VolumeUnit.US_FL_OZ,
)

enum class UnitPreset(val label: String, val choice: UnitChoice) {
    US("US", UnitChoice()),
    UK("UK", UnitChoice(EnergyUnit.KCAL, BodyUnit.STONE, HeightUnit.FEET, MassUnit.G, VolumeUnit.ML)),
    METRIC("Metric", UnitChoice(EnergyUnit.KCAL, BodyUnit.KG, HeightUnit.CM, MassUnit.G, VolumeUnit.ML)),
    METRIC_KJ("Metric, kJ", UnitChoice(EnergyUnit.KJ, BodyUnit.KG, HeightUnit.CM, MassUnit.G, VolumeUnit.ML));

    companion object {
        /** A starting point for the phone's region. */
        fun forCountry(code: String) = when (code.uppercase(Locale.ROOT)) {
            "US", "LR", "" -> US
            "GB", "IE" -> UK
            "AU", "NZ" -> METRIC_KJ
            else -> METRIC
        }
    }
}

class Units(val choice: UnitChoice, private val locale: Locale = Locale.US) {
    // Energy
    val energyUnit get() = choice.energy.label
    fun energyValue(kcal: Double): Double = if (choice.energy == EnergyUnit.KJ) kcal * KJ_PER_KCAL else kcal
    fun kcal(shown: Double): Double = if (choice.energy == EnergyUnit.KJ) shown / KJ_PER_KCAL else shown
    /** "1,850", without a unit. */
    fun energyNumber(kcal: Double): String = "%,d".format(locale, energyValue(kcal).roundToLong())
    fun energy(kcal: Double): String = "${energyNumber(kcal)} $energyUnit"

    /** Macros are in grams everywhere. */
    fun grams(g: Double): String = "${if (g < 9.95 && abs(g - g.roundToInt()) >= 0.05) number(g, 1) else "%,d".format(locale, g.roundToLong())} g"

    // Body weight and height
    fun weight(kg: Double): String = when (choice.body) {
        BodyUnit.KG -> "${number(kg, 1)} kg"
        BodyUnit.LB -> "${number(kg / KG_PER_LB, 1)} lb"
        BodyUnit.STONE -> {
            val tenths = (kg / KG_PER_LB * 10).roundToLong()
            "${tenths / 140} st ${number(tenths % 140 / 10.0, 1)} lb"
        }
    }

    /** A difference in weight. Stone is too coarse for these, so it reads in pounds. */
    fun weightChange(kg: Double): String =
        if (choice.body == BodyUnit.KG) "${number(abs(kg), 1)} kg" else "${number(abs(kg) / KG_PER_LB, 1)} lb"

    fun height(cm: Double): String = when (choice.height) {
        HeightUnit.CM -> "${cm.roundToInt()} cm"
        HeightUnit.FEET -> (cm / 2.54).roundToInt().let { "${it / 12} ft ${it % 12} in" }
    }

    // Food and drink
    val massMeasures: List<Measure> by lazy {
        val metric = listOf(Measure("g", 1.0), Measure("kg", 1000.0))
        val us = listOf(Measure("oz", G_PER_OZ), Measure("lb", G_PER_OZ * 16))
        if (choice.mass == MassUnit.OZ) us + metric else metric + us
    }

    val volumeMeasures: List<Measure> by lazy {
        val metric = listOf(Measure("ml", 1.0), Measure("liter", 1000.0))
        val us = listOf(Measure("fl oz (US)", ML_PER_US_FL_OZ), Measure("cup (US)", ML_PER_US_FL_OZ * 8), Measure("pint (US)", ML_PER_US_FL_OZ * 16))
        val imperial = listOf(Measure("fl oz (imperial)", ML_PER_IMPERIAL_FL_OZ), Measure("pint (imperial)", ML_PER_IMPERIAL_FL_OZ * 20))
        val metricCup = listOf(Measure("cup (250 ml)", 250.0))
        val spoons = if (choice.volume == VolumeUnit.US_FL_OZ || choice.volume == VolumeUnit.US_CUP)
            listOf(Measure("tbsp", ML_PER_US_FL_OZ / 2), Measure("tsp", ML_PER_US_FL_OZ / 6))
        else listOf(Measure("tbsp", 15.0), Measure("tsp", 5.0))
        when (choice.volume) {
            VolumeUnit.ML -> metric + metricCup + imperial + us
            VolumeUnit.US_FL_OZ -> us + metric + imperial + metricCup
            VolumeUnit.US_CUP -> listOf(us[1], us[0], us[2]) + metric + imperial + metricCup
            VolumeUnit.IMPERIAL_FL_OZ -> imperial + metric + metricCup + us
            VolumeUnit.METRIC_CUP -> metricCup + metric + imperial + us
        } + spoons
    }

    fun volume(ml: Double): String = choice.volume.let { v ->
        val shown = ml / v.ml
        when (v) {
            VolumeUnit.ML -> "${"%,d".format(locale, shown.roundToLong())} ml"
            VolumeUnit.US_CUP, VolumeUnit.METRIC_CUP -> number(shown, 1).let { "$it ${if (it == number(1.0, 1)) "cup" else "cups"}" }
            else -> "${number(shown, if (shown < 10) 1 else 0)} fl oz"
        }
    }

    /** One-tap amounts of water, in ml. */
    val waterSteps: List<Double> get() = when (choice.volume) {
        VolumeUnit.ML -> listOf(150.0, 250.0, 500.0)
        VolumeUnit.US_FL_OZ -> listOf(8.0, 12.0, 16.0).map { it * ML_PER_US_FL_OZ }
        VolumeUnit.IMPERIAL_FL_OZ -> listOf(5.0, 10.0, 20.0).map { it * ML_PER_IMPERIAL_FL_OZ }
        VolumeUnit.US_CUP, VolumeUnit.METRIC_CUP -> listOf(0.5, 1.0, 2.0).map { it * choice.volume.ml }
    }

    /** "2 servings", "1.5 cup, diced", "150 g". */
    fun serving(s: Serving): String {
        val label = s.measure.label
        // "2 × 6 oz container", as "2 6 oz" would read as 26.
        val times = if (s.amount != 1.0 && label.firstOrNull()?.isDigit() == true) "× " else ""
        return "${number(s.amount, 2)} $times${if (s.amount > 1) plural(label) else label}"
    }

    /** "egg" becomes "eggs", and "cup, cooked" becomes "cups, cooked". Units and sizes stay as they are. */
    internal fun plural(label: String): String {
        val end = Regex(""",| \(""").find(label)?.range?.first ?: label.length
        val head = label.substring(0, end)
        val last = head.substringAfterLast(' ').substringAfterLast('/').lowercase()
        if (last.length < 3 || !last.all { it.isLetter() } || last in SAME_FOR_MANY || last.endsWith("s")) return label
        return head + (if (last.endsWith("ch") || last.endsWith("sh") || last.endsWith("x")) "es" else "s") + label.substring(end)
    }

    /** Up to [digits] decimals, dropping trailing zeros. */
    fun number(v: Double, digits: Int): String {
        val s = "%,.${digits}f".format(locale, v)
        val point = java.text.DecimalFormatSymbols.getInstance(locale).decimalSeparator
        val trimmed = if (digits > 0) s.trimEnd('0').trimEnd(point) else s
        return if (trimmed == "-0") "0" else trimmed
    }

    /** What to put in a text field: like [number], without grouping. */
    fun editable(v: Double, digits: Int = 2): String =
        number(v, digits).replace(java.text.DecimalFormatSymbols.getInstance(locale).groupingSeparator.toString(), "")

    companion object {
        private val SAME_FOR_MANY = setOf("tbsp", "tsp", "small", "medium", "large", "regular", "whole", "half", "individual", "miniature", "spaghetti")
        /** Reads what a person typed. Accepts a comma or a point as the decimal mark. Null if it is not a number. */
        fun parse(typed: String): Double? = typed.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    }
}

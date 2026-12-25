package com.ejl191.calories.core

import java.io.BufferedReader
import java.text.Normalizer
import java.util.Locale

/**
 * Matches foods against typed words. Each word must match, or start, some word of the food's name or brand.
 *
 * Names put the food first and details after commas, as USDA does: "Rice, white, cooked". So "rice" should find that
 * before "Rice cake", where rice is only part of the food.
 */
object FoodSearch {
    /** A name prepared for matching. */
    class Title(name: String, brand: String = "") {
        internal class Part(val words: List<String>) {
            val roots = words.map(::root)
            /** Says nothing that sets the food apart from what people usually mean. */
            val plain = words.joinToString(" ") in PLAIN
        }

        internal val parts = (name.split(',', ';') + brand).map { Part(words(it)) }.filter { it.words.isNotEmpty() }
        /** The version people most likely mean, among otherwise equal ones. */
        internal val likely = if (parts.any { it.words == TYPICAL }) 6 else if (parts.any { it.words == RAW }) 5 else 0
    }

    private val TYPICAL = listOf("typical")
    private val RAW = listOf("raw")
    private val PLAIN = setOf("typical", "whole", "raw", "fresh", "cooked", "plain", "no added fat", "skin not eaten", "regular", "from raw", "from restaurant or fast food")
    /** Other names for foods in the USDA list, British ones above all. */
    private val SAME = mapOf(
        "donut" to "doughnut", "yoghurt" to "yogurt", "aubergine" to "eggplant", "courgette" to "zucchini", "prawn" to "shrimp",
        "porridge" to "oatmeal", "crisp" to "chip", "mince" to "ground", "minced" to "ground", "coriander" to "cilantro", "rocket" to "arugula",
        "sweetcorn" to "corn", "whisky" to "whiskey", "wholemeal" to "wheat", "beetroot" to "beet", "swede" to "rutabaga", "coke" to "cola",
        "garbanzo" to "chickpea", "capsicum" to "pepper", "bell" to "sweet",
    ).entries.associate { root(it.key) to root(it.value) }
    private val MARKS = Regex("\\p{M}+")
    private val APOSTROPHES = Regex("['’]")
    /** Typed out of habit, so a food without them still matches. */
    private val SMALL = setOf("a", "an", "and", "of", "the", "with", "in", "some", "or", "from")
    private val BREAKS = Regex("[^\\p{L}\\p{N}]+")

    fun words(s: String): List<String> {
        val plain = if (s.all { it.code < 128 }) s else Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "")
        return plain.lowercase(Locale.ROOT).replace(APOSTROPHES, "").split(BREAKS).filter { it.isNotEmpty() }
    }

    /** The same for singular and plural: eggs and egg, berries and berry, cookies and cookie, peaches and peach. */
    internal fun root(w: String): String {
        val one = if (w.length > 3 && w.endsWith('s') && !w.endsWith("ss")) w.dropLast(1) else w
        return if (one.length > 3 && one.endsWith("ie")) one.dropLast(2) + "y" else if (one.length > 3 && one.endsWith('e')) one.dropLast(1) else one
    }

    /** Higher is better. Null means no match. */
    fun score(query: List<String>, title: Title): Int? {
        if (query.isEmpty()) return null
        val roots = query.map { root(it).let { r -> listOfNotNull(r, SAME[r]) } }
        val all = roots.flatten().toSet()
        var match = 0
        for ((i, q) in query.withIndex()) {
            match += when {
                title.parts.any { p -> roots[i].any { it in p.roots } } -> 600
                title.parts.any { p -> p.words.any { it.startsWith(q) } } -> 200
                else -> return null
            }
        }
        fun covered(p: Title.Part?) = p != null && p.roots.all { it in all }
        val subject = when {
            covered(title.parts.first()) -> 400
            covered(title.parts.getOrNull(1)) -> 380 // "Fish, salmon" for salmon.
            title.parts.first().let { it.roots.first() in all || it.words.first().startsWith(query.first()) } -> 100
            else -> 0
        }
        // Among equal matches, the plainest food is usually the one meant.
        val details = title.parts.sumOf { p -> if (p.plain) 0 else p.words.indices.count { p.roots[it] !in all && p.words[it] !in SMALL } }
        return match / query.size + subject - 14 * details - title.parts.size + title.likely
    }

    fun <T> rank(query: String, foods: List<T>, limit: Int, title: (T) -> Title): List<T> {
        val q = words(query).let { all -> all.filter { it !in SMALL }.ifEmpty { all } }
        return foods.mapNotNull { f -> score(q, title(f))?.let { f to it } }.sortedByDescending { it.second }.take(limit).map { it.first }
    }
}

/**
 * Everyday foods from the US Department of Agriculture, shipped inside the app. tools/usda.py writes the file.
 * One food per line, separated by tabs: id, name, kcal, protein, carbs, fat, fiber, sugar, saturated, sodium,
 * then portions as "label=grams" separated by "|". Amounts are per 100 g.
 */
class FoodLibrary(private val foods: List<Food>) {
    private class Indexed(val food: Food, val title: FoodSearch.Title)

    private val index = foods.map { Indexed(it, FoodSearch.Title(it.name)) }
    val size get() = foods.size

    fun search(query: String, limit: Int = 40): List<Food> = FoodSearch.rank(query, index, limit) { it.title }.map { it.food }

    companion object {
        fun read(input: BufferedReader): FoodLibrary = FoodLibrary(
            input.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.mapNotNull(::parse).toList(),
        )

        private fun parse(line: String): Food? {
            val f = line.split('\t')
            if (f.size < 11) return null
            fun n(i: Int) = f[i].toDoubleOrNull()
            return Food(
                id = "usda:${f[0]}", name = f[1], source = Source.USDA,
                nutrients = Nutrients(n(2) ?: return null, n(3) ?: 0.0, n(4) ?: 0.0, n(5) ?: 0.0, n(6), n(7), n(8), n(9)),
                portions = f[10].split('|').mapNotNull { p ->
                    val at = p.lastIndexOf('=')
                    val grams = p.substring(at + 1).toDoubleOrNull()
                    if (at > 0 && grams != null && grams > 0) Measure(p.substring(0, at), grams) else null
                },
            )
        }
    }
}

package com.ejl191.calories.core

import java.io.BufferedReader
import java.text.Normalizer
import java.util.Locale

/** Matches foods against typed words. Each word must start some word of the food's name or brand. */
object FoodSearch {
    fun words(s: String): List<String> = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "")
        .lowercase(Locale.ROOT).split(BREAKS).filter { it.isNotEmpty() }

    /** Lets "eggs" find "Egg" and "berries" find "Berry". */
    private fun stem(w: String) = when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3)
        w.length > 4 && w.endsWith("oes") -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }

    /** Higher is better. Null means no match. */
    fun score(query: List<String>, name: List<String>): Int? {
        if (query.isEmpty()) return null
        var score = 0
        for (q in query) {
            val s = stem(q)
            var best = 0
            for ((i, w) in name.withIndex()) if (w.startsWith(s)) {
                val whole = stem(w) == s
                best = maxOf(best, (if (whole) 60 else 20) + (if (i == 0) 40 else if (i == 1) 10 else 0))
            }
            if (best == 0) return null
            score += best
        }
        // Among equal matches, the plainest food is usually the one meant.
        return score * 10 / query.size - name.size * 12 + if ("raw" in name) 15 else 0
    }

    fun <T> rank(query: String, foods: List<T>, limit: Int, name: (T) -> List<String>): List<T> {
        val q = words(query)
        return foods.mapNotNull { f -> score(q, name(f))?.let { f to it } }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    private val MARKS = Regex("\\p{M}+")
    private val BREAKS = Regex("[^\\p{L}\\p{N}]+")
}

/**
 * Everyday foods from the US Department of Agriculture, shipped inside the app. tools/usda.py writes the file.
 * One food per line, separated by tabs: id, name, kcal, protein, carbs, fat, fiber, sugar, saturated, sodium,
 * then portions as "label=grams" separated by "|". Amounts are per 100 g.
 */
class FoodLibrary(private val foods: List<Food>) {
    private class Indexed(val food: Food, val words: List<String>)

    private val index = foods.map { Indexed(it, FoodSearch.words(it.name)) }
    val size get() = foods.size

    fun search(query: String, limit: Int = 40): List<Food> = FoodSearch.rank(query, index, limit) { it.words }.map { it.food }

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

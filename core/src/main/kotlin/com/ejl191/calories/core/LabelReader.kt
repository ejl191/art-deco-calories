package com.ejl191.calories.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** A piece of text found in a photo, from the middle of its left edge to the middle of its right edge, in pixels. */
data class Fragment(val text: String, val x1: Double, val y1: Double, val x2: Double, val y2: Double, val height: Double)

/** What the values on a label describe. */
enum class LabelPer { SERVING, HUNDRED_G, HUNDRED_ML }

/** What could be read from a nutrition label. Null means not found. The person checks it before it is saved. */
data class LabelReading(
    val per: LabelPer = LabelPer.SERVING,
    /** Household wording such as "2/3 cup". */
    val servingName: String? = null,
    /** Serving size in g, or in ml when [servingInMl]. */
    val servingSize: Double? = null,
    val servingInMl: Boolean = false,
    val kcal: Double? = null, val protein: Double? = null, val carbs: Double? = null, val fat: Double? = null,
    val fiber: Double? = null, val sugar: Double? = null, val saturated: Double? = null,
    /** Milligrams. */
    val sodium: Double? = null,
) {
    /** Nothing useful was found, so this was probably not a label. */
    val empty get() = listOfNotNull(kcal, protein, carbs, fat).size < 2

    /** The main values are all there, but the macros do not account for the calories. A digit was probably misread. */
    val doubtful: Boolean get() {
        val stated = kcal ?: return false
        val sum = Nutrients(0.0, protein ?: return false, carbs ?: return false, fat ?: return false).fromMacros
        // Fiber, alcohol, sweeteners and rounding all cause honest gaps.
        return abs(sum - stated) > max(35.0, stated * 0.25)
    }
}

/**
 * Finds nutrition facts in recognized text. Handles US and Canadian panels, where one amount follows each name, and
 * European, British and Australian tables, which put "per 100 g" and "per serving" side by side.
 */
object LabelReader {
    fun read(fragments: List<Fragment>): LabelReading = parse(rows(fragments))

    /** Straightens a tilted photo and joins fragments that sit side by side into lines, top to bottom. */
    internal fun rows(fragments: List<Fragment>): List<String> {
        val pieces = fragments.filter { it.text.isNotBlank() }
        if (pieces.isEmpty()) return emptyList()
        // Long pieces measure the tilt best.
        val tilt = pieces.sortedByDescending { hypot(it.x2 - it.x1, it.y2 - it.y1) }.take(max(3, pieces.size / 3))
            .map { atan2(it.y2 - it.y1, it.x2 - it.x1) }.sorted().let { it[it.size / 2] }

        class Placed(val text: String, val x: Double, val y: Double, val height: Double)
        val level = pieces.map {
            Placed(it.text.trim(), it.x1 * cos(tilt) + it.y1 * sin(tilt), (-(it.x1 + it.x2) * sin(tilt) + (it.y1 + it.y2) * cos(tilt)) / 2, it.height)
        }.sortedBy { it.y }

        val rows = mutableListOf<MutableList<Placed>>()
        for (p in level) {
            val row = rows.lastOrNull()?.takeIf { r -> p.y - r.map { it.y }.average() < 0.27 * (p.height + r.map { it.height }.average()) }
            if (row != null) row += p else rows += mutableListOf(p)
        }
        return rows.map { r -> r.sortedBy { it.x }.joinToString(" ") { it.text } }
    }

    private class Kind(val name: String, pattern: String) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }

    // Order matters only for overlaps: each name claims its text up to the next name.
    private val SATURATED = Kind("saturated", "saturate[sd]?(?:\\s*fat)?|sat\\.?\\s*fat|satur[ée]s|gesättigte\\w*(?:\\s*fetts\\w+)?|saturad[ao]s|acidi grassi saturi")
    private val SUGAR = Kind("sugar", "(?:total\\s+)?sugars?\\b|sucres|zucker|az[úu]cares(?:\\s*totales)?|zuccheri")
    private val FIBER = Kind("fiber", "(?:dietary\\s+)?fib(?:er|re)s?\\b|ballaststoffe|fibras?(?:\\s*diet[ée]tica)?")
    private val CARBS = Kind("carbs", "(?:total\\s+)?carb(?:ohydrates?|s|\\.)?(?=\\W|\\d|$)|glucides|kohlenhydrate|carbohidratos(?:\\s*totales)?|hidratos de carbono|carboidrati")
    private val PROTEIN = Kind("protein", "proteins?\\b|prot[ée]ines?|eiwei[ßs]+|prote[íi]nas?")
    private val SODIUM = Kind("sodium", "sodium|natrium|sodio")
    private val SALT = Kind("salt", "\\bsalt\\b|\\bsel\\b|\\bsalz\\b|\\bsale?\\b")
    private val FAT = Kind("fat", "(?:total\\s+)?\\bfat\\b|lipides|mati[èe]res grasses|\\bfett\\b|grasas?(?:\\s*totales)?|\\bgrassi\\b")
    /** Names whose numbers belong to nothing we keep. */
    private val OTHER = Kind(
        "other",
        "(?:calories|energy)\\s+from\\s+fat|trans(?:\\s*fat)?|(?:poly|mono)\\s*-?\\s*unsaturat\\w*(?:\\s*fat)?|added\\s+sugars?|incl(?:udes|\\.)?|polyols?|sugar\\s+alcohols?|starch|cholest\\w+|colesterol|vitamin\\w*|calcium|iron|potas\\w+|magnesium|caffeine|omega",
    )
    private val KINDS = listOf(OTHER, SATURATED, SUGAR, FIBER, CARBS, PROTEIN, SODIUM, SALT, FAT)

    private val AMOUNT = Regex("""([<≤]\s*)?(\d[\d.,]*|\b[OoQ](?=\s?m?g\b))\s*(mg|g|%|kcal|kj|cal|ml|m)?(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    /** A unit printed beside the name, as in "Fat (g) 9.2", which then holds for the numbers after it. */
    private val NAMED_UNIT = Regex("""^\s*[(,]\s*(m?g)\b\)?""", RegexOption.IGNORE_CASE)
    private val NAMED_KCAL = Regex("""\bkcal\b[):\s]*(\d.*)""", RegexOption.IGNORE_CASE)
    private val NAMED_BOTH = Regex("""\bkj\s*/\s*kcal\b[):\s]*(\d.*)""", RegexOption.IGNORE_CASE)
    private val KCAL = Regex("""(\d[\d.,]*)\s*(?:kcal|cal\b)""", RegexOption.IGNORE_CASE)
    private val KJ = Regex("""(\d[\d.,]*)\s*kj""", RegexOption.IGNORE_CASE)
    private val CALORIES = Regex("""\bcalor[iíl1]e?[sa]?s?\b(?!\s*(?:from|de grasa))\D{0,14}?(\d[\d.,]*+)(?![ \t]*%)""", RegexOption.IGNORE_CASE)
    private val PER_100 = Regex("""(?:per|pour|je|pro|por|/)?\s*\b[1lI][0Oo]{2}\s*(g|ml)\b""", RegexOption.IGNORE_CASE)
    private val PER_SERVING = Regex("""\b(?:per|par|pro|je|por)\s+(?:serv\w*|portion|bar|pack\w*|pot|slice|biscuit|can|bottle|porci[óo]n|\d)|\bserving\b(?!\s*size)|\bportion\b""", RegexOption.IGNORE_CASE)
    private val SIZE = Regex("""(\d+(?:[.,]\d+)?)\s*(g|ml)\b""", RegexOption.IGNORE_CASE)
    private const val SIZE_WORDS = """serv(?:ing|\.)?\s*size|portion\s*size|tama[ñn]o\s*(?:de\s*la\s*|por\s*)?(?:porci[óo]n|raci[óo]n)"""
    private val SIZE_LINE = Regex(SIZE_WORDS, RegexOption.IGNORE_CASE)
    private val SERVING_LINE = Regex(SIZE_WORDS + """|\bper\s+(?=[\d(])|\bpour\s+(?=\d)|serving\s*[:(=]""", RegexOption.IGNORE_CASE)

    internal fun parse(rows: List<String>): LabelReading {
        val text = rows.joinToString("\n")

        // Which column to trust: per 100 g is exact and never rounded to a small serving.
        val header = rows.firstNotNullOfOrNull { row ->
            if (SIZE_LINE.containsMatchIn(row)) return@firstNotNullOfOrNull null // "Serving size 1 cup (100 g)" is no table.
            val hundred = PER_100.find(row) ?: return@firstNotNullOfOrNull null
            hundred to PER_SERVING.find(row)?.takeIf { it.range.first !in hundred.range }
        }
        val hundred = header?.first
        val column = if (hundred != null && header.second != null && header.second!!.range.first < hundred.range.first) 1 else 0
        val per = when (hundred?.groupValues?.get(1)?.lowercase()) {
            "g" -> LabelPer.HUNDRED_G
            "ml" -> LabelPer.HUNDRED_ML
            else -> LabelPer.SERVING
        }

        val found = mutableMapOf<String, Double>()
        for (row in rows) {
            val names = KINDS.flatMap { k -> k.regex.findAll(row).map { it.range to k } }
                .sortedWith(compareBy({ it.first.first }, { -it.first.last }))
                .fold(mutableListOf<Pair<IntRange, Kind>>()) { kept, n -> if (kept.isEmpty() || n.first.first > kept.last().first.last) kept += n; kept }
            names.forEachIndexed { i, (range, kind) ->
                if (kind == OTHER || kind.name in found) return@forEachIndexed
                val stretch = row.substring(range.last + 1, names.getOrNull(i + 1)?.first?.first ?: row.length)
                amounts(stretch, inGrams = kind != SODIUM).getOrNull(column)?.let { found[kind.name] = it }
            }
        }

        val serving = serving(rows, per)
        return LabelReading(
            per = per, servingName = serving?.first, servingSize = serving?.second, servingInMl = serving?.third ?: (per == LabelPer.HUNDRED_ML),
            kcal = energy(text, column),
            protein = found[PROTEIN.name]?.asGrams(), carbs = found[CARBS.name]?.asGrams(), fat = found[FAT.name]?.asGrams(),
            fiber = found[FIBER.name]?.asGrams(), sugar = found[SUGAR.name]?.asGrams(), saturated = found[SATURATED.name]?.asGrams(),
            sodium = (found[SODIUM.name] ?: found[SALT.name]?.div(2.5)),
        )
    }

    /** Amounts are kept in mg while reading, so that "160 mg" and "0.16 g" agree. */
    private fun Double.asGrams() = this / 1000

    /** Amounts in mg, in reading order, leaving out percentages of daily values. */
    private fun amounts(s: String, inGrams: Boolean): List<Double> {
        val unit = NAMED_UNIT.find(s)
        return AMOUNT.findAll(s, unit?.range?.last?.plus(1) ?: 0).mapNotNull { m ->
            val digits = m.groupValues[2]
            when (m.groupValues[3].lowercase().ifEmpty { unit?.groupValues?.get(1)?.lowercase() }) {
                "mg", "m" -> number(digits) // The thin "g" is easily lost: "160m".
                "g" -> number(digits)?.times(1000)
                null -> when {
                    // A lone "g" is often read as 9: "Protein 39" is 3 g.
                    digits.count(Char::isDigit) >= 2 && digits.endsWith('9') -> number(digits.dropLast(1))?.times(1000)
                    // Or not read at all: "Protein 3". Sodium is in mg, so its bare numbers say too little.
                    inGrams -> number(digits)?.times(1000)
                    else -> null
                }
                else -> null
            }
        }.toList()
    }

    private fun energy(text: String, column: Int): Double? {
        fun List<Double>.pick() = getOrNull(column) ?: singleOrNull()
        // The first line with energy holds every column. Later mentions are footnotes about daily intake.
        fun first(r: Regex) = text.lines().firstNotNullOfOrNull { line ->
            r.findAll(line).mapNotNull { number(it.groupValues[1]) }.toList().takeIf { it.isNotEmpty() }
        }
        fun named(name: Regex, value: Regex) = text.lines().firstNotNullOfOrNull { line ->
            name.find(line)?.let { m -> value.findAll(m.groupValues[1]).mapNotNull { number(it.groupValues[1]) }.toList() }?.takeIf { it.isNotEmpty() }
        }
        return first(KCAL)?.takeIf { KJ.containsMatchIn(text) || !CALORIES.containsMatchIn(text) }?.pick()
            ?: CALORIES.find(text)?.let { number(it.groupValues[1]) }
            // "Energy (kJ/kcal) 1046/250 314/75", then "Energy (kcal) 250 75".
            ?: named(NAMED_BOTH, Regex("""/\s*(\d[\d.,]*)"""))?.pick()
            ?: named(NAMED_KCAL, Regex("""(\d[\d.,]*)"""))?.pick()
            ?: first(KJ)?.pick()?.div(KJ_PER_KCAL)
    }

    /** Wording, size and whether that size is in ml. */
    private fun serving(rows: List<String>, per: LabelPer): Triple<String?, Double, Boolean>? {
        for ((i, row) in rows.withIndex()) {
            val start = SERVING_LINE.find(row) ?: continue
            // The size can wrap onto the next line.
            for (rest in listOf(row.substring(start.range.last + 1), rows.getOrNull(i + 1).orEmpty())) {
                val sizes = SIZE.findAll(rest).filter { per == LabelPer.SERVING || number(it.groupValues[1]) != 100.0 }.toList()
                val size = sizes.firstOrNull() ?: continue
                val grams = number(size.groupValues[1])?.takeIf { it > 0 } ?: continue
                val name = rest.substring(0, size.range.first).trim(' ', ':', '(', '=', '-', '.', ',').takeIf { it.isNotEmpty() && it.length <= 30 && it.any(Char::isLetter) && !PER_100.containsMatchIn(it) }
                return Triple(name, grams, size.groupValues[2].equals("ml", true))
            }
        }
        return null
    }

    /** Reads "1,046" as a thousand and "9,2" as nine point two. */
    internal fun number(s: String): Double? {
        if (s.length == 1 && s[0] in "OoQ") return 0.0
        val t = s.trim('.', ',')
        val thousands = Regex("""[1-9]\d{0,2}([.,]\d{3})+""").matches(t) && t.contains(',')
        return (if (thousands) t.replace(",", "") else t.replace(',', '.')).toDoubleOrNull()
    }
}

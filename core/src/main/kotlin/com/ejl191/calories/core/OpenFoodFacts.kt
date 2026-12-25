package com.ejl191.calories.core

import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Packaged foods entered by volunteers. Values can be wrong or missing, so records without energy are left out. */
class OpenFoodFacts(
    private val http: Http,
    private val base: HttpUrl = "https://world.openfoodfacts.org/".toHttpUrl(),
    /** Searching by name is a service of its own. The main site keeps its older search for signed-in people. */
    private val finder: HttpUrl = "https://search.openfoodfacts.org/".toHttpUrl(),
) {

    /** Null when nobody has added this product, or its record has no calories. */
    suspend fun product(barcode: String): Food? {
        val url = base.newBuilder().addPathSegments("api/v2/product").addPathSegment(barcode).addQueryParameter("fields", FIELDS).build()
        val answer = try {
            http.json(url)
        } catch (e: HttpException) {
            if (e.code == 404) return null else throw e
        }
        return food(answer["product"], barcode)
    }

    /**
     * Only for when the person asks. The service is not meant for searching on every keystroke.
     * @param language Two letters, such as "fr". Names in English are searched as well.
     */
    suspend fun search(words: String, language: String = "en"): List<Food> {
        // Punctuation and capital AND, OR and NOT are commands there.
        val plain = words.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (plain.isEmpty()) return emptyList()
        val url = finder.newBuilder().addPathSegment("search")
            .addQueryParameter("q", plain).addQueryParameter("langs", listOf(language, "en").distinct().joinToString(","))
            .addQueryParameter("page_size", "40").addQueryParameter("fields", FIELDS).build()
        return http.json(url)["hits"].list().mapNotNull { food(it, null) }.distinctBy { it.id }
    }

    private fun food(p: JsonElement?, asked: String?): Food? {
        val code = p["code"].text()?.takeIf { it.isNotBlank() } ?: asked ?: return null
        val name = p["product_name"].text()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val n = p["nutriments"]
        // Some countries sell by volume. Then "100g" fields hold values per 100 ml.
        val volume = p["serving_quantity_unit"].text().equals("ml", true) || p["product_quantity_unit"].text().equals("ml", true) ||
            p["nutrition_data_per"].text() == "100ml"
        val serving = p["serving_quantity"].text()?.toDoubleOrNull()?.takeIf { it > 0 }
        fun read(suffix: String): Nutrients? {
            fun v(key: String) = n["$key$suffix"].let { it.num() ?: it.text()?.toDoubleOrNull() }?.takeIf { it >= 0 }
            val kcal = v("energy-kcal") ?: v("energy-kj")?.div(KJ_PER_KCAL) ?: v("energy")?.div(KJ_PER_KCAL) ?: return null
            return Nutrients(
                kcal, v("proteins") ?: 0.0, v("carbohydrates") ?: 0.0, v("fat") ?: 0.0,
                v("fiber"), v("sugars"), v("saturated-fat"), (v("sodium") ?: v("salt")?.div(2.5))?.times(1000),
            )
        }
        val hundred = read("_100g")
        val basis = if (hundred == null) Basis.SERVING else if (volume) Basis.VOLUME else Basis.MASS
        val nutrients = hundred ?: read("_serving") ?: return null
        // Nothing holds more than 900 kcal in 100 g, the energy of pure fat. Such a record is a typing mistake.
        if (hundred != null && hundred.kcal > 905) return null
        val label = portion(p["serving_size"].text().orEmpty())
        return Food(
            id = "off:$code", name = name.take(120), brand = brand(p["brands"]), basis = basis,
            per = if (basis == Basis.SERVING) 1.0 else 100.0, nutrients = nutrients,
            portions = when {
                basis == Basis.SERVING -> listOf(Measure(label, 1.0))
                serving != null -> listOf(Measure(label, serving))
                else -> emptyList()
            },
            barcode = code, source = Source.OPEN_FOOD_FACTS,
        )
    }

    /** The first brand. Products list them in one text, and search as names marked by language: "xx:Chobani". */
    private fun brand(e: JsonElement?) = (e.text() ?: e.list().firstOrNull().text()).orEmpty().substringBefore(',').replace(LANGUAGE, "").trim()

    companion object {
        /** Names one portion from the label's wording: "1 bar (68 g)" is "bar (68 g)", and "2 bars (42 g)" is "serving (2 bars, 42 g)". */
        internal fun portion(described: String): String {
            val s = described.trim().replace(Regex("""\.0+(?!\d)"""), "")
            if (s.isEmpty() || s.length > 40) return Food.SERVING
            if (s.matches(Regex("""1 \p{L}{3}.*"""))) return s.substring(2)
            return "${Food.SERVING} (${s.replace(Regex("""\s*\("""), ", ").replace(")", "")})"
        }

        private val LANGUAGE = Regex("^[a-z]{2}:")
        private const val FIELDS =
            "code,product_name,brands,nutriments,serving_size,serving_quantity,serving_quantity_unit,product_quantity_unit,nutrition_data_per"

        /** Small packages carry an 8-digit UPC-E code. This is the 12-digit code it stands for, which databases use. */
        fun expand(upcE: String): String {
            if (upcE.length != 8 || upcE.any { !it.isDigit() }) return upcE
            val d = upcE.substring(1, 7)
            val body = when (val last = d[5]) {
                '0', '1', '2' -> d.substring(0, 2) + last + "0000" + d.substring(2, 5)
                '3' -> d.substring(0, 3) + "00000" + d.substring(3, 5)
                '4' -> d.substring(0, 4) + "00000" + d[4]
                else -> d.substring(0, 5) + "0000" + last
            }
            return upcE[0] + body + upcE[7]
        }

        /** The same product can be scanned with 12 digits (UPC) or 13 (EAN, with a leading zero). */
        fun sameBarcode(a: String?, b: String?) = a != null && b != null && a.trimStart('0') == b.trimStart('0')
    }
}

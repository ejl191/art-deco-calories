package com.ejl191.calories.core

import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Packaged foods entered by volunteers. Values can be wrong or missing, so records without energy are left out. */
class OpenFoodFacts(private val http: Http, private val base: HttpUrl = "https://world.openfoodfacts.org/".toHttpUrl()) {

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

    /** The service allows ten of these a minute and asks apps not to search on every keystroke. */
    suspend fun search(words: String): List<Food> {
        val url = base.newBuilder().addPathSegments("cgi/search.pl")
            .addQueryParameter("search_terms", words).addQueryParameter("search_simple", "1").addQueryParameter("action", "process")
            .addQueryParameter("json", "1").addQueryParameter("page_size", "30").addQueryParameter("fields", FIELDS).build()
        return http.json(url)["products"].list().mapNotNull { food(it, null) }.distinctBy { it.id }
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
        val described = p["serving_size"].text()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 40 }
        val label = if (described != null) "${Food.SERVING} ($described)" else Food.SERVING
        return Food(
            id = "off:$code", name = name.take(120), brand = p["brands"].text()?.substringBefore(',')?.trim().orEmpty(), basis = basis,
            per = if (basis == Basis.SERVING) 1.0 else 100.0, nutrients = nutrients,
            portions = when {
                basis == Basis.SERVING -> listOf(Measure(label, 1.0))
                serving != null -> listOf(Measure(label, serving))
                else -> emptyList()
            },
            barcode = code, source = Source.OPEN_FOOD_FACTS,
        )
    }

    companion object {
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

package com.ejl191.calories.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Calls the real Open Food Facts, only when LIVE is set. */
class LiveTest {
    private val off = OpenFoodFacts(Http())

    @Before fun onlyWhenAsked() = assumeTrue(System.getenv("LIVE") != null)

    @Test fun `barcode lookup`() = runBlocking {
        val f = off.product("737628064502")!!
        println("LIVE ${f.name}, ${f.brand}, ${f.nutrients}, ${f.portions}")
        assertTrue(f.nutrients.kcal in 300.0..450.0)
    }

    @Test fun `search by name`() = runBlocking {
        for (query in listOf("greek yogurt", "coca cola", "clif bar")) {
            val found = off.search(query)
            println("LIVE $query: ${found.size}")
            found.take(8).forEach { println("LIVE   ${it.name} | ${it.brand} | ${it.nutrients.kcal} kcal per ${it.per} ${it.basis} | ${it.portions}") }
            assertTrue("$query: ${found.size} found", found.size >= 10)
            val words = FoodSearch.words(query)
            assertTrue(found.first().name, words.any { it in FoodSearch.words("${found.first().name} ${found.first().brand}") })
        }
    }
}

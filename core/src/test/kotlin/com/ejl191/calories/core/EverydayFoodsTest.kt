package com.ejl191.calories.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Checks the list that ships in the app, which tools/usda.py writes. */
class EverydayFoodsTest {
    private val file = File("../app/src/main/assets/usda.tsv")
    private val library = file.bufferedReader().use(FoodLibrary::read)

    @Test fun `every line is a usable food`() {
        val lines = file.readLines().filterNot { it.startsWith("#") }
        assertTrue("${lines.size} foods", lines.size > 10_000)
        assertEquals(lines.size, library.size)
        for (line in lines) {
            val f = line.split('\t')
            val n = f.subList(2, 6).map { it.toDouble() }
            assertTrue(line, f.size == 11 && n.all { it >= 0 } && n[0] <= 905 && n[1] + n[2] + n[3] < 102)
            assertFalse(line, "NFS\t" in line || "NS as to" in line)
        }
        assertEquals(lines.size, lines.map { it.substringBefore('\t') }.toSet().size)
    }

    /** The first result for what people type most, and what one usual portion of it holds. */
    @Test fun `common words find the usual food first`() {
        val expected = """
            egg = Egg, whole, cooked, typical = 88
            eggs = Egg, whole, cooked, typical = 88
            chicken breast = Chicken breast, typical, skin not eaten = 173
            baked chicken breast = Chicken breast, baked, broiled, or roasted, skin not eaten, from raw = 193
            rice = Rice, cooked, typical = 152
            white rice = Rice, white, cooked, no added fat = 152
            banana = Banana, raw = 122
            apples = Apple, raw = 122
            coffee = Coffee, typical = 4
            whole milk = Milk, whole = 149
            bread = Bread, typical = 75
            peanut butter = Peanut butter = 191
            olive oil = Olive oil = 126
            greek yogurt = Yogurt, Greek, typical = 137
            tomato = Tomatoes, raw = 18
            salmon = Fish, salmon, typical = 384
            cheddar = Cheese, Cheddar = 86
            french fries = Potato, french fries, typical = 248
            cheese pizza = Pizza, cheese, from restaurant or fast food, typical = 633
            beer = Beer = 155
            chocolate chip cookies = Cookie, chocolate chip = 295
            donut = Doughnut, typical = 320
            prawns = Shrimp, typical = 124
        """.trimIndent().lines().map { it.split(" = ") }
        val units = Units(UnitChoice())
        val found = expected.map { (query, _, _) ->
            library.search(query).first().let { listOf(query, it.name, Math.round(it.nutrients(it.usual(units)).kcal).toString()) }
        }
        assertEquals(expected.joinToString("\n"), found.joinToString("\n"))
    }

    @Test fun `brands, local names and small words are understood`() {
        fun names(q: String) = library.search(q).map { it.name }
        assertEquals(names("mcdonalds fries"), names("McDonald's fries"))
        assertTrue(names("bell pepper").first(), names("bell pepper").first().startsWith("Pepper"))
        assertTrue(names("taco bell").first(), names("taco bell").first().startsWith("TACO BELL"))
        assertTrue(names("mac and cheese").first().startsWith("Macaroni"))
        assertEquals(names("ground beef").first(), names("minced beef").first())
        assertTrue(names("zzz").isEmpty())
    }
}

package com.ejl191.calories.core

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class FoodsTest {
    private val server = MockWebServer()
    private val off by lazy { server.start(); OpenFoodFacts(Http(retryDelays = listOf(1)), server.url("/"), server.url("/")) }

    @After fun stop() = server.shutdown()

    private val sample = """
        # id name kcal protein carbs fat fiber sugar saturated sodium portions
        1	Apple pie	237	1.9	34	11	1.6	15.7	3.8	266	piece=125
        2	Apple, raw	52	0.26	13.8	0.17	2.4	10.4		1	medium=182|cup, sliced=109
        3	Pineapple, raw	50	0.54	13.1	0.12	1.4	9.85		1	cup, chunks=165
        4	Egg, whole, raw	143	12.6	0.72	9.51	0	0.37	3.13	142	large=50
        5	Crème brûlée	300	5	25	20					
        broken line
    """.trimIndent()
    private val library = FoodLibrary.read(sample.reader().buffered())

    @Test fun `library reads foods, portions and gaps`() {
        assertEquals(5, library.size)
        val apple = library.search("apple raw").first()
        assertEquals("usda:2", apple.id)
        assertEquals(listOf(Measure("medium", 182.0), Measure("cup, sliced", 109.0)), apple.portions)
        assertNull(apple.nutrients.saturated)
        assertEquals(94.64, apple.nutrients(Serving(1.0, apple.portions[0])).kcal, 0.01)
    }

    @Test fun `search handles plurals, accents, word order and partial words`() {
        fun first(q: String) = library.search(q).firstOrNull()?.name
        assertEquals("Apple, raw", first("raw apples"))
        assertEquals("Egg, whole, raw", first("eggs"))
        assertEquals("Crème brûlée", first("creme brul"))
        assertEquals("Apple, raw", first("apple"))
        assertEquals(listOf("Pineapple, raw"), library.search("pineap").map { it.name })
        for ((one, many) in listOf("egg" to "eggs", "berry" to "berries", "cookie" to "cookies", "fry" to "fries", "peach" to "peaches", "tomato" to "tomatoes", "sandwich" to "sandwiches", "cheese" to "cheeses"))
            assertEquals(FoodSearch.root(one), FoodSearch.root(many))
        assertNull(first("apple zebra"))
        assertNull(first(" "))
    }

    @Test fun `measures put portions first and offer every unit`() {
        val units = Units(UnitPreset.US.choice)
        val apple = library.search("apple raw").first()
        assertEquals(listOf("medium", "cup, sliced", "g", "kg", "oz", "lb"), apple.measures(units).map { it.label })
        assertEquals(Serving(1.0, apple.portions[0]), apple.usual(units))
        assertEquals(100.0, library.search("creme").first().usual(units).size, 0.0)
        val piece = Food("own:1", "Cookie", basis = Basis.SERVING, per = 1.0, nutrients = Nutrients(80.0))
        assertEquals(listOf("serving"), piece.measures(units).map { it.label })
        assertEquals(160.0, piece.nutrients(Serving(2.0, piece.measures(units)[0])).kcal, 0.0)
    }

    @Test fun `barcode lookup reads a product`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"code":"0737628064502","status":1,"product":{"code":"0737628064502","product_name":"Rice Noodles",
            "brands":"Thai Kitchen, Simply Asia","serving_size":"0.333 PACKAGE (52 g)","serving_quantity":"52","serving_quantity_unit":"g",
            "nutriments":{"energy-kcal_100g":385,"energy_100g":1611,"proteins_100g":9.62,"carbohydrates_100g":71.15,"fat_100g":7.69,"saturated-fat_100g":1.92,"sugars_100g":"13.46","sodium_100g":0.288}}}"""))
        val f = off.product("737628064502")!!
        assertEquals("/api/v2/product/737628064502", server.takeRequest().requestUrl!!.encodedPath)
        assertEquals("Thai Kitchen", f.brand)
        assertEquals(Nutrients(385.0, 9.62, 71.15, 7.69, null, 13.46, 1.92, 288.0), f.nutrients)
        assertEquals(200.2, f.nutrients(f.usual(Units(UnitChoice()))).kcal, 0.01)
        assertTrue(OpenFoodFacts.sameBarcode(f.barcode, "737628064502"))
    }

    @Test fun `short barcodes expand to full ones with a valid check digit`() {
        assertEquals("042100005264", OpenFoodFacts.expand("04252614"))
        assertEquals(listOf("012000003455", "012300000455", "012340000055", "012345000058"), listOf("01234505", "01234535", "01234545", "01234558").map(OpenFoodFacts::expand))
        assertEquals("737628064502", OpenFoodFacts.expand("737628064502"))
        fun valid(c: String) = c.mapIndexed { i, d -> d.digitToInt() * if (i % 2 == 0) 3 else 1 }.sum() % 10 == 0
        assertTrue(valid("042100005264"))
    }

    @Test fun `unknown products and records without calories are not found`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"status":0}"""))
        assertNull(off.product("1"))
        server.enqueue(MockResponse().setBody("""{"status":1,"product":{"code":"2","product_name":"Mystery","nutriments":{}}}"""))
        assertNull(off.product("2"))
    }

    @Test fun `search keeps usable records and reads drinks by volume`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"hits":[
            {"code":"5","product_name":"Cola","brands":["xx:Fizz","xx:Other"],"serving_quantity":330,"serving_quantity_unit":"ml","nutriments":{"energy_100g":180,"carbohydrates_100g":10.6,"salt_100g":0.05}},
            {"code":"6","product_name":"","nutriments":{"energy-kcal_100g":10}},
            {"code":"7","product_name":"Impossible","nutriments":{"energy-kcal_100g":4000}},
            {"code":"8","product_name":"Bar","serving_size":"1 bar","nutriments":{"energy-kcal_serving":190,"proteins_serving":10}}]}"""))
        val found = off.search("Crème-cola AND \"lime:", "fr")
        val asked = server.takeRequest().requestUrl!!
        assertEquals("/search" to "crème cola and lime", asked.encodedPath to asked.queryParameter("q"))
        assertEquals("fr,en", asked.queryParameter("langs"))
        assertEquals("Fizz", found[0].brand)
        assertEquals(listOf("Cola", "Bar"), found.map { it.name })
        assertEquals(Basis.VOLUME, found[0].basis)
        assertEquals(43.02, found[0].nutrients.kcal, 0.01)
        assertEquals(20.0, found[0].nutrients.sodium!!, 0.001)
        assertEquals(Basis.SERVING to "bar", found[1].basis to found[1].portions.single().label)
    }

    @Test fun `portions are named from the label's wording`() {
        val names = mapOf(
            "1 serving (160 g)" to "serving (160 g)", "1 bar (68 g)" to "bar (68 g)", "0.25 pot (125 g)" to "serving (0.25 pot, 125 g)",
            "2 cookies (30 g)" to "serving (2 cookies, 30 g)", "500.0g" to "serving (500g)", "1 g" to "serving (1 g)", "" to "serving",
        )
        assertEquals(names, names.mapValues { OpenFoodFacts.portion(it.key) })
    }

    @Test(expected = IOException::class) fun `an error page is not mistaken for data`(): Unit = runBlocking {
        server.enqueue(MockResponse().setBody("<html>Down</html>"))
        off.search("x")
    }
}

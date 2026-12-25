package com.ejl191.calories.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class LabelReaderTest {
    private fun read(s: String) = LabelReader.parse(s.trimIndent().lines())

    @Test fun `US panel`() {
        val r = read("""
            Nutrition Facts
            8 servings per container
            Serving size 2/3 cup (55g)
            Amount per serving
            Calories 230
            % Daily Value*
            Total Fat 8g 10%
            Saturated Fat 1g 5%
            Trans Fat 0g
            Cholesterol 0mg 0%
            Sodium 160mg 7%
            Total Carbohydrate 37g 13%
            Dietary Fiber 4g 14%
            Total Sugars 12g
            Includes 10g Added Sugars 20%
            Protein 3g
            Vitamin D 2mcg 10%
            * The % Daily Value tells you how much a nutrient in a serving of food contributes to a daily diet. 2,000 calories a day is used for general nutrition advice.
        """)
        assertEquals(LabelReading(LabelPer.SERVING, "2/3 cup", 55.0, false, 230.0, 3.0, 37.0, 8.0, 4.0, 12.0, 1.0, 160.0), r)
        assertFalse(r.doubtful)
    }

    @Test fun `older US panel with calories from fat, on fewer lines`() {
        val r = read("""
            Nutrition Facts Serving Size 1 cup (228g) Servings Per Container 2
            Calories 250 Calories from Fat 110
            Total Fat 12g 18% Total Carb. 31g 10%
            Sat. Fat 3g 15% Fiber 0g 0%
            Trans Fat 3g Sugars 5g
            Cholest. 30mg 10% Protein 5g
            Sodium 470mg 20%
        """)
        assertEquals(LabelReading(LabelPer.SERVING, "1 cup", 228.0, false, 250.0, 5.0, 31.0, 12.0, 0.0, 5.0, 3.0, 470.0), r)
    }

    @Test fun `British table prefers the 100 g column`() {
        val r = read("""
            Typical values Per 100g Per 30g serving
            Energy 1046kJ/250kcal 314kJ/75kcal
            Fat 9.2g 2.8g
            of which saturates 3.1g 0.9g
            Carbohydrate 32.0g 9.6g
            of which sugars 4.5g 1.4g
            Fibre 2.1g 0.6g
            Protein 8.8g 2.6g
            Salt 0.50g 0.15g
            Reference intake of an average adult (8400kJ/2000kcal)
        """)
        assertEquals(LabelReading(LabelPer.HUNDRED_G, null, 30.0, false, 250.0, 8.8, 32.0, 9.2, 2.1, 4.5, 3.1, 200.0), r)
    }

    @Test fun `Australian table has the 100 g column second, in kilojoules`() {
        val r = read("""
            NUTRITION INFORMATION
            Servings per package: 3
            Serving size: 150g
            Quantity per serving Quantity per 100g
            Energy 608kJ 405kJ
            Protein 4.2g 2.8g
            Fat, total 7.4g 4.9g
            - saturated 4.5g 3.0g
            Carbohydrate 18.6g 12.4g
            - sugars 18.6g 12.4g
            Sodium 90mg 60mg
        """)
        assertEquals(LabelPer.HUNDRED_G, r.per)
        assertEquals(405 / KJ_PER_KCAL, r.kcal!!, 0.001)
        assertEquals(listOf(2.8, 12.4, 4.9, 12.4, 3.0, 60.0), listOf(r.protein, r.carbs, r.fat, r.sugar, r.saturated, r.sodium))
        assertEquals(150.0, r.servingSize!!, 0.0)
    }

    @Test fun `continental label with decimal commas and several languages`() {
        val r = read("""
            Nährwerte / Valeurs nutritionnelles pro 100 ml
            Energie / Énergie 1.046 kJ / 250 kcal
            Fett / Matières grasses 9,2 g
            davon gesättigte Fettsäuren / dont acides gras saturés 3,1 g
            Kohlenhydrate / Glucides 32 g
            davon Zucker / dont sucres 4,5 g
            Eiweiß / Protéines 8,8 g
            Salz / Sel 0,5 g
        """)
        assertEquals(LabelReading(LabelPer.HUNDRED_ML, null, null, true, 250.0, 8.8, 32.0, 9.2, null, 4.5, 3.1, 200.0), r)
    }

    @Test fun `Canadian bilingual panel`() {
        val r = read("""
            Nutrition Facts / Valeur nutritive
            Per 1 cup (250 mL) / pour 1 tasse (250 mL)
            Calories 110
            Fat / Lipides 0 g 0 %
            Saturated / saturés 0 g
            Carbohydrate / Glucides 26 g
            Fibre / Fibres 0 g 0 %
            Sugars / Sucres 22 g 22 %
            Protein / Protéines 2 g
            Sodium 5 mg 0 %
        """)
        assertEquals(LabelReading(LabelPer.SERVING, "1 cup", 250.0, true, 110.0, 2.0, 26.0, 0.0, 0.0, 22.0, 0.0, 5.0), r)
    }

    @Test fun `misread letters are repaired`() {
        val r = read("""
            Serving size 1 bar (40g)
            Calories 150
            Total Fat 69 8%
            Saturated Fat Og 0%
            Total Carbohydrate 21g
            Protein 39
        """)
        assertEquals(listOf(6.0, 0.0, 21.0, 3.0), listOf(r.fat, r.saturated, r.carbs, r.protein))
        assertFalse(r.doubtful)
    }

    @Test fun `a serving that happens to be 100 g is still a serving`() {
        val r = read("Serving size 1 potato (100g)\nCalories 77\nTotal Fat 0g\nTotal Carbohydrate 17g\nProtein 2g")
        assertEquals(LabelPer.SERVING to 100.0, r.per to r.servingSize)
    }

    @Test fun `values that cannot be right are flagged, and other text is not a label`() {
        assertTrue(read("Calories 230\nTotal Fat 80g\nTotal Carbohydrate 37g\nProtein 3g").doubtful)
        assertTrue(read("Ingredients: oats, sugar, salt\nBest before 2027").empty)
        assertTrue(LabelReader.read(emptyList()).empty)
    }

    @Test fun `columns and names found separately are joined, even when the photo is tilted`() {
        val rows = listOf("Serving size" to "1 bar (40g)", "Calories" to "150", "Total Fat" to "6g", "Total Carbohydrate" to "21g", "Protein" to "3g")
        for (degrees in listOf(-12.0, 0.0, 8.0)) {
            val a = Math.toRadians(degrees)
            fun piece(s: String, x: Double, y: Double): Fragment {
                val end = x + s.length * 18
                return Fragment(s, x * cos(a) - y * sin(a), x * sin(a) + y * cos(a), end * cos(a) - y * sin(a), end * sin(a) + y * cos(a), 34.0)
            }
            val pieces = rows.flatMapIndexed { i, (name, value) -> listOf(piece(name, 40.0, 100.0 + i * 50), piece(value, 700.0, 103.0 + i * 50)) }
            val r = LabelReader.read(pieces.reversed())
            assertEquals("$degrees°", listOf(40.0, 150.0, 6.0, 21.0, 3.0), listOf(r.servingSize, r.kcal, r.fat, r.carbs, r.protein))
        }
    }

    @Test fun `numbers follow local habits`() {
        assertEquals(listOf(1046.0, 9.2, 9.2, 0.5, 2000.0), listOf("1,046", "9,2", "9.2", "0,500", "2,000").map(LabelReader::number))
        assertNull(LabelReader.number("1.2.3"))
    }

    /** Drawn labels, straight, tilted and skewed, as the Tesseract text recognizer read them, mistakes included. */
    @Test fun `labels as a text recognizer reads them`() {
        val expected = mapOf(
            "us" to LabelReading(LabelPer.SERVING, "2/3 cup", 55.0, false, 230.0, 3.0, 37.0, 8.0, 4.0, 12.0, 1.0, 160.0),
            "uk" to LabelReading(LabelPer.HUNDRED_G, null, 30.0, false, 450.0, 9.8, 57.0, 18.4, 7.2, 19.6, 2.1, 220.0),
            "ca" to LabelReading(LabelPer.SERVING, "1 cup", 250.0, true, 110.0, 2.0, 26.0, 0.0, 0.0, 22.0, 0.0, 15.0),
        )
        val wrong = expected.flatMap { (label, right) ->
            listOf("flat", "tilt", "back").mapNotNull { angle ->
                val fragments = javaClass.getResource("/label-$label-$angle.tsv")!!.readText().trim().lines().map { line ->
                    val c = line.split('\t')
                    Fragment(c[5], c[0].toDouble(), c[1].toDouble(), c[2].toDouble(), c[3].toDouble(), c[4].toDouble())
                }
                val r = LabelReader.read(fragments)
                if (r == right) null else "$label-$angle: $r\n${LabelReader.rows(fragments).joinToString("\n")}"
            }
        }
        assertTrue(wrong.joinToString("\n\n"), wrong.isEmpty())
    }

    @Test fun `units printed beside the names`() {
        val r = read("""
            Typical values per 100 g per portion
            Energy (kcal) 250 75
            Fat (g) 9.2 2.8
            Carbohydrate (g) 32 9.6
            Protein (g) 8.9 2.6
            Sodium (mg) 200 60
        """)
        assertEquals(listOf(250.0, 9.2, 32.0, 8.9, 200.0), listOf(r.kcal, r.fat, r.carbs, r.protein, r.sodium))
        assertEquals(250.0, read("Typical values per 100 g per portion\nEnergy (kJ/kcal) 1046/250 314/75\nFat, g 9.2 2.8").kcal!!, 0.0)
    }
}

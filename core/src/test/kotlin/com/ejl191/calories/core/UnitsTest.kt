package com.ejl191.calories.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class UnitsTest {
    private fun units(p: UnitPreset) = Units(p.choice)
    private val us = units(UnitPreset.US)
    private val uk = units(UnitPreset.UK)
    private val metric = units(UnitPreset.METRIC)
    private val kj = units(UnitPreset.METRIC_KJ)

    @Test fun `each standard shows the same amounts its own way`() {
        assertEquals("2,000 kcal", us.energy(2000.0))
        assertEquals("8,368 kJ", kj.energy(2000.0))
        assertEquals("176.4 lb", us.weight(80.0))
        assertEquals("12 st 8.4 lb", uk.weight(80.0))
        assertEquals("80 kg", metric.weight(80.0))
        assertEquals("5 ft 11 in", us.height(180.0))
        assertEquals("180 cm", metric.height(180.0))
        assertEquals("68 fl oz", us.volume(2000.0))
        assertEquals("2,000 ml", metric.volume(2000.0))
        assertEquals("8 cups", Units(UnitChoice(volume = VolumeUnit.METRIC_CUP)).volume(2000.0))
        assertEquals("1 cup", Units(UnitChoice(volume = VolumeUnit.US_CUP)).volume(ML_PER_US_FL_OZ * 8))
        assertEquals("20 fl oz", Units(UnitChoice(volume = VolumeUnit.IMPERIAL_FL_OZ)).volume(ML_PER_IMPERIAL_FL_OZ * 20))
    }

    @Test fun `stone never shows fourteen pounds`() {
        assertEquals("11 st 0 lb", uk.weight(154 * KG_PER_LB))
        assertEquals("11 st 0 lb", uk.weight(153.97 * KG_PER_LB))
        assertEquals("10 st 13.9 lb", uk.weight(153.9 * KG_PER_LB))
        assertEquals("6 ft 0 in", us.height(182.4))
    }

    @Test fun `energy converts back to what was typed`() {
        assertEquals(8400.0, kj.energyValue(kj.kcal(8400.0)), 1e-9)
        assertEquals(1850.0, us.kcal(1850.0), 0.0)
    }

    @Test fun `typed numbers accept either decimal mark`() {
        assertEquals(1.5, Units.parse(" 1,5 ")!!, 0.0)
        assertEquals(1.5, Units.parse("1.5")!!, 0.0)
        for (bad in listOf("", "abc", "-3", "1.2.3", "NaN", "Infinity")) assertNull(bad, Units.parse(bad))
        assertEquals("1234.5", us.editable(1234.5))
        val german = Units(UnitChoice(), Locale.GERMANY)
        assertEquals("1.234,5", german.number(1234.5, 1))
        assertEquals(1234.5, Units.parse(german.editable(1234.5))!!, 0.0)
    }

    @Test fun `small amounts keep a decimal and large ones do not`() {
        assertEquals("3.4 g", us.grams(3.42))
        assertEquals("3 g", us.grams(3.01))
        assertEquals("42 g", us.grams(41.7))
        assertEquals("0 g", us.grams(0.0))
        assertEquals("10 g", us.grams(9.97))
    }

    @Test fun `servings read naturally`() {
        assertEquals("2 servings (2/3 cup)", us.serving(Serving(2.0, Measure("serving (2/3 cup)", 55.0))))
        assertEquals("1 serving", us.serving(Serving(1.0, Measure("serving", 1.0))))
        assertEquals("1.5 cups, diced", us.serving(Serving(1.5, Measure("cup, diced", 132.0))))
        fun two(label: String) = us.serving(Serving(2.0, Measure(label, 1.0)))
        assertEquals(
            listOf("2 eggs", "2 medium breasts", "2 small/regular fillets", "2 medium", "2 fl oz", "2 × 6 oz containers", "2 tbsp", "2 sandwiches", "2 bars (68 g)", "2 pieces"),
            listOf("egg", "medium breast", "small/regular fillet", "medium", "fl oz", "6 oz container", "tbsp", "sandwich", "bar (68 g)", "pieces").map(::two),
        )
        assertEquals("0.5 cup, diced", us.serving(Serving(0.5, Measure("cup, diced", 132.0))))
        assertEquals("150 g", us.serving(Serving(150.0, Measure("g", 1.0))))
    }

    @Test fun `every volume and mass can be chosen whatever the preference`() {
        for (v in VolumeUnit.entries) {
            val m = Units(UnitChoice(volume = v)).volumeMeasures
            assertEquals(v.name, v.ml, m.first().size, 1e-6)
            assertEquals(m.size, m.distinctBy { it.label }.size)
            assertTrue(v.name, m.size >= 9)
        }
        assertEquals("oz", Units(UnitChoice(mass = MassUnit.OZ)).massMeasures.first().label)
    }

    @Test fun `presets suit the region`() {
        assertEquals(UnitPreset.US, UnitPreset.forCountry("US"))
        assertEquals(UnitPreset.UK, UnitPreset.forCountry("gb"))
        assertEquals(UnitPreset.METRIC_KJ, UnitPreset.forCountry("AU"))
        assertEquals(UnitPreset.METRIC, UnitPreset.forCountry("DE"))
    }
}

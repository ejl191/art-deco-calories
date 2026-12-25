package com.ejl191.calories.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TargetsTest {
    private val today = LocalDate.of(2026, 12, 25)
    private val man = Profile(Sex.MALE, 1986, 180.0, Activity.LIGHT, targetKg = 80.0, pace = 0.5)

    @Test fun `resting energy follows Mifflin-St Jeor`() {
        assertEquals(10 * 90 + 6.25 * 180 - 5 * 40 + 5, Targets.resting(man, 90.0, today), 0.001) // 1830
        assertEquals(10 * 90 + 6.25 * 180 - 5 * 40 - 161, Targets.resting(man.copy(sex = Sex.FEMALE), 90.0, today), 0.001)
    }

    @Test fun `losing weight subtracts the pace and gives a date`() {
        val s = Targets.suggest(man, 90.0, today)
        assertEquals(2516.25, s.maintenance!!, 0.01)
        assertEquals(1970.0, s.kcal!!, 0.0) // 2516 less 550 a day, to the nearest 10
        assertEquals(today.plusDays(140), s.finish) // 10 kg at half a kilogram a week
        assertTrue(s.cautions.isEmpty())
    }

    @Test fun `never suggests less than the lowest limit, and slows the date to match`() {
        val small = Profile(Sex.FEMALE, 1966, 155.0, Activity.SITTING, targetKg = 55.0, pace = 1.0)
        val s = Targets.suggest(small, 65.0, today)
        assertEquals(1200.0, s.kcal!!, 0.0)
        assertEquals(setOf(Caution.SLOWED), s.cautions)
        assertTrue(s.pace in 0.05..0.2)
        assertTrue(s.finish!! > today.plusWeeks(10))
    }

    @Test fun `suggests nothing when even the lowest limit would not lose weight`() {
        val tiny = Profile(Sex.FEMALE, 1936, 145.0, Activity.SITTING, targetKg = 45.0, pace = 0.5)
        val s = Targets.suggest(tiny, 47.0, today)
        assertNull(s.finish)
        assertEquals(0.0, s.pace, 0.05)
    }

    @Test fun `gives no limit to children or toward an unhealthy weight`() {
        assertEquals(Suggestion(null, null, 0.0, null, setOf(Caution.UNDER_18)), Targets.suggest(man.copy(birthYear = 2010), 90.0, today))
        val under = Targets.suggest(man.copy(targetKg = 55.0), 70.0, today)
        assertNull(under.kcal)
        assertEquals(setOf(Caution.TARGET_UNDERWEIGHT), under.cautions)
    }

    @Test fun `reaching the target means maintenance, and a higher target means a surplus`() {
        assertEquals(0.0, Targets.suggest(man, 80.1, today).pace, 0.0)
        val gain = Targets.suggest(man.copy(targetKg = 95.0), 90.0, today)
        assertEquals(3070.0, gain.kcal!!, 0.0)
        assertEquals(today.plusDays(70), gain.finish)
    }

    @Test fun `goals follow the person's limit first, then the suggestion, then the default`() {
        assertEquals(2000.0, Plan().goals(null, today).kcal, 0.0)
        assertEquals(1970.0, Plan(man).goals(90.0, today).kcal, 0.0)
        assertEquals(1800.0, Plan(man, limit = 1800.0).goals(90.0, today).kcal, 0.0)
        val g = Plan(limit = 2000.0, macros = MacroPreset.BALANCED).goals(null, today)
        assertEquals(2000.0, Nutrients(0.0, g.protein, g.carbs, g.fat).fromMacros, 0.001)
        assertEquals(150.0, Plan(macros = MacroPreset.CUSTOM, protein = 150.0).goals(null, today).protein, 0.0)
        for (p in MacroPreset.entries - MacroPreset.CUSTOM) assertEquals(p.label, 100, p.carbs + p.protein + p.fat)
    }

    @Test fun `averages skip days without food`() {
        val goals = Goals(2000.0, 125.0, 225.0, 65.0, 2000.0)
        fun day(n: Long, kcal: Double?, water: Double = 0.0) = DayTotal(today.minusDays(n), kcal?.let { Nutrients(it) }, goals, water)
        val s = Summary(listOf(day(0, 1800.0), day(1, null, 1000.0), day(2, 2200.0), day(3, 2000.0)))
        assertEquals(2000.0, s.average!!.kcal, 0.001)
        assertEquals(3 to 1, s.daysLogged to s.daysOver)
        assertEquals(1000.0, s.averageWater!!, 0.0)
        assertNull(Summary(emptyList()).average)
    }
}

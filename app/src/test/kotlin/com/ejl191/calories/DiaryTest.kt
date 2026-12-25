package com.ejl191.calories

import com.ejl191.calories.Fixtures.of
import com.ejl191.calories.Fixtures.today
import com.ejl191.calories.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DiaryTest {
    private fun open() = Diary(RuntimeEnvironment.getApplication())
    private val diary by lazy { open() }

    @Test fun `a day comes back as it was logged, even after a restart`() {
        diary.putEntries(Fixtures.entries)
        diary.addWater(today, 500.0)
        diary.addWater(today, 250.0)
        val day = open().day(today)
        assertEquals(Fixtures.entries, day.entries)
        assertEquals(750.0, day.waterMl, 0.0)
        assertEquals(Fixtures.day.eaten.kcal, day.eaten.kcal, 0.001)
        assertTrue(diary.day(today.plusDays(1)).entries.isEmpty())
        diary.addWater(today, -9999.0)
        assertEquals(0.0, diary.water(today), 0.0)
    }

    @Test fun `replacing and removing entries updates totals`() {
        val e = Fixtures.entries[4]
        diary.putEntries(listOf(e))
        diary.putEntries(listOf(e.copy(meal = Meal.DINNER, item = Fixtures.rice.of(2.0))))
        assertEquals(Meal.DINNER, diary.day(today).entries.single().meal)
        assertEquals(2 * 248.46, diary.totals(today, today).single().eaten!!.kcal, 0.01)
        diary.removeEntries(listOf(e.id))
        assertNull(diary.totals(today, today).single().eaten)
    }

    @Test fun `favorites and recent foods remember the last amount`() {
        diary.star(Fixtures.soup, true)
        assertEquals(KnownFood(Fixtures.soup, true, null), diary.favorites().single())
        assertTrue("Starring is not eating", diary.recent().isEmpty())
        diary.putEntries(listOf(Fixtures.entries[3]), now = 1)
        diary.putEntries(listOf(Fixtures.entries[4]), now = 2)
        assertEquals(listOf(Fixtures.rice, Fixtures.chicken), diary.recent().map { it.food })
        assertEquals(Fixtures.entries[4].item.serving, diary.recent().first().last)
        diary.star(Fixtures.rice, true)
        assertEquals("The most used comes first", listOf(Fixtures.rice, Fixtures.soup), diary.favorites().map { it.food })
        diary.star(Fixtures.soup, false)
        assertEquals(1, diary.favorites().size)
        assertEquals("Unstarring keeps the food", listOf(Fixtures.soup), diary.ownFoods().map { it.food })
    }

    @Test fun `editing a food changes the next use, not history`() {
        diary.putFood(Fixtures.soup)
        val eaten = Entry("x", "$today", Meal.DINNER, Fixtures.soup.of(1.0), 1)
        diary.putEntries(listOf(eaten))
        diary.putFood(Fixtures.soup.copy(nutrients = Nutrients(300.0)))
        assertEquals(300.0, diary.food("own:1")!!.food.nutrients.kcal, 0.0)
        assertEquals(210.0, diary.day(today).eaten.kcal, 0.0)
        diary.forgetFood("own:1")
        assertNull(diary.food("own:1"))
        assertEquals(1, diary.day(today).entries.size)
    }

    @Test fun `barcodes match with or without the leading zero`() {
        diary.putFood(Fixtures.bar)
        assertEquals(Fixtures.bar, diary.byBarcode("123456789012")!!.food)
        assertNull(diary.byBarcode("999"))
    }

    @Test fun `new goals apply from their day on`() {
        diary.updateSettings(today.minusDays(10)) { it.copy(plan = Plan(limit = 2200.0)) }
        diary.updateSettings(today) { it.copy(plan = Plan(limit = 1800.0)) }
        val t = diary.totals(today.minusDays(12), today)
        assertEquals(13, t.size)
        assertEquals(listOf(2200.0, 2200.0, 1800.0), listOf(t[0], t[11], t[12]).map { it.goals.kcal })
        assertEquals(1800.0, open().settings.value.plan.limit!!, 0.0)
    }

    @Test fun `the first real goal does not rewrite days logged before it`() {
        val now = java.time.LocalDate.now()
        diary.putEntries(listOf(Fixtures.entries[0].copy(date = "$now")))
        diary.updateSettings(now.plusDays(3)) { it.copy(plan = Plan(limit = 1500.0)) }
        assertEquals(listOf(2000.0, 2000.0, 1500.0), listOf(0L, 2L, 3L).map { diary.goalsOn(now.plusDays(it)).kcal })
    }

    @Test fun `a weigh-in moves the suggested limit`() {
        diary.updateSettings(today) { it.copy(plan = Plan(Fixtures.profile)) }
        assertEquals(2000.0, diary.goalsOn(today).kcal, 0.0)
        diary.putWeight(today, 74.0, today)
        val first = diary.goalsOn(today).kcal
        assertEquals(Targets.suggest(Fixtures.profile, 74.0, today).kcal!!, first, 0.0)
        diary.putWeight(today.plusDays(7), 70.0, today.plusDays(7))
        assertTrue(diary.goalsOn(today.plusDays(7)).kcal < first)
        assertEquals(first, diary.goalsOn(today).kcal, 0.0)
        assertEquals(2, diary.weights().size)
    }

    @Test fun `saved meals and widget choices are kept`() {
        diary.putMeal(Fixtures.breakfast)
        assertEquals(listOf(Fixtures.breakfast), diary.meals())
        diary.removeMeal("m1")
        assertTrue(diary.meals().isEmpty())
        val c = com.ejl191.calories.widget.WidgetConfig(water = false)
        diary.putWidget(7, c)
        assertEquals(c, diary.widget(7))
        diary.removeWidget(7)
        assertTrue(diary.widget(7).water)
    }
}

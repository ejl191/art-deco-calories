package com.ejl191.calories

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.ejl191.calories.Fixtures.today
import com.ejl191.calories.core.*
import com.ejl191.calories.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private var settings by mutableStateOf(Settings(UnitPreset.US.choice, Look.MIDNIGHT, Plan(Fixtures.profile)))
    private var pages by mutableStateOf(emptyList<Page>())
    private var finds by mutableStateOf(Fixtures.finds)
    private var online by mutableStateOf(Online())
    private var label by mutableStateOf(Label())
    private val asked = mutableListOf<String>()
    private var logged: List<Item>? = null
    private var saved: Food? = null
    private var changed: Entry? = null
    private var weighed: Double? = null

    private val actions = object : Actions {
        override fun open(page: Page) { pages = pages + page }
        override fun back() { pages = pages.dropLast(1) }
        override fun log(items: List<Item>, date: String, meal: Meal, name: String, stay: Boolean) { logged = items; asked += "log $name to $meal${if (stay) ", stay" else ""}" }
        override fun change(entry: Entry) { changed = entry }
        override fun star(food: Food, on: Boolean) { asked += "star ${food.id} $on" }
        override fun saveFood(food: Food, page: Page.Edit) { saved = food }
        override fun saveMeal(meal: SavedMeal) { asked += "meal ${meal.name}, ${meal.items.size}" }
        override fun findOnline() { asked += "online" }
        override fun barcode(code: String) { asked += "barcode $code" }
        override fun takePhoto() { asked += "photo" }
        override fun addWater(date: java.time.LocalDate, ml: Double) { asked += "water ${Math.round(ml)}" }
        override fun putWeight(date: java.time.LocalDate, kg: Double) { weighed = kg }
        override fun update(change: (Settings) -> Settings) { settings = change(settings) }
    }

    private fun show(palette: Palette = Palette.MIDNIGHT, day: Day = Fixtures.day, trends: Trends = Trends(30, Fixtures.totals(30), Fixtures.weights), weight: WeighIn? = WeighIn(today, 74.0)) = rule.setContent {
        DecoTheme(palette) { HomeScreen(settings, Units(settings.units), today, 12, pages, day, trends, weight, finds, online, label, null, {}, actions) }
    }

    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/shots/$name.png")
    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()
    private fun list() = rule.onAllNodes(hasScrollToIndexAction()).onFirst()

    @Test fun today() {
        show()
        rule.onNodeWithContentDescription("kcal left", substring = true).assertIsDisplayed()
        shot("today")
        list().performScrollToNode(hasText("Water"))
        shot("today-lower")
        rule.onNodeWithText("+ 8 fl oz").performClick()
        rule.onNodeWithText("Take back 8 fl oz").performClick()
        assertEquals(listOf("water 237", "water -237"), asked)
    }

    @Test fun `today in ivory, over the limit, in kilojoules`() {
        settings = settings.copy(units = UnitPreset.METRIC_KJ.choice)
        show(Palette.IVORY, Fixtures.day.run { copy(goals = goals.copy(kcal = 900.0)) })
        rule.onNodeWithContentDescription("kJ over", substring = true).assertIsDisplayed()
        shot("today-over-ivory")
    }

    @Test fun `an empty day in copper`() {
        show(Palette.COPPER, Day(today, emptyList(), Fixtures.goals, 0.0))
        shot("today-empty-copper")
        rule.onNodeWithText("Add to lunch").performClick()
        assertEquals(Page.Add("2026-12-25", Meal.LUNCH), pages.single())
    }

    @Test fun `favorites are one tap away`() {
        pages = listOf(Page.Add("$today", Meal.LUNCH))
        show()
        shot("add")
        rule.onAllNodesWithText("Add").onFirst().performClick()
        assertEquals("log Oatmeal, cooked with water to LUNCH, stay", asked.last())
        assertEquals(1.5, logged!!.single().serving.amount, 0.0)
        rule.onNodeWithContentDescription("Favorite, Oatmeal, cooked with water").assertIsOn().performClick()
        assertEquals("star usda:1 false", asked.last())
        rule.onNodeWithText("Meals").performClick()
        rule.onNodeWithText("Weekday breakfast").performClick()
        assertTrue(pages.last() is Page.Combo)
        shot("combo")
        rule.onNodeWithText("Portions of this meal").performScrollTo().performTextReplacement("0.5")
        tap("Add to lunch")
        assertEquals(0.75, logged!!.first().serving.amount, 0.0)
    }

    @Test fun `search shows everyday foods, then packaged ones on request`() {
        val everyday = FoodLibrary.read(RuntimeEnvironment.getApplication().assets.open("usda.tsv").bufferedReader())
        pages = listOf(Page.Add("$today", Meal.SNACKS))
        show()
        rule.onNodeWithText("Search foods or type a barcode").performTextInput("rice")
        finds = Finds("rice", known = listOf(KnownFood(Fixtures.rice, false, null)), library = everyday.search("rice"))
        online = Online("rice", foods = listOf(Fixtures.bar))
        rule.waitForIdle()
        shot("search")
        online = Online("rice")
        rule.waitForIdle()
        list().performScrollToNode(hasText("Search Open Food Facts"))
        rule.onNodeWithText("Search Open Food Facts").performClick()
        assertEquals("online", asked.last())
        list().performScrollToIndex(0)
        rule.onNodeWithText("rice").performTextReplacement("0737628064502")
        rule.onNodeWithText("Look up barcode 0737628064502").performClick()
        assertEquals("barcode 0737628064502", asked.last())
    }

    @Test fun `a real food with many measures`() {
        val everyday = FoodLibrary.read(RuntimeEnvironment.getApplication().assets.open("usda.tsv").bufferedReader())
        val food = everyday.search("chicken breast baked").first()
        pages = listOf(Page.Amount("$today", Meal.DINNER, Item(food, food.usual(Units(settings.units)))))
        show()
        shot("amount-everyday")
    }

    @Test fun `choosing an amount updates the numbers`() {
        pages = listOf(Page.Amount("$today", Meal.LUNCH, Item(Fixtures.chicken, Serving(1.0, Fixtures.chicken.portions[0]))))
        show()
        rule.onNodeWithText("284").assertExists()
        tap("g")
        rule.onNodeWithText("172").assertExists() // One breast, in grams
        rule.onNodeWithText("172").performTextReplacement("200")
        rule.onNodeWithText("330").assertExists()
        shot("amount")
        rule.onNodeWithText("Dinner").performScrollTo().performClick()
        tap("Add to dinner")
        assertEquals("log ${Fixtures.chicken.name} to DINNER", asked.last())
        assertEquals(Serving(200.0, Measure("g", 1.0)), logged!!.single().serving)
    }

    @Test fun `foods eaten together can be saved as a meal`() {
        show()
        list().performScrollToNode(hasText("Save as meal"))
        rule.onAllNodesWithText("Save as meal").onFirst().performClick()
        list().performScrollToNode(hasText("Name for this meal"))
        rule.onNodeWithText("Oatmeal and 2 more").performTextReplacement("Usual breakfast")
        rule.onNodeWithText("Save").performClick()
        assertEquals("meal Usual breakfast, 3", asked.last())
        rule.onNodeWithText("Name for this meal").assertDoesNotExist()
    }

    @Test fun `an entry can be changed`() {
        show()
        list().performScrollToNode(hasText("Rice, brown, cooked"))
        rule.onNodeWithText("Rice, brown, cooked").performClick()
        rule.onNodeWithText("Amount").performTextReplacement("1,5")
        tap("Save changes")
        assertEquals("e5" to 1.5, changed!!.id to changed!!.item.serving.amount)
    }

    @Test fun `a label photo fills in a new food`() {
        pages = listOf(Page.Edit("$today", Meal.SNACKS, barcode = "0123456789012"))
        show()
        rule.onNodeWithText("Take photo").performClick()
        assertEquals("photo", asked.last())
        rule.onNodeWithText("Save food").assertIsNotEnabled()
        label = Label(1, null, reading = LabelReading(LabelPer.SERVING, "2/3 cup", 55.0, false, 230.0, 3.0, 37.0, 8.0, 4.0, 12.0, 1.0, 160.0), message = "Read from your photo. Check the numbers against the label before saving.")
        rule.waitForIdle()
        rule.onNodeWithText("Food").performScrollTo().performTextInput("Granola")
        shot("editor")
        rule.onNodeWithText("Calories").performScrollTo()
        shot("editor-lower")
        tap("Save food")
        val f = saved!!
        assertEquals(listOf(55.0, 230.0, 160.0), listOf(f.per, f.nutrients.kcal, f.nutrients.sodium))
        assertEquals(Measure("serving (2/3 cup)", 55.0), f.portions.single())
        assertEquals("0123456789012", f.barcode)
        assertEquals(460.0, f.nutrients(Serving(110.0, Measure("g", 1.0))).kcal, 0.001)
    }

    @Test fun `editing keeps what was not touched`() {
        val u = Units(UnitPreset.METRIC_KJ.choice)
        for (f in listOf(Fixtures.soup, Fixtures.bar, Fixtures.chicken, Fixtures.rice)) {
            val again = Draft.of(f, u).food(f, null, u)
            assertEquals(f.name, f.nutrients.kcal, again.nutrients.kcal, 0.05)
            assertEquals(f.per, again.per, 0.0)
            assertEquals(f.basis, again.basis)
            assertEquals(f.portions.map { it.size }, again.portions.map { it.size })
            assertEquals(f.source == Source.OWN, f.id == again.id)
        }
        assertEquals("serving (1 bar)", Draft.of(Fixtures.bar, u).food(Fixtures.bar, null, u).portions.single().label)
    }

    @Test fun trends() {
        show()
        rule.onNodeWithText("Trends").performClick()
        rule.onNodeWithText("logged days within the limit", substring = true).assertIsDisplayed()
        shot("trends")
        rule.onNodeWithContentDescription("Chart of kcal per day", substring = true).performTouchInput { click(centerRight - androidx.compose.ui.geometry.Offset(4f, 0f)) }
        rule.onNodeWithText("Friday, December 25:", substring = true).assertIsDisplayed()
        list().performScrollToNode(hasText("Weight"))
        list().performTouchInput { swipeUp(durationMillis = 800) }
        shot("trends-weight")
        rule.onNodeWithText("Log weight").performClick()
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("160")
        rule.onNodeWithText("Save weight").performScrollTo().performClick()
        assertEquals(72.57, weighed!!, 0.01)
    }

    @Test fun `trends over 90 days in ivory`() {
        show(Palette.IVORY, trends = Trends(90, Fixtures.totals(90), Fixtures.weights))
        rule.onNodeWithText("Trends").performClick()
        shot("trends-90-ivory")
    }

    @Test fun `trends with nothing logged`() {
        show(trends = Trends(7, Fixtures.totals(7).map { it.copy(eaten = null, waterMl = 0.0) }, emptyList()))
        rule.onNodeWithText("Trends").performClick()
        rule.onNodeWithText("Nothing logged in this time.").assertIsDisplayed()
        rule.onNodeWithText("Log your weight to follow it here.").assertIsDisplayed()
    }

    @Test fun goals() {
        show()
        rule.onNodeWithText("Goals").performClick()
        rule.onNodeWithText("take off about 1 lb a week", substring = true).assertIsDisplayed()
        shot("goals")
        rule.onNodeWithText("My own number").performClick()
        rule.onNodeWithText("Daily limit").performScrollTo().performTextReplacement("900")
        assertEquals(900.0, settings.plan.limit!!, 0.0)
        rule.onNodeWithText("Eating less than 1,200 kcal a day is only safe", substring = true).assertExists()
        tap("My own")
        rule.onNodeWithText("which matches your limit", substring = true).assertExists()
        rule.onNodeWithText("Daily water goal").performScrollTo()
        shot("goals-lower")
    }

    @Test fun `a first weight goal in stone`() {
        settings = Settings(UnitPreset.UK.choice, Look.MIDNIGHT)
        show(weight = null)
        rule.onNodeWithText("Goals").performClick()
        tap("Male")
        rule.onNodeWithText("Work out my limit").performScrollTo().assertIsNotEnabled()
        fun type(name: String, text: String, nth: Int = 0) = rule.onAllNodes(hasText(name) and hasSetTextAction())[nth].performScrollTo().performTextInput(text)
        type("Year of birth", "1980")
        type("Height", "5"); type("and", "11")
        type("Weight now", "14"); type("and", "7", 1)
        type("Target weight", "12")
        shot("goal-form")
        tap("Work out my limit")
        val p = settings.plan.profile!!
        assertEquals(180.34, p.heightCm, 1e-6)
        assertEquals(168 * KG_PER_LB, p.targetKg, 1e-6)
        assertEquals(203 * KG_PER_LB, weighed!!, 1e-6)
    }

    @Test fun `every unit can be chosen`() {
        show()
        rule.onNodeWithText("Settings").performClick()
        shot("settings")
        tap("Kilojoules (kJ)"); tap("st and lb"); tap("Imperial fl oz"); tap("Ounces"); tap("cm")
        assertEquals(UnitChoice(EnergyUnit.KJ, BodyUnit.STONE, HeightUnit.CM, MassUnit.OZ, VolumeUnit.IMPERIAL_FL_OZ), settings.units)
        tap("Metric")
        assertEquals(UnitPreset.METRIC.choice, settings.units)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun `small screens and large text still fit`() {
        show()
        shot("small-today")
        rule.onNodeWithText("Goals").performClick()
        shot("small-goals")
    }
}

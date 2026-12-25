package com.ejl191.calories

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.ImageView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.ejl191.calories.core.*
import com.ejl191.calories.widget.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** Runs the real application class, activities, storage and widget. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi")
class LaunchTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication() as CaloriesApp
    private val manager get() = AppWidgetManager.getInstance(app)
    private val today = LocalDate.now()

    private fun placeWidget() = shadowOf(manager).createWidget(CaloriesWidget::class.java, R.layout.widget)
    private fun spoken(id: Int) = shadowOf(manager).getViewFor(id).findViewById<ImageView>(R.id.art).contentDescription.toString()
    private fun await(text: String) = rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)

    @Test fun `a scanned product that nobody has listed becomes a food from its label`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
        app.openFoodFacts = OpenFoodFacts(Http(), server.url("/"), server.url("/"))
        val widget = placeWidget()
        val photo = Uri.fromFile(File(app.cacheDir, "label.jpg").apply {
            outputStream().use { Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }
        })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            await("Add food")
            rule.onAllNodesWithText("Add food").onFirst().performScrollTo().performClick()
            await("Add to Breakfast")
            rule.onNode(hasSetTextAction()).performTextInput("0123456789012")
            rule.onNodeWithText("Look up barcode 0123456789012").performClick()
            await("Open Food Facts has no calories for this barcode")

            scenario.onActivity {
                val model = ViewModelProvider(it)[CaloriesViewModel::class.java]
                model.readPhoto = {
                    listOf("Serving size 1 bar (40g)", "Calories 150", "Total Fat 6g", "Total Carbohydrate 21g", "Protein 3g")
                        .mapIndexed { i, s -> Fragment(s, 0.0, i * 50.0, s.length * 15.0, i * 50.0, 30.0) }
                }
                model.readLabel(photo)
            }
            await("Read from your photo")
            scenario.recreate() // As when the phone reclaims memory while the camera is open.
            await("Read from your photo")
            rule.onNode(hasText("Food") and hasSetTextAction()).performScrollTo().performTextInput("Oat bar")
            rule.onNodeWithText("Save food").performScrollTo().performClick()
            await("Add to breakfast")
            rule.onNodeWithText("Amount").performTextReplacement("2")
            rule.onNodeWithText("Add to breakfast").performScrollTo().performClick()
            await("Oat bar")
        }
        val day = Diary(app).day(today)
        assertEquals(300.0, day.eaten.kcal, 0.001)
        assertEquals(Meal.BREAKFAST, day.entries.single().meal)
        assertEquals("Oat bar", app.diary.byBarcode("123456789012")!!.food.name)
        assertTrue(spoken(widget), spoken(widget).startsWith("1,700 kcal left today. Protein 6 g"))
        server.shutdown()
    }

    @Test fun `customizer saves choices`() {
        val id = placeWidget()
        val intent = Intent(app, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        ActivityScenario.launchActivityForResult<WidgetConfigActivity>(intent).use {
            await("Save widget")
            rule.onNodeWithText("Copper").performScrollTo().performClick()
            rule.onNodeWithText("Water").performScrollTo().performClick()
            rule.onNodeWithText("Save widget").performClick()
            assertEquals(android.app.Activity.RESULT_OK, it.result.resultCode)
        }
        assertEquals(WidgetConfig(Metal.COPPER, water = false), app.diary.widget(id))
    }
}

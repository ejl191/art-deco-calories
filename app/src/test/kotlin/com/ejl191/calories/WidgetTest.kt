package com.ejl191.calories

import android.graphics.Bitmap
import com.ejl191.calories.core.*
import com.ejl191.calories.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class WidgetTest {
    private val us = Units(UnitPreset.US.choice)
    private val renderer by lazy { WidgetRenderer(RuntimeEnvironment.getApplication()) }

    private fun draw(name: String, config: WidgetConfig, w: Float, h: Float, day: Day = Fixtures.day, u: Units = us): Bitmap = renderer.render(day, config, u, w, h, 2f).also { b ->
        File("build/shots").mkdirs()
        File("build/shots/widget-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `renders at every size`() {
        assertEquals(640, draw("4x2", WidgetConfig(), 320f, 170f).width)
        draw("4x1", WidgetConfig(), 320f, 70f)
        draw("2x2", WidgetConfig(metal = Metal.COPPER), 155f, 170f)
        draw("2x3", WidgetConfig(metal = Metal.JADE), 155f, 260f)
        draw("4x3", WidgetConfig(metal = Metal.SILVER), 340f, 280f, u = Units(UnitPreset.METRIC_KJ.choice))
        draw("2x1", WidgetConfig(), 110f, 60f)
        draw("plain", WidgetConfig(macros = false, water = false), 320f, 170f)
        draw("over", WidgetConfig(), 320f, 170f, Fixtures.day.run { copy(goals = goals.copy(kcal = 900.0)) })
        draw("new-day", WidgetConfig(), 320f, 170f, Day(Fixtures.today, emptyList(), Fixtures.goals, 0.0))
    }

    @Test fun `opacity reaches the background`() {
        fun alpha(o: Float) = draw("opacity", WidgetConfig(opacity = o, frame = false), 320f, 170f).getPixel(636, 24) ushr 24
        assertEquals(255, alpha(1f))
        assertEquals(0, alpha(0f))
    }

    @Test fun `description says what is left`() {
        assertTrue(WidgetRenderer.describe(Fixtures.day, us), WidgetRenderer.describe(Fixtures.day, us).contains("kcal left today. Protein 76 g"))
        assertTrue(WidgetRenderer.describe(Fixtures.day.run { copy(goals = goals.copy(kcal = 500.0)) }, us).contains("kcal over today"))
    }
}

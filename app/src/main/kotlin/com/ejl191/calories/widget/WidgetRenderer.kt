package com.ejl191.calories.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.ejl191.calories.Day
import com.ejl191.calories.R
import com.ejl191.calories.core.Units
import com.ejl191.calories.ui.Glyphs
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Paints the widget. The home screen and the customizer preview both use this. */
class WidgetRenderer(context: Context) {
    private val marquee = font(context, R.font.limelight)
    private val numerals = font(context, R.font.poiret_one)
    private val body = font(context, R.font.josefin_sans_600)

    private fun font(c: Context, id: Int) = ResourcesCompat.getFont(c, id) ?: Typeface.DEFAULT

    private class Line(val name: String, val words: String, val part: Double)

    /** Sizes are in dp; [scale] is pixels per dp. */
    fun render(day: Day, config: WidgetConfig, units: Units, w: Float, h: Float, scale: Float): Bitmap {
        val bitmap = Bitmap.createBitmap((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.scale(scale, scale)
        val metal = config.metal.color
        val outline = Glyphs.steppedFrame(RectF(1f, 1f, w - 1f, h - 1f), 5f)
        c.drawPath(outline, Glyphs.fill(MIDNIGHT).apply { alpha = (config.opacity * 255).roundToInt() })
        if (config.frame) {
            c.drawPath(outline, Glyphs.stroke(metal, 1.2f))
            c.drawPath(Glyphs.steppedFrame(RectF(5f, 5f, w - 5f, h - 5f), 5f), Glyphs.stroke(metal, 0.6f).apply { alpha = 130 })
        }

        val left = day.goals.kcal - day.eaten.kcal
        val over = left < -0.5
        val number = units.energyNumber(abs(left))
        val caption = "${units.energyUnit} ${if (over) "over" else "left"}"
        val ink = if (over) WARNING else IVORY
        val lines = listOfNotNull(
            line("Protein", day.eaten.protein, day.goals.protein, units).takeIf { config.macros },
            line("Carbs", day.eaten.carbs, day.goals.carbs, units).takeIf { config.macros },
            line("Fat", day.eaten.fat, day.goals.fat, units).takeIf { config.macros },
            Line("Water", units.volume(day.waterMl), day.waterMl / day.goals.waterMl).takeIf { config.water },
        )

        val pad = 16f
        if (h < 90f) { // One row
            val mid = h / 2
            val half = if (w < 170f) w - 2 * pad else 88f
            text(c, number, pad, mid + 6f, paint(numerals, 34f, ink), half)
            text(c, caption, pad, mid + 20f, paint(body, 11f, MUTED), half)
            if (w < 170f) return bitmap
            val columns = lines.take(((w - half - 2 * pad - 12f) / 58f).toInt())
            val width = (w - half - 2 * pad - 12f) / columns.size.coerceAtLeast(1)
            columns.forEachIndexed { i, l -> column(c, l, pad + half + 12f + i * width, mid, width - 10f, metal) }
            return bitmap
        }

        // Wide and short puts the bars beside the fan. Wide and tall puts them below it, two to a row.
        val wide = w >= 250f && h < 220f && lines.isNotEmpty()
        val across = if (w >= 250f) 2 else 1
        val bottomRows = if (wide) 0 else ((lines.size + across - 1) / across).coerceAtMost(((h - 118f) / 22f).toInt().coerceAtLeast(0))
        // The fan takes the left half of a wide widget, or the top of a narrow one.
        val area = if (wide) w * 0.54f else w
        val floor = h - pad - bottomRows * 22f - if (bottomRows > 0) 8f else 0f
        val outer = min((area - 2 * pad) / 2 - if (wide) 0f else 2f, floor - pad - 20f).coerceAtLeast(20f)
        val cx = if (wide) pad + outer + ((area - 2 * pad) / 2 - outer) * 0.6f else w / 2
        val cy = floor - 14f - ((floor - pad - 14f - outer) / 2).coerceAtLeast(0f)
        Glyphs.fan(c, cx, cy, outer * 0.62f, outer, day.eaten.kcal, day.goals.kcal, metal, metal and 0x00FFFFFF or 0x55000000, WARNING, 0.9f)
        text(c, number, cx, cy, paint(numerals, outer * 0.42f, ink, Paint.Align.CENTER), outer * 1.12f)
        text(c, caption, cx, cy + 14f, paint(marquee, 12f, ink, Paint.Align.CENTER), outer * 1.6f)

        if (wide) {
            val x = area + 8f
            val step = min((h - 2 * pad) / lines.size, 36f)
            val top = (h - step * lines.size) / 2
            lines.forEachIndexed { i, l -> bar(c, l, x, top + i * step + step / 2, w - pad - x, metal) }
        } else lines.take(bottomRows * across).forEachIndexed { i, l ->
            val width = (w - 2 * pad - (across - 1) * 16f) / across
            bar(c, l, pad + i % across * (width + 16f), h - pad - (bottomRows - i / across) * 22f + 13f, width, metal)
        }
        return bitmap
    }

    private fun line(name: String, grams: Double, goal: Double, u: Units) =
        Line(name, "${u.grams(grams).removeSuffix(" g")} / ${u.grams(goal)}", if (goal > 0) grams / goal else 0.0)

    /** Name and amount over a progress bar, centered on [y]. */
    private fun bar(c: Canvas, l: Line, x: Float, y: Float, width: Float, metal: Int) {
        val words = paint(body, 11f, IVORY, Paint.Align.RIGHT)
        text(c, l.words, x + width, y - 1f, words, width * 0.66f)
        text(c, l.name, x, y - 1f, paint(body, 11f, MUTED), width - words.measureText(l.words) - 4f)
        progress(c, l.part, x, y + 5f, width, metal)
    }

    private fun column(c: Canvas, l: Line, x: Float, mid: Float, width: Float, metal: Int) {
        text(c, l.name, x, mid - 9f, paint(body, 10f, MUTED), width)
        text(c, l.words.substringBefore(" /"), x, mid + 6f, paint(body, 13f, IVORY), width)
        progress(c, l.part, x, mid + 14f, width, metal)
    }

    private fun progress(c: Canvas, part: Double, x: Float, y: Float, width: Float, metal: Int) {
        c.drawLine(x, y, x + width, y, Glyphs.stroke(metal, 0.7f).apply { alpha = 110 })
        val filled = width * part.coerceIn(0.0, 1.0).toFloat()
        if (filled > 0) c.drawRoundRect(RectF(x, y - 1.75f, x + filled.coerceAtLeast(3.5f), y + 1.75f), 1.75f, 1.75f, Glyphs.fill(metal))
    }

    private fun paint(face: Typeface, size: Float, ink: Int, alignment: Paint.Align = Paint.Align.LEFT) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face; textSize = size; color = ink; textAlign = alignment }

    /** Shrinks to fit. A cut-off number would read as a different number. */
    private fun text(c: Canvas, s: String, x: Float, y: Float, p: TextPaint, max: Float) {
        val width = p.measureText(s)
        if (width > max && max > 0) p.textSize *= max / width
        c.drawText(s, x, y, p)
    }

    companion object {
        private const val MIDNIGHT = 0xFF0A0F1C.toInt()
        private const val IVORY = 0xFFF3EAD3.toInt()
        private const val MUTED = 0xFFB3AD9C.toInt()
        private const val WARNING = 0xFFFF8F70.toInt()

        /** Spoken by screen readers in place of the picture. */
        fun describe(day: Day, u: Units): String {
            val left = day.goals.kcal - day.eaten.kcal
            return "${u.energy(abs(left))} ${if (left < -0.5) "over" else "left"} today. Protein ${u.grams(day.eaten.protein)}, " +
                "carbs ${u.grams(day.eaten.carbs)}, fat ${u.grams(day.eaten.fat)}, water ${u.volume(day.waterMl)}"
        }
    }
}

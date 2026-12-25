package com.ejl191.calories.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Art deco line art on a plain Canvas, so the app and the widget draw exactly the same shapes. */
object Glyphs {
    fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** A five-pointed star. */
    fun star(cx: Float, cy: Float, r: Float): Path = Path().apply {
        for (i in 0 until 10) {
            val a = -PI / 2 + i * PI / 5
            val reach = if (i % 2 == 0) r else r * 0.42f
            val x = cx + (cos(a) * reach).toFloat()
            val y = cy + (sin(a) * reach).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /**
     * The day's calories as a sunburst. Rays light up from the left as you eat. Past the limit the whole fan is what was
     * eaten: a diamond marks where the limit fell, and the rays beyond it take the [over] color.
     */
    fun fan(c: Canvas, cx: Float, cy: Float, inner: Float, outer: Float, eaten: Double, limit: Double, lit: Int, unlit: Int, over: Int, width: Float) {
        val rays = 48
        val scale = maxOf(eaten, limit, 1.0)
        for (i in 0..rays) {
            val a = PI + PI * i / rays
            val at = i.toDouble() / rays * scale
            // The first ray lights with the first bite, and the last only when the limit is truly reached.
            val on = eaten > 0 && at <= eaten + 1e-6
            val reach = outer - (outer - inner) * if (i % 4 == 0) 0f else if (i % 2 == 0) 0.18f else 0.32f
            val p = stroke(if (!on) unlit else if (at > limit + 1e-6) over else lit, if (on) width * 1.8f else width)
            c.drawLine(
                cx + (cos(a) * inner).toFloat(), cy + (sin(a) * inner).toFloat(),
                cx + (cos(a) * reach).toFloat(), cy + (sin(a) * reach).toFloat(), p,
            )
        }
        if (eaten > limit) {
            val a = PI + PI * limit / scale
            val r = outer + width * 5
            diamond(c, cx + (cos(a) * r).toFloat(), cy + (sin(a) * r).toFloat(), width * 4, fill(over))
        }
    }

    fun diamond(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) = c.drawPath(Path().apply {
        moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
    }, p)

    /** A fan of rays rising from ([cx], [cy]). */
    fun sunburst(c: Canvas, cx: Float, cy: Float, inner: Float, outer: Float, rays: Int, p: Paint) {
        for (i in 0..rays) {
            val a = PI + PI * i / rays
            c.drawLine(
                cx + (cos(a) * inner).toFloat(), cy + (sin(a) * inner).toFloat(),
                cx + (cos(a) * outer).toFloat(), cy + (sin(a) * outer).toFloat(), p,
            )
        }
    }

    /** Rectangle with ziggurat-stepped corners. */
    fun steppedFrame(b: RectF, step: Float): Path = Path().apply {
        moveTo(b.left + 2 * step, b.top)
        lineTo(b.right - 2 * step, b.top); lineTo(b.right - 2 * step, b.top + step)
        lineTo(b.right - step, b.top + step); lineTo(b.right - step, b.top + 2 * step); lineTo(b.right, b.top + 2 * step)
        lineTo(b.right, b.bottom - 2 * step); lineTo(b.right - step, b.bottom - 2 * step)
        lineTo(b.right - step, b.bottom - step); lineTo(b.right - 2 * step, b.bottom - step); lineTo(b.right - 2 * step, b.bottom)
        lineTo(b.left + 2 * step, b.bottom); lineTo(b.left + 2 * step, b.bottom - step)
        lineTo(b.left + step, b.bottom - step); lineTo(b.left + step, b.bottom - 2 * step); lineTo(b.left, b.bottom - 2 * step)
        lineTo(b.left, b.top + 2 * step); lineTo(b.left + step, b.top + 2 * step)
        lineTo(b.left + step, b.top + step); lineTo(b.left + 2 * step, b.top + step)
        close()
    }
}

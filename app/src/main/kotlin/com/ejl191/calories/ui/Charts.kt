package com.ejl191.calories.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.ejl191.calories.core.DayTotal
import com.ejl191.calories.core.Units
import com.ejl191.calories.core.WeighIn
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val Short = DateTimeFormatter.ofPattern("MMM d")
private val Full = DateTimeFormatter.ofPattern("EEEE, MMMM d")

private fun at(x: Float, width: Int, count: Int) = (x / width * count).toInt().coerceIn(0, count - 1)

/** First, middle and last dates under a chart. */
private fun DrawScope.dates(from: LocalDate, to: LocalDate, y: Float, measurer: TextMeasurer, style: TextStyle) {
    val days = ChronoUnit.DAYS.between(from, to)
    listOf(0f to from, 0.5f to from.plusDays(days / 2), 1f to to).forEach { (part, date) ->
        val text = measurer.measure(date.format(Short), style)
        drawText(text, topLeft = Offset((size.width - text.size.width) * part, y))
    }
}

/** Energy per day against each day's limit. Tap or slide across to read a day. */
@Composable
fun EnergyChart(days: List<DayTotal>, summary: String, u: Units) {
    var picked by remember(days) { mutableStateOf<Int?>(null) }
    val day = picked?.let(days::getOrNull)
    Text(
        when {
            day == null -> summary
            day.eaten == null -> "${day.date.format(Full)}: nothing logged"
            else -> "${day.date.format(Full)}: ${u.energy(day.eaten!!.kcal)}, " +
                if (day.over) "${u.energyNumber(day.eaten!!.kcal - day.goals.kcal)} over the limit" else "${u.energyNumber(day.goals.kcal - day.eaten!!.kcal)} under the limit"
        },
        Modifier.heightIn(min = 44.dp), style = MaterialTheme.typography.bodyMedium, minLines = 2,
    )
    if (days.none { it.eaten != null }) return
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.bodySmall.copy(color = Deco.Muted)
    val top = days.maxOf { maxOf(it.eaten?.kcal ?: 0.0, it.goals.kcal) } * 1.08
    val limit = days.last().goals.kcal
    Canvas(
        Modifier.fillMaxWidth().height(180.dp).padding(top = 8.dp).semantics { contentDescription = "Chart of ${u.energyUnit} per day. $summary" }
            .pointerInput(days) { detectTapGestures { o -> at(o.x, size.width, days.size).let { picked = if (picked == it) null else it } } }
            .pointerInput(days) { detectHorizontalDragGestures { change, _ -> change.consume(); picked = at(change.position.x, size.width, days.size) } },
    ) {
        val name = measurer.measure("Limit ${u.energyNumber(limit)}", label)
        val head = name.size.height + 2.dp.toPx()
        val base = size.height - name.size.height - 6.dp.toPx()
        val slot = size.width / days.size
        fun y(kcal: Double) = base - (kcal / top * (base - head)).toFloat()
        drawLine(Deco.Line, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        val width = (slot - 2.dp.toPx()).coerceIn(1.5f.dp.toPx(), 22.dp.toPx())
        val corner = CornerRadius(minOf(4.dp.toPx(), width / 2))
        days.forEachIndexed { i, d ->
            if (i == picked) drawRect(Deco.Line.copy(alpha = 0.3f), Offset(slot * i, head), Size(slot, base - head))
            val kcal = d.eaten?.kcal ?: return@forEachIndexed
            val center = slot * (i + 0.5f)
            val bar = RoundRect(Rect(center - width / 2, minOf(y(kcal), base - 2.dp.toPx()), center + width / 2, base), topLeft = corner, topRight = corner)
            val color = if (d.over) Deco.Warning else Deco.Accent
            drawPath(Path().apply { addRoundRect(bar) }, if (picked == null || i == picked) color else color.copy(alpha = 0.55f))
        }
        // The limit steps when the goal changed. It sits over the bars, so it stays visible on every day.
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        val line = Path()
        days.forEachIndexed { i, d ->
            val at = y(d.goals.kcal)
            if (i == 0) line.moveTo(0f, at) else line.lineTo(slot * i, at)
            line.lineTo(slot * (i + 1), at)
        }
        drawPath(line, Deco.Ink, style = Stroke(1.2f.dp.toPx(), pathEffect = dash))
        drawText(name, topLeft = Offset(size.width - name.size.width, 0f))
        dates(days.first().date, days.last().date, base + 6.dp.toPx(), measurer, label)
    }
}

/** Weigh-ins over time, with the target if there is one. Tap or slide across to read one. */
@Composable
fun WeightChart(all: List<WeighIn>, from: LocalDate, to: LocalDate, targetKg: Double?, u: Units, summary: String) {
    val points = remember(all, from) { all.filter { it.date in from..to } }
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val near = picked?.let(points::getOrNull)
    Text(if (near == null) summary else "${near.date.format(Full)}: ${u.weight(near.kg)}", Modifier.heightIn(min = 44.dp), style = MaterialTheme.typography.bodyMedium, minLines = 2)
    if (points.size < 2) return
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.bodySmall.copy(color = Deco.Muted)
    val span = ChronoUnit.DAYS.between(from, to).coerceAtLeast(1)
    fun part(d: LocalDate) = ChronoUnit.DAYS.between(from, d).toFloat() / span
    // A far-off target would flatten the line, so it only joins the chart when it is close.
    val low = points.minOf { it.kg }
    val high = points.maxOf { it.kg }
    val room = maxOf(high - low, 2.0)
    val target = targetKg?.takeIf { it > low - room * 1.5 && it < high + room * 1.5 }
    val bottom = minOf(low, target ?: low) - room * 0.15
    val top = maxOf(high, target ?: high) + room * 0.25
    fun nearest(x: Float, width: Int) = points.indices.minBy { kotlin.math.abs(part(points[it].date) - x / width) }
    Canvas(
        Modifier.fillMaxWidth().height(180.dp).padding(top = 8.dp).semantics { contentDescription = "Weight chart. $summary" }
            .pointerInput(points) { detectTapGestures { o -> nearest(o.x, size.width).let { picked = if (picked == it) null else it } } }
            .pointerInput(points) { detectHorizontalDragGestures { change, _ -> change.consume(); picked = nearest(change.position.x, size.width) } },
    ) {
        val height = measurer.measure("0", label).size.height
        val inset = 6.dp.toPx()
        val base = size.height - height - 6.dp.toPx()
        fun x(d: LocalDate) = inset + part(d) * (size.width - 2 * inset)
        fun y(kg: Double) = height + ((top - kg) / (top - bottom) * (base - height)).toFloat()
        drawLine(Deco.Line, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        if (target != null) {
            drawLine(Deco.Ink, Offset(0f, y(target)), Offset(size.width, y(target)), 1.2f.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
            drawText(measurer.measure("Target ${u.weight(target)}", label), topLeft = Offset(0f, y(target) - height - 2.dp.toPx()))
        }
        val line = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.date), y(p.kg)) else lineTo(x(p.date), y(p.kg)) } }
        drawPath(line, Deco.Accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (near != null) drawLine(Deco.Line, Offset(x(near.date), height.toFloat()), Offset(x(near.date), base), 1.dp.toPx())
        // Diamonds, as in the ornaments. Crowded charts mark only the ends and the chosen point.
        points.forEachIndexed { i, p ->
            if (points.size > 31 && i != 0 && i != points.lastIndex && i != picked) return@forEachIndexed
            val r = (if (i == picked) 6 else 4).dp.toPx()
            fun diamond(r: Float) = Path().apply { moveTo(x(p.date), y(p.kg) - r); lineTo(x(p.date) + r, y(p.kg)); lineTo(x(p.date), y(p.kg) + r); lineTo(x(p.date) - r, y(p.kg)); close() }
            drawPath(diamond(r + 2.dp.toPx()), Deco.Panel)
            drawPath(diamond(r), Deco.Accent)
        }
        for (i in setOf(0, points.lastIndex)) {
            val text = measurer.measure(u.weight(points[i].kg), label)
            val left = (x(points[i].date) - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
            drawText(text, topLeft = Offset(left, y(points[i].kg) - text.size.height - 8.dp.toPx()))
        }
        dates(from, to, base + 6.dp.toPx(), measurer, label)
    }
}

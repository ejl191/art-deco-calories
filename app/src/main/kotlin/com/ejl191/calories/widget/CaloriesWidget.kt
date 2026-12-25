package com.ejl191.calories.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import com.ejl191.calories.CaloriesApp
import com.ejl191.calories.MainActivity
import com.ejl191.calories.R
import com.ejl191.calories.core.Units
import java.time.LocalDate
import java.util.Locale

/** Redrawn after every change in the app, and every half hour so that a new day starts fresh. */
class CaloriesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { redraw(context, manager, it) }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = redraw(context, manager, id)

    override fun onDeleted(context: Context, ids: IntArray) {
        val diary = (context.applicationContext as CaloriesApp).diary
        ids.forEach(diary::removeWidget)
    }

    companion object {
        private fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, CaloriesWidget::class.java))

        fun redrawAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            ids(context).forEach { redraw(context, manager, it) }
        }

        fun redraw(context: Context, manager: AppWidgetManager, id: Int) {
            val diary = (context.applicationContext as CaloriesApp).diary
            val config = diary.widget(id)
            val units = Units(diary.settings.value.units, Locale.getDefault())
            val day = diary.day(LocalDate.now())
            val renderer = WidgetRenderer(context)
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val o = manager.getAppWidgetOptions(id)
            // Two bitmaps travel in one update, so cap the density to stay inside the system's limit.
            val scale = context.resources.displayMetrics.density.coerceAtMost(3f)
            fun views(widthKey: String, heightKey: String): RemoteViews {
                val w = o.getInt(widthKey).takeIf { it > 0 } ?: 320
                val h = o.getInt(heightKey).takeIf { it > 0 } ?: 160
                return RemoteViews(context.packageName, R.layout.widget).apply {
                    setImageViewBitmap(R.id.art, renderer.render(day, config, units, w.toFloat(), h.toFloat(), scale))
                    setContentDescription(R.id.art, WidgetRenderer.describe(day, units))
                    setOnClickPendingIntent(R.id.art, open)
                }
            }
            val portrait = views(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val landscape = views(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            manager.updateAppWidget(id, RemoteViews(landscape, portrait))
        }
    }
}

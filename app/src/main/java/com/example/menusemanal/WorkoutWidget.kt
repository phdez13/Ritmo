package com.ritmo.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale

class WorkoutWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { update(context, manager, it) }

    companion object {
        const val EXTRA_DATE = "widget_workout_date"
        const val EXTRA_TITLE = "widget_workout_title"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, WorkoutWidget::class.java)).forEach { update(context, manager, it) }
        }

        private fun update(context: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(context.packageName, R.layout.workout_widget)
            val service = Intent(context, WorkoutWidgetService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            service.data = Uri.parse(service.toUri(Intent.URI_INTENT_SCHEME))
            views.setRemoteAdapter(R.id.workout_widget_list, service)
            views.setEmptyView(R.id.workout_widget_list, R.id.workout_widget_empty)

            val items = WorkoutData.timeline(context)
            if (items.isEmpty()) views.setTextViewText(R.id.workout_widget_empty, "Sin sesiones planificadas. Pulsa + para añadir una.")
            else views.setScrollPosition(R.id.workout_widget_list, WorkoutData.nextIndex(items, ZonedDateTime.now()))

            val open = PendingIntent.getActivity(context, id + 20, Intent(context, WorkoutActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val add = PendingIntent.getActivity(context, id + 220, Intent(context, WorkoutActivity::class.java).putExtra(WorkoutActivity.EXTRA_SHOW_CREATE, true), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.workout_widget_add, add)
            views.setPendingIntentTemplate(R.id.workout_widget_list, open)
            manager.updateAppWidget(id, views)
            manager.notifyAppWidgetViewDataChanged(id, R.id.workout_widget_list)
        }
    }
}

class WorkoutWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = WorkoutWidgetFactory(applicationContext)
}

private class WorkoutWidgetFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {
    private var sessions: List<ScheduledWorkout> = emptyList()
    private var nextPosition = -1
    private var hasUpcoming = false

    override fun onCreate() = load()
    override fun onDataSetChanged() = load()
    override fun onDestroy() { sessions = emptyList() }
    override fun getCount() = sessions.size

    override fun getViewAt(position: Int): RemoteViews? {
        val scheduled = sessions.getOrNull(position) ?: return null
        val workout = scheduled.workout
        val views = RemoteViews(context.packageName, R.layout.workout_widget_item)
        val today = LocalDate.now()
        val baseDate = when (scheduled.date) {
            today -> "HOY · ${MenuData.displayDate(scheduled.date)}"
            today.plusDays(1) -> "MAÑANA · ${MenuData.displayDate(scheduled.date)}"
            else -> MenuData.displayDate(scheduled.date).uppercase(Locale("es", "ES"))
        }
        val dateLabel = if (position == nextPosition && hasUpcoming) "PRÓXIMA · $baseDate" else baseDate
        views.setTextViewText(R.id.workout_item_date, dateLabel + workout.time.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty())
        views.setTextViewText(R.id.workout_item_category, workout.category.uppercase(Locale("es", "ES")))
        views.setTextViewText(R.id.workout_item_title, WorkoutPresentation.displayTitle(workout))
        views.setTextViewText(R.id.workout_item_exercises, workout.exercises.ifBlank { "Toca para ver los ejercicios" })

        val fillIn = Intent().putExtra(WorkoutWidget.EXTRA_DATE, scheduled.date.toString())
            .putExtra(WorkoutWidget.EXTRA_TITLE, workout.title)
        views.setOnClickFillInIntent(R.id.workout_item_root, fillIn)
        return views
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = sessions.getOrNull(position)?.let { "${it.date}_${it.workout.time}_${it.workout.title}".hashCode().toLong() } ?: position.toLong()
    override fun hasStableIds() = true

    private fun load() {
        sessions = WorkoutData.timeline(context)
        val now = ZonedDateTime.now()
        nextPosition = sessions.indexOfFirst { item ->
            val time = item.workout.time.takeIf(String::isNotBlank)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            item.date.isAfter(now.toLocalDate()) || (item.date == now.toLocalDate() && (time == null || time.isAfter(now.toLocalTime())))
        }
        hasUpcoming = nextPosition >= 0
        if (!hasUpcoming) nextPosition = sessions.lastIndex
    }
}

package com.ritmo.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale

class WorkoutWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { update(context, manager, it) }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        update(context, manager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) refresh(context)
    }

    companion object {
        const val EXTRA_DATE = "widget_workout_date"
        const val EXTRA_TITLE = "widget_workout_title"
        const val EXTRA_TIME = "widget_workout_time"
        const val EXTRA_CATEGORY = "widget_workout_category"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = (manager.getAppWidgetIds(ComponentName(context, WorkoutWidget::class.java)).toList() +
                manager.getAppWidgetIds(ComponentName(context, WorkoutWideWidget::class.java)).toList()).toIntArray()
            ids.forEach { update(context, manager, it) }
        }

        internal fun update(context: Context, manager: AppWidgetManager, id: Int) {
            val mode = WidgetSizing.mode(context, id)
            val layout = when (mode) {
                WidgetSizeMode.COMPACT -> R.layout.workout_widget_compact
                WidgetSizeMode.WIDE -> R.layout.workout_widget_wide
                WidgetSizeMode.FULL -> R.layout.workout_widget
            }
            val views = RemoteViews(context.packageName, layout)
            val service = Intent(context, WorkoutWidgetService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            service.data = Uri.parse(service.toUri(Intent.URI_INTENT_SCHEME))
            views.setRemoteAdapter(R.id.workout_widget_list, service)
            views.setEmptyView(R.id.workout_widget_list, R.id.workout_widget_empty)

            val items = upcomingWorkouts(context)
            if (items.sessions.isEmpty()) {
                views.setTextViewText(R.id.workout_widget_empty, "Sin sesiones previstas próximamente")
                views.setViewVisibility(R.id.workout_widget_list, android.view.View.GONE)
                views.setViewVisibility(R.id.workout_widget_empty, android.view.View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.workout_widget_list, android.view.View.VISIBLE)
                views.setViewVisibility(R.id.workout_widget_empty, android.view.View.GONE)
                views.setScrollPosition(R.id.workout_widget_list, items.focusPosition)
            }

            // Collection rows supply date/title through fill-in intents, so the template must be mutable.
            // Cancel older immutable templates and use a new identity so an app upgrade cannot reuse one.
            val click = Intent(context, WorkoutActivity::class.java)
                .setAction("com.ritmo.app.action.OPEN_WORKOUT_FROM_WIDGET")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            click.data = Uri.parse("ritmo://widget/workout/$id")
            val open = PendingIntent.getActivity(context, id + 520, click, PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE)
            val home = PendingIntent.getActivity(context, id + 190, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val add = PendingIntent.getActivity(context, id + 220, Intent(context, WorkoutActivity::class.java).putExtra(WorkoutActivity.EXTRA_SHOW_CREATE, true), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_home, home)
            views.setOnClickPendingIntent(R.id.workout_widget_add, add)
            views.setOnClickPendingIntent(R.id.workout_widget_root, open)
            views.setPendingIntentTemplate(R.id.workout_widget_list, open)
            manager.updateAppWidget(id, views)
            manager.notifyAppWidgetViewDataChanged(id, R.id.workout_widget_list)
        }
    }
}

/** Separate picker entry for a horizontal 4×2 training widget. */
class WorkoutWideWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        ids.forEach { WorkoutWidget.update(context, manager, it) }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        WorkoutWidget.update(context, manager, appWidgetId)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) WorkoutWidget.refresh(context)
    }
}

class WorkoutWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = WorkoutWidgetFactory(
        applicationContext,
        intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
    )
}

private data class UpcomingWorkoutItems(
    val sessions: List<ScheduledWorkout>,
    val current: ScheduledWorkout?,
    val previous: ScheduledWorkout?,
    val focusPosition: Int
)

private fun upcomingWorkouts(context: Context): UpcomingWorkoutItems =
    filterUpcomingWorkouts(WorkoutData.timeline(context), ZonedDateTime.now())

private fun filterUpcomingWorkouts(all: List<ScheduledWorkout>, now: ZonedDateTime): UpcomingWorkoutItems {
    fun time(item: ScheduledWorkout) = item.workout.time.takeIf(String::isNotBlank)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    val focus = WorkoutData.timeFocus(all, now)
    val current = focus.current
    val future = all.filter { item ->
        val startTime = time(item)
        item.date.isAfter(now.toLocalDate()) || (item.date == now.toLocalDate() && (startTime == null || startTime.isAfter(now.toLocalTime())))
    }
    val highlighted = focus.highlighted
    if (highlighted == null) return UpcomingWorkoutItems(emptyList(), null, null, -1)
    fun before(item: ScheduledWorkout, anchor: ScheduledWorkout): Boolean =
        item.date.isBefore(anchor.date) || (item.date == anchor.date && item.workout.time.ifBlank { "00:00" } < anchor.workout.time.ifBlank { "00:00" })
    val previous = all.filter { before(it, highlighted) }.maxWithOrNull(compareBy<ScheduledWorkout> { it.date }.thenBy { it.workout.time.ifBlank { "00:00" } })
    val sessions = (listOfNotNull(previous, highlighted) + future.filter { it != highlighted && it != previous }).distinct()
    return UpcomingWorkoutItems(sessions, current, previous, if (previous == null) 0 else 1)
}

private class WorkoutWidgetFactory(private val context: Context, private val appWidgetId: Int) : RemoteViewsService.RemoteViewsFactory {
    private var sessions: List<ScheduledWorkout> = emptyList()
    private var mode = WidgetSizeMode.FULL
    private var nextPosition = -1
    private var hasUpcoming = false
    private var currentWorkout: ScheduledWorkout? = null
    private var previousWorkout: ScheduledWorkout? = null

    override fun onCreate() = load()
    override fun onDataSetChanged() = load()
    override fun onDestroy() { sessions = emptyList() }
    override fun getCount() = sessions.size

    override fun getViewAt(position: Int): RemoteViews? {
        val scheduled = sessions.getOrNull(position) ?: return null
        val workout = scheduled.workout
        val itemLayout = when (mode) {
            WidgetSizeMode.COMPACT -> R.layout.workout_widget_item_compact
            WidgetSizeMode.WIDE -> R.layout.workout_widget_item_wide
            WidgetSizeMode.FULL -> R.layout.workout_widget_item
        }
        val views = RemoteViews(context.packageName, itemLayout)
        val isPrevious = scheduled == previousWorkout
        val isNext = position == nextPosition && hasUpcoming
        views.setFloat(R.id.workout_item_root, "setAlpha", if (isNext) 1f else if (isPrevious) 0.42f else 0.62f)
        if (isNext) views.setInt(R.id.workout_item_root, "setBackgroundResource", R.drawable.widget_workout_focus_background)
        val today = LocalDate.now()
        val baseDate = when (scheduled.date) {
            today -> "HOY · ${MenuData.displayDate(scheduled.date)}"
            today.plusDays(1) -> "MAÑANA · ${MenuData.displayDate(scheduled.date)}"
            else -> MenuData.displayDate(scheduled.date).uppercase(Locale("es", "ES"))
        }
        val dateLabel = when {
            isPrevious -> "ANTERIOR · $baseDate"
            scheduled == currentWorkout -> "EN CURSO · $baseDate"
            position == nextPosition && hasUpcoming -> "PRÓXIMA · $baseDate"
            else -> baseDate
        }
        views.setTextViewText(R.id.workout_item_date, dateLabel + workout.time.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty())
        views.setTextViewText(R.id.workout_item_category, workout.category.uppercase(Locale("es", "ES")))
        val completion = PlanCompletion.workout(context, scheduled)
        val statusPrefix = when (completion) { PlanCompletion.DONE -> "✓  "; PlanCompletion.SKIPPED -> "–  "; else -> "" }
        views.setTextViewText(R.id.workout_item_title, statusPrefix + WorkoutPresentation.displayTitle(workout))
        views.setTextViewText(R.id.workout_item_exercises, workout.exercises.ifBlank { "Toca para ver los ejercicios" })

        val fillIn = Intent().putExtra(WorkoutWidget.EXTRA_DATE, scheduled.date.toString())
            .putExtra(WorkoutWidget.EXTRA_TITLE, workout.title)
            .putExtra(WorkoutWidget.EXTRA_TIME, workout.time)
            .putExtra(WorkoutWidget.EXTRA_CATEGORY, workout.category)
        views.setOnClickFillInIntent(R.id.workout_item_root, fillIn)
        views.setOnClickFillInIntent(R.id.workout_item_date, fillIn)
        views.setOnClickFillInIntent(R.id.workout_item_category, fillIn)
        views.setOnClickFillInIntent(R.id.workout_item_title, fillIn)
        views.setOnClickFillInIntent(R.id.workout_item_exercises, fillIn)
        return views
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = sessions.getOrNull(position)?.let { "${it.date}_${it.workout.time}_${it.workout.title}".hashCode().toLong() } ?: position.toLong()
    override fun hasStableIds() = true

    private fun load() {
        mode = WidgetSizing.mode(context, appWidgetId)
        val now = ZonedDateTime.now()
        val all = WorkoutData.timeline(context)
        currentWorkout = all.filter { item ->
            if (item.date != now.toLocalDate()) return@filter false
            val time = item.workout.time.takeIf(String::isNotBlank)?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return@filter false
            val minutes = item.workout.durationMinutes()
            if (minutes <= 0L) return@filter false
            val start = item.date.atTime(time).atZone(now.zone)
            !now.isBefore(start) && now.isBefore(start.plusMinutes(minutes))
        }.maxByOrNull { it.workout.time }
        val upcoming = filterUpcomingWorkouts(all, now)
        sessions = upcoming.sessions
        previousWorkout = upcoming.previous
        nextPosition = if (sessions.isEmpty()) -1 else upcoming.focusPosition
        hasUpcoming = sessions.isNotEmpty()
    }
}

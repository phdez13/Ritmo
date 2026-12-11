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
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class MenuWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { update(context, manager, it) }

    companion object {
        const val EXTRA_MEAL_NAME = "widget_meal_name"
        const val EXTRA_MEAL_DAY = "widget_meal_day"
        const val EXTRA_MEAL_TIME = "widget_meal_time"
        const val EXTRA_MEAL_DATE = "widget_meal_date"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, MenuWidget::class.java))
            ids.forEach { update(context, manager, it) }
        }

        private fun update(context: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(context.packageName, R.layout.menu_widget)
            val service = Intent(context, MenuWidgetService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            service.data = Uri.parse(service.toUri(Intent.URI_INTENT_SCHEME))
            views.setRemoteAdapter(R.id.widget_list, service)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)

            val upcoming = PlanData.history(context).filter { MealMoments.visibleInWidget(context, it.meal.slot) }
            val first = PlanData.nextIndex(upcoming, ZonedDateTime.now()).coerceIn(0, (upcoming.size - 1).coerceAtLeast(0))
            if (upcoming.isEmpty()) views.setTextViewText(R.id.widget_empty, "Sin comidas planificadas para mostrar")
            else views.setScrollPosition(R.id.widget_list, first)

            val open = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val add = PendingIntent.getActivity(context, id + 200, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SHOW_CREATE, true), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_add, add)
            views.setPendingIntentTemplate(R.id.widget_list, open)
            manager.updateAppWidget(id, views)
            manager.notifyAppWidgetViewDataChanged(id, R.id.widget_list)
        }
    }
}

class MenuWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = MenuWidgetFactory(applicationContext)
}

private class MenuWidgetFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {
    private var meals: List<ScheduledMeal> = emptyList()
    private var nextPosition = -1
    private var hasUpcomingMeal = false

    override fun onCreate() = load()
    override fun onDataSetChanged() = load()
    override fun onDestroy() { meals = emptyList() }
    override fun getCount() = meals.size
    override fun getViewAt(position: Int): RemoteViews? {
        val item = meals.getOrNull(position) ?: return null
        val meal = item.meal
        val views = RemoteViews(context.packageName, R.layout.menu_widget_item)
        val today = LocalDate.now()
        val dateLabel = when (item.date) {
            today -> "HOY · ${MenuData.displayDate(item.date)}"
            today.plusDays(1) -> "MAÑANA · ${MenuData.displayDate(item.date)}"
            else -> MenuData.displayDate(item.date).uppercase(Locale("es", "ES"))
        }
        val dayLabel = if (position == nextPosition && hasUpcomingMeal) "PRÓXIMA · $dateLabel" else dateLabel
        views.setTextViewText(R.id.widget_item_date, "$dayLabel · ${meal.time}")
        views.setTextViewText(R.id.widget_item_slot, MealMoments.labelFor(meal.slot).uppercase(Locale("es", "ES")))
        views.setTextViewText(R.id.widget_item_meal, MealPresentation.displayName(meal))
        if (meal.calories.isNotBlank() && MenuData.showKcal(context)) {
            views.setViewVisibility(R.id.widget_item_kcal, android.view.View.VISIBLE)
            views.setTextViewText(R.id.widget_item_kcal, "${meal.calories} kcal")
        } else views.setViewVisibility(R.id.widget_item_kcal, android.view.View.GONE)

        val fillIn = Intent().putExtra(MenuWidget.EXTRA_MEAL_NAME, meal.name)
            .putExtra(MenuWidget.EXTRA_MEAL_DAY, meal.day).putExtra(MenuWidget.EXTRA_MEAL_TIME, meal.time)
            .putExtra(MenuWidget.EXTRA_MEAL_DATE, item.date.toString())
        views.setOnClickFillInIntent(R.id.widget_item_root, fillIn)
        return views
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = meals.getOrNull(position)?.let { "${it.date}_${it.meal.time}_${it.meal.name}".hashCode().toLong() } ?: position.toLong()
    override fun hasStableIds() = true

    private fun load() {
        meals = PlanData.history(context).filter { MealMoments.visibleInWidget(context, it.meal.slot) }
        val now = ZonedDateTime.now()
        nextPosition = meals.indexOfFirst { scheduled ->
            val mealTime = runCatching { java.time.LocalTime.parse(scheduled.meal.time) }.getOrNull()
                ?: return@indexOfFirst false
            scheduled.date.isAfter(now.toLocalDate()) || (scheduled.date == now.toLocalDate() && mealTime.isAfter(now.toLocalTime()))
        }
        hasUpcomingMeal = nextPosition >= 0
        if (!hasUpcomingMeal) nextPosition = meals.lastIndex
    }
}

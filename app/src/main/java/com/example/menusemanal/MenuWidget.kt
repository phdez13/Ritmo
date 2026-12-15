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
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class MenuWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { update(context, manager, it) }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        update(context, manager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) refresh(context)
    }

    companion object {
        const val EXTRA_MEAL_NAME = "widget_meal_name"
        const val EXTRA_MEAL_DAY = "widget_meal_day"
        const val EXTRA_MEAL_TIME = "widget_meal_time"
        const val EXTRA_MEAL_DATE = "widget_meal_date"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = (manager.getAppWidgetIds(ComponentName(context, MenuWidget::class.java)).toList() +
                manager.getAppWidgetIds(ComponentName(context, MenuWideWidget::class.java)).toList()).toIntArray()
            ids.forEach { update(context, manager, it) }
        }

        internal fun update(context: Context, manager: AppWidgetManager, id: Int) {
            val mode = WidgetSizing.mode(context, id)
            val layout = when (mode) {
                WidgetSizeMode.COMPACT -> R.layout.menu_widget_compact
                WidgetSizeMode.WIDE -> R.layout.menu_widget_wide
                WidgetSizeMode.FULL -> R.layout.menu_widget
            }
            val views = RemoteViews(context.packageName, layout)
            val service = Intent(context, MenuWidgetService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            service.data = Uri.parse(service.toUri(Intent.URI_INTENT_SCHEME))
            views.setRemoteAdapter(R.id.widget_list, service)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)

            val upcoming = filterUpcomingMeals(PlanData.history(context).filter { MealMoments.visibleInWidget(context, it.meal.slot) }, ZonedDateTime.now())
            if (upcoming.meals.isEmpty()) {
                views.setTextViewText(R.id.widget_empty, "Sin comidas planificadas próximamente")
                views.setViewVisibility(R.id.widget_list, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_empty, android.view.View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_list, android.view.View.VISIBLE)
                views.setViewVisibility(R.id.widget_empty, android.view.View.GONE)
                views.setScrollPosition(R.id.widget_list, upcoming.focusPosition)
            }

            // Collection rows supply date/title through fill-in intents, so the template must be mutable.
            // Change the identity as well as cancelling old templates after an upgrade.
            val click = Intent(context, MainActivity::class.java)
                .setAction("com.ritmo.app.action.OPEN_MEAL_FROM_WIDGET")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            click.data = Uri.parse("ritmo://widget/menu/$id")
            val open = PendingIntent.getActivity(context, id + 500, click, PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE)
            val home = PendingIntent.getActivity(context, id + 180, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val add = PendingIntent.getActivity(context, id + 200, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SHOW_CREATE, true), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_home, home)
            views.setOnClickPendingIntent(R.id.widget_add, add)
            views.setOnClickPendingIntent(R.id.widget_root, open)
            views.setPendingIntentTemplate(R.id.widget_list, open)
            manager.updateAppWidget(id, views)
            manager.notifyAppWidgetViewDataChanged(id, R.id.widget_list)
        }
    }
}

/** Separate picker entry for a horizontal 4×2 menu widget. */
class MenuWideWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        ids.forEach { MenuWidget.update(context, manager, it) }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        MenuWidget.update(context, manager, appWidgetId)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) MenuWidget.refresh(context)
    }
}

class MenuWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = MenuWidgetFactory(
        applicationContext,
        intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
    )
}

private data class UpcomingMealItems(
    val meals: List<ScheduledMeal>,
    val current: ScheduledMeal?,
    val previous: ScheduledMeal?,
    val focusPosition: Int
)

private fun filterUpcomingMeals(visible: List<ScheduledMeal>, now: ZonedDateTime): UpcomingMealItems {
    val focus = PlanData.mealTimeFocus(visible, now)
    val current = focus.current
    val future = visible.filter { item ->
        val time = runCatching { java.time.LocalTime.parse(item.meal.time) }.getOrNull() ?: return@filter false
        item.date.isAfter(now.toLocalDate()) || (item.date == now.toLocalDate() && time.isAfter(now.toLocalTime()))
    }
    val highlighted = focus.highlighted
    if (highlighted == null) return UpcomingMealItems(emptyList(), null, null, -1)
    fun before(item: ScheduledMeal, anchor: ScheduledMeal): Boolean =
        item.date.isBefore(anchor.date) || (item.date == anchor.date && item.meal.time < anchor.meal.time)
    val previous = visible.filter { before(it, highlighted) }.maxWithOrNull(compareBy<ScheduledMeal> { it.date }.thenBy { it.meal.time })
    val meals = (listOfNotNull(previous, highlighted) + future.filter { it != highlighted && it != previous }).distinct()
    return UpcomingMealItems(meals, current, previous, if (previous == null) 0 else 1)
}

private class MenuWidgetFactory(private val context: Context, private val appWidgetId: Int) : RemoteViewsService.RemoteViewsFactory {
    private var meals: List<ScheduledMeal> = emptyList()
    private var mode = WidgetSizeMode.FULL
    private var nextPosition = -1
    private var hasUpcomingMeal = false
    private var currentMeal: ScheduledMeal? = null
    private var previousMeal: ScheduledMeal? = null

    override fun onCreate() = load()
    override fun onDataSetChanged() = load()
    override fun onDestroy() { meals = emptyList() }
    override fun getCount() = meals.size
    override fun getViewAt(position: Int): RemoteViews? {
        val item = meals.getOrNull(position) ?: return null
        val meal = item.meal
        val itemLayout = when (mode) {
            WidgetSizeMode.COMPACT -> R.layout.menu_widget_item_compact
            WidgetSizeMode.WIDE -> R.layout.menu_widget_item_wide
            WidgetSizeMode.FULL -> R.layout.menu_widget_item
        }
        val views = RemoteViews(context.packageName, itemLayout)
        val isPrevious = item == previousMeal
        val isNext = position == nextPosition && hasUpcomingMeal
        views.setFloat(R.id.widget_item_root, "setAlpha", if (isNext) 1f else if (isPrevious) 0.42f else 0.62f)
        if (isNext) views.setInt(R.id.widget_item_root, "setBackgroundResource", R.drawable.widget_meal_focus_background)
        val today = LocalDate.now()
        val dateLabel = when (item.date) {
            today -> "HOY · ${MenuData.displayDate(item.date)}"
            today.plusDays(1) -> "MAÑANA · ${MenuData.displayDate(item.date)}"
            else -> MenuData.displayDate(item.date).uppercase(Locale("es", "ES"))
        }
        val dayLabel = when {
            isPrevious -> "ANTERIOR · $dateLabel"
            item == currentMeal -> "EN CURSO · $dateLabel"
            position == nextPosition && hasUpcomingMeal -> "PRÓXIMA · $dateLabel"
            else -> dateLabel
        }
        views.setTextViewText(R.id.widget_item_date, "$dayLabel · ${meal.time}")
        views.setTextViewText(R.id.widget_item_slot, MealMoments.labelFor(meal.slot).uppercase(Locale("es", "ES")))
        val completion = PlanCompletion.meal(context, item)
        val statusPrefix = when (completion) { PlanCompletion.DONE -> "✓  "; PlanCompletion.SKIPPED -> "–  "; else -> "" }
        views.setTextViewText(R.id.widget_item_meal, statusPrefix + MealPresentation.displayName(meal))
        if (meal.calories.isNotBlank() && MenuData.showKcal(context)) {
            views.setViewVisibility(R.id.widget_item_kcal, android.view.View.VISIBLE)
            views.setTextViewText(R.id.widget_item_kcal, "${meal.calories} kcal")
        } else views.setViewVisibility(R.id.widget_item_kcal, android.view.View.GONE)

        val fillIn = Intent().putExtra(MenuWidget.EXTRA_MEAL_NAME, meal.name)
            .putExtra(MenuWidget.EXTRA_MEAL_DAY, meal.day).putExtra(MenuWidget.EXTRA_MEAL_TIME, meal.time)
            .putExtra(MenuWidget.EXTRA_MEAL_DATE, item.date.toString())
        views.setOnClickFillInIntent(R.id.widget_item_root, fillIn)
        // Some launchers route clicks from child text views separately from the row root.
        views.setOnClickFillInIntent(R.id.widget_item_date, fillIn)
        views.setOnClickFillInIntent(R.id.widget_item_slot, fillIn)
        views.setOnClickFillInIntent(R.id.widget_item_meal, fillIn)
        views.setOnClickFillInIntent(R.id.widget_item_kcal, fillIn)
        return views
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = meals.getOrNull(position)?.let { "${it.date}_${it.meal.time}_${it.meal.name}".hashCode().toLong() } ?: position.toLong()
    override fun hasStableIds() = true

    private fun load() {
        mode = WidgetSizing.mode(context, appWidgetId)
        val now = ZonedDateTime.now()
        val full = PlanData.history(context).filter { MealMoments.visibleInWidget(context, it.meal.slot) }
        val upcoming = filterUpcomingMeals(full, now)
        currentMeal = upcoming.current
        previousMeal = upcoming.previous
        meals = upcoming.meals
        nextPosition = if (meals.isEmpty()) -1 else upcoming.focusPosition
        hasUpcomingMeal = meals.isNotEmpty()
    }
}

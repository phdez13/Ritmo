package com.ritmo.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Date-specific planned meals. Existing weekday-only menus are migrated once into calendar dates. */
object PlanData {
    private const val PREFS = "dated_meal_plans"
    private const val KEY = "plans"
    private const val MIGRATED = "legacy_week_migrated"

    @Synchronized
    fun day(context: Context, date: LocalDate): List<Meal> {
        ensureMigrated(context)
        return readPlans(context).optJSONArray(date.toString())?.let(::decodeMeals).orEmpty()
    }

    @Synchronized
    fun saveDay(context: Context, date: LocalDate, meals: List<Meal>) {
        ensureMigrated(context)
        val plans = readPlans(context)
        plans.put(date.toString(), encodeMeals(meals.map { it.copy(day = date.dayOfWeek.value) }))
        writePlans(context, plans)
        changed(context)
    }

    @Synchronized
    fun saveWeek(context: Context, monday: LocalDate, meals: List<Meal>) {
        ensureMigrated(context)
        val start = monday.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val plans = readPlans(context)
        for (offset in 0..6) {
            val date = start.plusDays(offset.toLong())
            val forDate = meals.filter { it.day == offset + 1 }.map { meal ->
                meal.copy(day = date.dayOfWeek.value, slot = meal.slot.ifBlank { MealMoments.infer(meal.name, meal.time) })
            }
            plans.put(date.toString(), encodeMeals(forDate))
        }
        writePlans(context, plans)
        changed(context)
    }

    @Synchronized
    fun updateDefaultTime(context: Context, slot: String, newTime: String) {
        ensureMigrated(context)
        val plans = readPlans(context)
        val keys = plans.keys()
        val now = java.time.ZonedDateTime.now()
        while (keys.hasNext()) {
            val key = keys.next()
            val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: continue
            val existing = decodeMeals(plans.optJSONArray(key))
            val updated = existing.map { meal ->
                val oldTime = runCatching { java.time.LocalTime.parse(meal.time) }.getOrNull()
                val stillFuture = date.isAfter(now.toLocalDate()) || (date == now.toLocalDate() && oldTime?.isAfter(now.toLocalTime()) == true)
                if (meal.slot == slot && !meal.timeExplicit && stillFuture) meal.copy(time = newTime) else meal
            }
            if (updated != existing) plans.put(key, encodeMeals(updated))
        }
        writePlans(context, plans)
        changed(context)
    }

    fun history(context: Context): List<ScheduledMeal> {
        ensureMigrated(context)
        val result = mutableListOf<ScheduledMeal>()
        val plans = readPlans(context)
        val keys = plans.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: continue
            decodeMeals(plans.optJSONArray(key)).forEach { result += ScheduledMeal(it, date) }
        }
        return result.sortedWith(compareBy<ScheduledMeal> { it.date }.thenBy { it.meal.time })
    }

    fun hasMeals(context: Context, date: LocalDate) = day(context, date).isNotEmpty()

    fun hasPlans(context: Context, from: LocalDate, through: LocalDate): Set<LocalDate> =
        history(context).asSequence().map { it.date }.filter { it >= from && it <= through }.toSet()

    /** Shared focus rule for the home screen and widget: current for one hour, otherwise next future meal. */
    fun mealTimeFocus(items: List<ScheduledMeal>, now: java.time.ZonedDateTime = java.time.ZonedDateTime.now()): MealTimeFocus {
        fun time(item: ScheduledMeal) = runCatching { java.time.LocalTime.parse(item.meal.time) }.getOrNull()
        val current = items.asSequence().filter { it.date == now.toLocalDate() }.filter { item ->
            val mealTime = time(item) ?: return@filter false
            val start = item.date.atTime(mealTime).atZone(now.zone)
            !now.isBefore(start) && now.isBefore(start.plusMinutes(60))
        }.maxByOrNull { it.meal.time }
        val next = items.asSequence().filter { item ->
            val mealTime = time(item) ?: return@filter false
            item.date.isAfter(now.toLocalDate()) || (item.date == now.toLocalDate() && mealTime.isAfter(now.toLocalTime()))
        }.minWithOrNull(compareBy<ScheduledMeal> { it.date }.thenBy { it.meal.time })
        return MealTimeFocus(current, next)
    }

    fun nextIndex(items: List<ScheduledMeal>, now: java.time.ZonedDateTime = java.time.ZonedDateTime.now()): Int =
        items.indexOfFirst { item ->
            val time = runCatching { java.time.LocalTime.parse(item.meal.time) }.getOrNull() ?: return@indexOfFirst false
            item.date.isAfter(now.toLocalDate()) || (item.date == now.toLocalDate() && time.isAfter(now.toLocalTime()))
        }.takeIf { it >= 0 } ?: items.lastIndex.coerceAtLeast(0)

    private fun ensureMigrated(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(MIGRATED, false)) return
        synchronized(this) {
            if (prefs.getBoolean(MIGRATED, false)) return
            val legacy = MenuData.all(context)
            if (legacy.isNotEmpty()) {
                val plans = readPlans(context)
                val baseWeek = MenuData.weekStart(context)
                (0..6).map { baseWeek.plusDays(it.toLong()) }.forEach { date ->
                    if (!plans.has(date.toString())) {
                        plans.put(date.toString(), encodeMeals(legacy.filter { it.day == date.dayOfWeek.value }))
                    }
                }
                writePlans(context, plans)
            }
            prefs.edit().putBoolean(MIGRATED, true).apply()
        }
    }

    private fun changed(context: Context) {
        MenuWidget.refresh(context)
        MealReminderScheduler.scheduleNext(context)
    }

    private fun readPlans(context: Context) = runCatching {
        JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "{}") ?: "{}")
    }.getOrDefault(JSONObject())

    private fun writePlans(context: Context, plans: JSONObject) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, plans.toString()).apply()
    }

    private fun encodeMeals(meals: List<Meal>) = JSONArray().apply {
        meals.forEach { meal ->
            put(JSONObject().put("day", meal.day).put("time", meal.time).put("name", meal.name)
                .put("ingredients", meal.ingredients).put("calories", meal.calories)
                .put("slot", meal.slot.ifBlank { MealMoments.infer(meal.name, meal.time) })
                .put("time_explicit", meal.timeExplicit).put("link", meal.link).put("description", meal.description))
        }
    }

    private fun decodeMeals(array: JSONArray?): List<Meal> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name")
            val time = item.optString("time", "14:00")
            Meal(item.optInt("day", 1), time, name, item.optString("ingredients"), item.optString("calories"),
                item.optString("slot").ifBlank { MealMoments.infer(name, time) }, item.optBoolean("time_explicit", true), item.optString("link"), item.optString("description"))
        }
    }
}

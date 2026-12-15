package com.ritmo.app

import android.content.Context
import android.util.Base64

/** Completion is kept separately from the plan so edits/imports never rewrite planned content. */
object PlanCompletion {
    const val PENDING = "pending"
    const val DONE = "done"
    const val SKIPPED = "skipped"
    private const val PREFS = "plan_completion"

    fun meal(context: Context, item: ScheduledMeal): String = get(context, key("meal", item.date.toString(), item.meal.slot, item.meal.time, item.meal.name))
    fun workout(context: Context, item: ScheduledWorkout): String = get(context, key("workout", item.date.toString(), item.workout.time, item.workout.category, item.workout.title))

    fun setMeal(context: Context, item: ScheduledMeal, status: String) = set(context, key("meal", item.date.toString(), item.meal.slot, item.meal.time, item.meal.name), status)
    fun setWorkout(context: Context, item: ScheduledWorkout, status: String) = set(context, key("workout", item.date.toString(), item.workout.time, item.workout.category, item.workout.title), status)

    private fun get(context: Context, key: String) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, PENDING) ?: PENDING

    private fun set(context: Context, key: String, status: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (status == PENDING) prefs.edit().remove(key).apply() else prefs.edit().putString(key, status).apply()
        MenuWidget.refresh(context)
        WorkoutWidget.refresh(context)
    }

    private fun key(vararg parts: String): String = Base64.encodeToString(parts.joinToString("\u001f").toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

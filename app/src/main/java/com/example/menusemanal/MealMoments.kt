package com.ritmo.app

import android.content.Context
import java.text.Normalizer

data class MealMoment(val id: String, val label: String, val defaultTime: String)

object MealMoments {
    val all = listOf(
        MealMoment("breakfast", "Desayuno", "09:00"),
        MealMoment("mid_morning", "Media mañana", "11:00"),
        MealMoment("lunch", "Comida", "14:00"),
        MealMoment("snack", "Merienda", "18:00"),
        MealMoment("dinner", "Cena", "21:00")
    )
    private const val PREFS = "meal_moments"

    fun normalizedId(value: String): String {
        val text = normalize(value)
        return when {
            text.contains("desay") || text.contains("breakfast") -> "breakfast"
            text.contains("media manana") || text.contains("tentempie") || text.contains("morning") -> "mid_morning"
            text.contains("comida") || text.contains("almuerzo") || text.contains("lunch") -> "lunch"
            text.contains("merienda") || text.contains("snack") -> "snack"
            text.contains("cena") || text.contains("dinner") -> "dinner"
            else -> ""
        }
    }

    fun fromId(id: String) = all.firstOrNull { it.id == id } ?: all[2]
    fun labelFor(id: String) = fromId(id).label

    fun infer(name: String, time: String): String {
        val byName = normalizedId(name)
        if (byName.isNotBlank()) return byName
        val hour = time.substringBefore(':').toIntOrNull() ?: return "lunch"
        return when (hour) {
            in 5..9 -> "breakfast"
            in 10..12 -> "mid_morning"
            in 13..16 -> "lunch"
            in 17..19 -> "snack"
            else -> "dinner"
        }
    }

    fun time(context: Context, id: String): String {
        val moment = fromId(id)
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("time_${moment.id}", moment.defaultTime) ?: moment.defaultTime
    }

    fun setTime(context: Context, id: String, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("time_${fromId(id).id}", value).apply()
    }

    fun visibleInWidget(context: Context, id: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("widget_${fromId(id).id}", true)

    fun setVisibleInWidget(context: Context, id: String, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("widget_${fromId(id).id}", value).apply()
    }

    fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase().trim()
}

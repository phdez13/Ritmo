package com.ritmo.app

import java.text.Normalizer

/** One training label rule is shared by the calendar, cards and widget. */
object WorkoutPresentation {
    fun displayTitle(workout: Workout): String {
        val rawTitle = workout.title.trim()
        if (normalize(rawTitle) == normalize(workout.category)) return "Sesión planificada"
        val category = Regex("^${Regex.escape(workout.category.trim())}\\s*[·:–—-]\\s*", RegexOption.IGNORE_CASE)
        return category.replace(rawTitle, "").ifBlank { "Sesión planificada" }
    }

    fun exercisePreview(workout: Workout, maxLines: Int = 2): String {
        val title = normalize(displayTitle(workout))
        val category = normalize(workout.category)
        val lines = workout.exercises.lineSequence().map(String::trim).filter(String::isNotBlank)
            .filter { normalize(it) != title && normalize(it) != category }.toList()
        if (lines.isEmpty()) return "Toca para ver los ejercicios"
        val shown = lines.take(maxLines).joinToString("  •  ")
        return if (lines.size > maxLines) "$shown  •  +${lines.size - maxLines}" else shown
    }

    private fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase().replace(Regex("[^a-z0-9]+"), "")
}

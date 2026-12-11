package com.ritmo.app

import java.text.Normalizer

/** Shared meal labels keep the app cards and home-screen widget in sync. */
object MealPresentation {
    fun displayName(meal: Meal): String {
        val label = MealMoments.labelFor(meal.slot)
        val rawName = meal.name.trim()
        if (comparable(rawName) == comparable(label)) return "Comida planificada"
        val category = Regex(
            "^${Regex.escape(label)}\\s*[·:–—-]\\s*",
            RegexOption.IGNORE_CASE
        )
        return category.replace(rawName, "").ifBlank { "Comida planificada" }
    }

    fun descriptionIsDuplicate(meal: Meal): Boolean =
        comparable(displayName(meal)) == comparable(meal.ingredients)

    private fun comparable(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "")
}

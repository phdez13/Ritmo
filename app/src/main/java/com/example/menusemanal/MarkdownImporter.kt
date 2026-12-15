package com.ritmo.app

import java.text.Normalizer

/** Small, intentionally explicit Markdown contract for copy/paste from ChatGPT. */
object MarkdownImporter {
    private val dayNames = MenuData.days
    private val mealHeader = Regex("^###\\s+(?:(\\d{1,2}:\\d{2})\\s*[|｜]\\s*)?(.+)$")
    private val calories = Regex("(?i)(?:calor[ií]as(?:_kcal)?|kcal)\\s*[:|]?\\s*(?:≈|~|aprox(?:imadamente)?\\.?\\s*)?(\\d{2,4})")

    fun meals(text: String): List<Meal> {
        val result = mutableListOf<Meal>()
        var day = 0
        var time = ""
        var headingName = ""
        var name = ""
        var link = ""
        var description = ""
        val ingredients = mutableListOf<String>()
        var inHtmlComment = false

        fun finish() {
            if (headingName.isBlank()) return
            if (day == 0) throw IllegalArgumentException("Pon cada comida debajo de un encabezado de día, por ejemplo «## Lunes».")
            val storedName = name.ifBlank { headingName }
            val joined = ingredients.joinToString("\n").trim()
            val calorieMatch = calories.findAll(joined).lastOrNull()
            val kcal = calorieMatch?.let {
                val prefix = it.value.substringBefore(it.groupValues[1])
                (if (prefix.contains("≈") || prefix.contains("~") || prefix.contains("aprox", true)) "≈" else "") + it.groupValues[1]
            }.orEmpty()
            val cleanIngredients = joined.lineSequence().filterNot { calories.containsMatchIn(it) }.joinToString("\n").trim()
            val slot = MealMoments.normalizedId(headingName).ifBlank { MealMoments.infer(storedName, time) }
            result.add(Meal(day, time, storedName, cleanIngredients, kcal, slot, time.isNotBlank(), link, description.trim()))
            headingName = ""
            name = ""
            link = ""
            description = ""
            ingredients.clear()
        }

        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("```").removeSuffix("```").trim()
            if (inHtmlComment) {
                if (line.contains("-->")) inHtmlComment = false
                return@forEach
            }
            if (line.startsWith("<!--")) {
                inHtmlComment = !line.contains("-->")
                return@forEach
            }
            if (line.isBlank() || line.startsWith("# ")) return@forEach
            if (line.startsWith("## ")) {
                finish()
                val value = line.removePrefix("## ").trim().trimEnd(':')
                val found = dayNames.indexOfFirst { normalize(it) == normalize(value) }
                if (found >= 0) day = found + 1
                return@forEach
            }
            val match = mealHeader.matchEntire(line)
            if (match != null) {
                finish()
                val rawTime = match.groupValues[1]
                if (rawTime.isNotBlank()) {
                    val parts = rawTime.split(':')
                    val hour = parts[0].toIntOrNull() ?: -1
                    val minute = parts[1].toIntOrNull() ?: -1
                    if (hour !in 0..23 || minute !in 0..59) throw IllegalArgumentException("Hora no válida: «$rawTime». Usa HH:mm.")
                    time = "%02d:%02d".format(hour, minute)
                } else time = ""
                headingName = match.groupValues[2].trim()
                return@forEach
            }
            if (headingName.isBlank()) return@forEach
            val value = line.removePrefix("-").removePrefix("*").trim().replace("**", "")
            when {
                value.startsWith("Plato:", true) -> name = value.substringAfter(':').trim()
                value.startsWith("Descripción:", true) || value.startsWith("Descripcion:", true) -> description = value.substringAfter(':').trim()
                value.startsWith("Cantidades:", true) -> ingredients.add(value.substringAfter(':').trim())
                value.startsWith("Ingredientes:", true) -> ingredients.add(value.substringAfter(':').trim())
                value.startsWith("Enlace:", true) || value.startsWith("Receta:", true) || value.startsWith("URL:", true) -> link = value.substringAfter(':').trim().removePrefix("[").substringBefore("](").trimEnd(')')
                else -> ingredients.add(value)
            }
        }
        finish()
        if (result.isEmpty()) throw IllegalArgumentException("No encuentro comidas. Usa un encabezado «## Lunes» y comidas «### 08:00 | Desayuno».")
        return result
    }

    fun workouts(text: String): List<Workout> {
        val result = mutableListOf<Workout>()
        var day = 0
        var category = ""
        var title = ""
        var time = ""
        val exercises = mutableListOf<String>()
        var duration = ""
        var intensity = ""
        var warmUp = ""
        var coolDown = ""
        var notes = ""
        var inHtmlComment = false

        fun finish() {
            if (title.isBlank()) return
            if (day == 0) throw IllegalArgumentException("Pon cada sesión debajo de un encabezado de día, por ejemplo «## Lunes».")
            result.add(Workout(day, category.ifBlank { "Entrenamiento" }, title, exercises.joinToString("\n"), time, duration, intensity, warmUp, coolDown, notes))
            category = ""
            title = ""
            time = ""
            exercises.clear()
            duration = ""; intensity = ""; warmUp = ""; coolDown = ""; notes = ""
        }

        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("```").removeSuffix("```").trim()
            if (inHtmlComment) {
                if (line.contains("-->")) inHtmlComment = false
                return@forEach
            }
            if (line.startsWith("<!--")) {
                inHtmlComment = !line.contains("-->")
                return@forEach
            }
            if (line.isBlank() || line.startsWith("# ")) return@forEach
            if (line.startsWith("## ")) {
                finish()
                val heading = line.removePrefix("## ").trim()
                val dayPart = heading.substringBefore('|').substringBefore('·').trim().trimEnd(':')
                val found = dayNames.indexOfFirst { normalize(it) == normalize(dayPart) }
                if (found >= 0) day = found + 1
                return@forEach
            }
            if (line.startsWith("### ")) {
                finish()
                val heading = line.removePrefix("### ").trim()
                val parts = heading.split('|').map(String::trim)
                val hasTime = parts.firstOrNull()?.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")) == true
                if (hasTime) {
                    time = parts[0]
                    category = parts.getOrNull(1).orEmpty()
                    title = parts.drop(2).joinToString(" | ").trim()
                } else {
                    category = parts.firstOrNull().orEmpty()
                    title = parts.drop(1).joinToString(" | ").trim()
                }
                if (title.isBlank()) {
                    title = category.ifBlank { "Sesión" }
                    category = "Entrenamiento"
                }
                if (category.isBlank()) category = "Entrenamiento"
                return@forEach
            }
            if (title.isNotBlank()) {
                val exercise = line.removePrefix("-").removePrefix("*").trim()
                val label = exercise.substringBefore(':').trim().lowercase()
                val value = exercise.substringAfter(':', "").trim()
                when (normalize(label)) {
                    "duracion", "duration" -> duration = value
                    "intensidad", "rpe", "intensity" -> intensity = value
                    "calentamiento", "warm up", "warm-up" -> warmUp = value
                    "vuelta a la calma", "enfriamiento", "cool down", "cool-down" -> coolDown = value
                    "objetivo", "notas", "notes" -> notes = value
                    "ejercicios", "exercises" -> Unit
                    else -> if (exercise.isNotBlank()) exercises.add(exercise)
                }
            }
        }
        finish()
        if (result.isEmpty()) throw IllegalArgumentException("No encuentro sesiones. Usa «## Lunes» y «### Gimnasio | Pierna».")
        return result
    }

    private fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").trim().lowercase()
}

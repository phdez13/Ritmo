package com.ritmo.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.LocalDate
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import java.time.format.DateTimeFormatter

data class Meal(val day: Int, val time: String, val name: String, val ingredients: String, val calories: String, val slot: String = "", val timeExplicit: Boolean = true, val link: String = "")
data class ScheduledMeal(val meal: Meal, val date: LocalDate)

object MenuData {
    val days = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")
    private const val PREFS = "weekly_menu"
    private const val KEY = "meals"
    private const val SETTINGS = "user_settings"
    private const val WEEK_START = "week_start"
    private const val SHOW_KCAL = "show_kcal"
    private const val SERVING_LABEL = "serving_label"
    private const val DEFAULT_MEAL_TIME = "default_meal_time"

    fun weekStart(context: Context): LocalDate {
        val raw = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getString(WEEK_START, null)
        return runCatching { raw?.let(LocalDate::parse) }.getOrNull()
            ?: LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }

    fun setWeekStart(context: Context, date: LocalDate) {
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit().putString(WEEK_START, monday.toString()).apply()
        MenuWidget.refresh(context)
    }

    fun showKcal(context: Context) = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getBoolean(SHOW_KCAL, true)
    fun setShowKcal(context: Context, value: Boolean) { context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit().putBoolean(SHOW_KCAL, value).apply(); MenuWidget.refresh(context) }
    fun servingLabel(context: Context) = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getString(SERVING_LABEL, "Mi ración") ?: "Mi ración"
    fun setServingLabel(context: Context, value: String) { context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit().putString(SERVING_LABEL, value).apply() }
    fun defaultMealTime(context: Context) = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getString(DEFAULT_MEAL_TIME, "14:00") ?: "14:00"
    fun setDefaultMealTime(context: Context, value: String) { context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit().putString(DEFAULT_MEAL_TIME, value).apply() }

    fun importedWeekStart(raw: String): LocalDate? {
        val iso = Regex("(?im)^\\s*(?:Semana del|Semana que empieza|Inicio de semana)\\s*:\\s*(\\d{4}-\\d{2}-\\d{2})\\s*$").find(raw)?.groupValues?.get(1)
            ?: Regex("(?im)^\\s*Semana del\\s*:\\s*(\\d{1,2})/(\\d{1,2})/(\\d{4})\\s*$").find(raw)?.let { "${it.groupValues[3]}-${it.groupValues[2].padStart(2, '0')}-${it.groupValues[1].padStart(2, '0')}" }
        return runCatching { iso?.let(LocalDate::parse) }.getOrNull()
    }

    fun importedServing(raw: String): String? = Regex("(?im)^\\s*(?:Ración|Racion|Porción|Porcion)\\s*:\\s*(.+?)\\s*$")
        .find(raw)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }

    fun templateMarkdown(serving: String = "Mi ración") = """# Menú semanal
Semana del: ${LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))}
Ración: $serving

<!-- En cada día añade una sección por comida con este formato:
### 08:00 | Desayuno
- También puedes usar solo "### Desayuno" para aplicar la hora de Ajustes.
- Plato: nombre del plato
- Cantidades: alimento y cantidad por ración (g, ml, unidades)
- Calorías: 400 kcal
Repite para cada comida. Puedes omitir cantidades o calorías desconocidas. -->

## Lunes
## Martes
## Miércoles
## Jueves
## Viernes
## Sábado
## Domingo
""".trimIndent()

    fun all(context: Context): MutableList<Meal> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            MutableList(array.length()) { i ->
                val o = array.getJSONObject(i)
                val name = o.optString("name")
                val time = o.optString("time", "14:00")
                Meal(o.optInt("day", 1), time, name, o.optString("ingredients"), o.optString("calories"), o.optString("slot").ifBlank { MealMoments.infer(name, time) }, o.optBoolean("time_explicit", true), o.optString("link"))
            }
        } catch (_: Exception) { mutableListOf() }
    }

    fun save(context: Context, meals: List<Meal>) {
        val array = JSONArray()
        meals.forEach { m -> array.put(JSONObject().put("day", m.day).put("time", m.time).put("name", m.name).put("ingredients", m.ingredients).put("calories", m.calories).put("slot", m.slot.ifBlank { MealMoments.infer(m.name, m.time) }).put("time_explicit", m.timeExplicit).put("link", m.link)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
        context.getSharedPreferences("menu_widget_browse", Context.MODE_PRIVATE).edit().clear().apply()
        MenuWidget.refresh(context)
    }

    /** Parses the documented ChatGPT import format without changing the saved menu. */
    fun parseImport(raw: String): List<Meal> {
        if (!raw.trimStart().startsWith("{")) return MarkdownImporter.meals(raw)
        val root = try { JSONObject(raw) } catch (e: Exception) {
            throw IllegalArgumentException("El texto no es JSON válido: ${e.message ?: "revisa las comillas y las llaves"}")
        }
        val week = root.optJSONArray("semana")
            ?: throw IllegalArgumentException("Falta la lista «semana» en el JSON.")
        val result = mutableListOf<Meal>()
        for (dayIndex in 0 until week.length()) {
            val dayObject = week.optJSONObject(dayIndex)
                ?: throw IllegalArgumentException("El elemento ${dayIndex + 1} de «semana» debe ser un objeto.")
            val dayName = dayObject.optString("dia").trim()
            val day = days.indexOfFirst { it.equals(dayName, ignoreCase = true) || it.removeAccents().equals(dayName.removeAccents(), ignoreCase = true) }
            if (day < 0) throw IllegalArgumentException("Día no reconocido: «$dayName». Usa lunes, martes, miércoles, jueves, viernes, sábado o domingo.")
            val meals = dayObject.optJSONArray("comidas")
                ?: throw IllegalArgumentException("Falta «comidas» para ${days[day]}.")
            for (mealIndex in 0 until meals.length()) {
                val item = meals.optJSONObject(mealIndex)
                    ?: throw IllegalArgumentException("Una comida de ${days[day]} no tiene el formato esperado.")
                val name = item.optString("plato").trim()
                if (name.isBlank()) throw IllegalArgumentException("Hay una comida sin «plato» en ${days[day]}.")
                val slotName = item.optString("momento", item.optString("tipo_comida", item.optString("tipo", ""))).trim()
                val slot = MealMoments.normalizedId(slotName).ifBlank { MealMoments.infer(name, item.optString("hora")) }
                val time = item.optString("hora", "").trim()
                if (time.isNotBlank() && !time.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d"))) {
                    throw IllegalArgumentException("La hora «$time» de «$name» debe tener formato HH:mm, por ejemplo 13:30.")
                }
                val ingredientsArray = item.optJSONArray("ingredientes")
                val ingredients = if (ingredientsArray == null) "" else (0 until ingredientsArray.length()).mapNotNull { i ->
                    ingredientsArray.optString(i).trim().takeIf { it.isNotBlank() }
                }.joinToString("\n")
                val caloriesValue = item.opt("calorias_kcal")
                val calories = when (caloriesValue) {
                    null, JSONObject.NULL -> ""
                    is Number -> caloriesValue.toInt().toString()
                    else -> caloriesValue.toString().trim().removeSuffix(" kcal").removeSuffix("kcal").trim()
                }
                if (calories.isNotBlank() && calories.toIntOrNull() == null) {
                    throw IllegalArgumentException("Las calorías de «$name» deben ser un número entero, por ejemplo 520.")
                }
                result.add(Meal(day + 1, time, name, ingredients, calories, slot, time.isNotBlank(), item.optString("enlace", item.optString("url", item.optString("receta_url"))).trim()))
            }
        }
        if (result.isEmpty()) throw IllegalArgumentException("No se encontraron comidas para importar.")
        return result
    }

    fun withDefaultTimes(context: Context, meals: List<Meal>) = meals.map { meal ->
        val slot = meal.slot.ifBlank { MealMoments.infer(meal.name, meal.time) }
        val time = meal.time.takeIf { it.isNotBlank() } ?: MealMoments.time(context, slot)
        meal.copy(time = time, slot = slot, timeExplicit = meal.timeExplicit && meal.time.isNotBlank())
    }

    fun next(context: Context): Meal? {
        val items = timeline(context)
        return items.getOrNull(nextIndex(items))?.meal
    }

    fun timeline(context: Context): List<ScheduledMeal> = PlanData.history(context)

    fun nextIndex(items: List<ScheduledMeal>): Int = PlanData.nextIndex(items)

    fun displayDate(date: LocalDate) = date.format(DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale("es", "ES")))
}

private fun String.removeAccents(): String = java.text.Normalizer.normalize(this, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

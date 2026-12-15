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

data class Meal(val day: Int, val time: String, val name: String, val ingredients: String, val calories: String, val slot: String = "", val timeExplicit: Boolean = true, val link: String = "", val description: String = "")
data class ScheduledMeal(val meal: Meal, val date: LocalDate)
data class MealTimeFocus(val current: ScheduledMeal?, val next: ScheduledMeal?) {
    val highlighted: ScheduledMeal? get() = current ?: next
}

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
        runCatching { iso?.let(LocalDate::parse) }.getOrNull()?.let { return it }

        // Nutritionist PDFs commonly put the date range only in the title, e.g. "Menú semanal · 14-20 diciembre".
        val monthNumbers = mapOf(
            "enero" to 1, "febrero" to 2, "marzo" to 3, "abril" to 4, "mayo" to 5, "junio" to 6,
            "julio" to 7, "agosto" to 8, "septiembre" to 9, "setiembre" to 9, "octubre" to 10,
            "noviembre" to 11, "diciembre" to 12
        )
        val range = Regex("(?i)(?:men[uú](?:\\s+semanal)?\\s*[·:–—-]\\s*)?(\\d{1,2})\\s*[-–—aA]+\\s*\\d{1,2}\\s+(enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)(?:\\s+(20\\d{2}))?")
            .find(raw) ?: return null
        val day = range.groupValues[1].toIntOrNull() ?: return null
        val month = monthNumbers[range.groupValues[2].lowercase(java.util.Locale.ROOT)] ?: return null
        val year = range.groupValues[3].toIntOrNull() ?: LocalDate.now().year
        var candidate = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
        if (range.groupValues[3].isBlank()) {
            val today = LocalDate.now()
            if (candidate.isAfter(today.plusMonths(6))) candidate = candidate.minusYears(1)
            else if (candidate.isBefore(today.minusMonths(6))) candidate = candidate.plusYears(1)
        }
        return candidate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }

    fun importedServing(raw: String): String? = Regex("(?im)^\\s*(?:Ración|Racion|Porción|Porcion)\\s*:\\s*(.+?)\\s*$")
        .find(raw)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }

    fun templateMarkdown(serving: String = "Mi ración") = """# Menú semanal
Semana del: ${LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))}

<!--
INSTRUCCIONES PARA CREAR O PEDIR ESTE MENÚ A UNA IA
Devuelve Markdown siguiendo exactamente la estructura de abajo. No uses tablas ni cambies
los nombres de los campos. Conserva todas las cantidades, calorías y enlaces que te dé.
No inventes datos que falten: deja el campo vacío u omite esa línea. Devuelve solo el menú.
Usa una fecha de lunes en formato AAAA-MM-DD. Una comida por bloque; separa cada día
con su encabezado ##. Las horas son opcionales (HH:mm); si faltan, se usarán los ajustes.

## Lunes
### 08:00 | Desayuno
- Plato: Tostada integral con tomate y queso fresco
- Descripción: Tostada crujiente con tomate rallado y queso fresco.
- Cantidades: Pan integral 80 g; queso fresco 60 g; tomate 100 g
- Calorías: 420 kcal
- Enlace: https://ejemplo.com/receta

## Martes
### Comida
- Plato: Lentejas con verduras
- Descripción: Guiso casero de lentejas y verduras.
- Cantidades: Lentejas 80 g en seco; zanahoria 50 g
- Calorías: 530 kcal
- Enlace: (opcional)
-->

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
                Meal(o.optInt("day", 1), time, name, o.optString("ingredients"), o.optString("calories"), o.optString("slot").ifBlank { MealMoments.infer(name, time) }, o.optBoolean("time_explicit", true), o.optString("link"), o.optString("description"))
            }
        } catch (_: Exception) { mutableListOf() }
    }

    fun save(context: Context, meals: List<Meal>) {
        val array = JSONArray()
        meals.forEach { m -> array.put(JSONObject().put("day", m.day).put("time", m.time).put("name", m.name).put("ingredients", m.ingredients).put("calories", m.calories).put("slot", m.slot.ifBlank { MealMoments.infer(m.name, m.time) }).put("time_explicit", m.timeExplicit).put("link", m.link).put("description", m.description)) }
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
                val description = item.optString("descripcion").trim()
                result.add(Meal(day + 1, time, name, ingredients, calories, slot, time.isNotBlank(), item.optString("enlace", item.optString("url", item.optString("receta_url"))).trim(), description))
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

package com.ritmo.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/** A weekly workout template becomes active from its start date and repeats until replaced. */
data class Workout(val day: Int, val category: String, val title: String, val exercises: String, val time: String = "", val duration: String = "", val intensity: String = "", val warmUp: String = "", val coolDown: String = "", val notes: String = "")
data class ScheduledWorkout(val workout: Workout, val date: LocalDate)
data class WorkoutTimeFocus(val current: ScheduledWorkout?, val next: ScheduledWorkout?) {
    val highlighted: ScheduledWorkout? get() = current ?: next
}
private data class WorkoutVersion(val from: LocalDate, val workouts: List<Workout>)

fun Workout.durationMinutes(): Long {
    val value = duration.lowercase(java.util.Locale.ROOT)
    val hours = Regex("(\\d+)\\s*h(?:oras?)?\\b").find(value)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val minutes = Regex("(\\d+)\\s*(?:min(?:utos?)?|m)\\b").find(value)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    return if (hours > 0) hours * 60 + minutes else Regex("\\d+").find(value)?.value?.toLongOrNull() ?: 0L
}

object WorkoutData {
    private const val PREFS = "dated_training"
    private const val VERSIONS = "weekly_versions"
    private const val OVERRIDES = "date_overrides"
    private const val MIGRATED = "legacy_weekly_migrated"
    private const val LEGACY_PREFS = "weekly_training"
    private const val LEGACY_KEY = "workouts"

    fun day(context: Context, date: LocalDate): List<Workout> {
        ensureMigrated(context)
        val overrides = readOverrides(context)
        if (overrides.has(date.toString())) return decodeWorkouts(overrides.optJSONArray(date.toString()))
            .map { it.copy(day = date.dayOfWeek.value) }
        return workoutsForDate(readVersions(context), date)
    }

    fun saveDay(context: Context, date: LocalDate, workouts: List<Workout>) {
        ensureMigrated(context)
        val overrides = readOverrides(context)
        overrides.put(date.toString(), encodeWorkouts(workouts.map { it.copy(day = date.dayOfWeek.value) }))
        writeOverrides(context, overrides)
        changed(context)
    }

    /** Saves an explicitly dated plan without turning it into a repeating weekly routine. */
    fun saveDated(context: Context, entries: List<ScheduledWorkout>) {
        ensureMigrated(context)
        val overrides = readOverrides(context)
        entries.groupBy { it.date }.forEach { (date, items) ->
            overrides.put(date.toString(), encodeWorkouts(items.map { it.workout.copy(day = date.dayOfWeek.value) }))
        }
        writeOverrides(context, overrides)
        changed(context)
    }

    /** Saves a recurring weekly version from the selected Monday onward, preserving earlier versions. */
    fun saveWeek(context: Context, monday: LocalDate, workouts: List<Workout>) {
        ensureMigrated(context)
        val start = monday.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val versions = readVersions(context).filterNot { it.from == start }.toMutableList()
        versions += WorkoutVersion(start, workouts)
        writeVersions(context, versions.sortedBy { it.from })

        val overrides = readOverrides(context)
        for (offset in 0..6) overrides.remove(start.plusDays(offset.toLong()).toString())
        writeOverrides(context, overrides)
        changed(context)
    }

    fun timeline(context: Context, from: LocalDate? = null, through: LocalDate = LocalDate.now().plusYears(1)): List<ScheduledWorkout> {
        ensureMigrated(context)
        val versions = readVersions(context)
        val overrides = readOverrides(context)
        val overrideDates = overrides.keys().asSequence().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toList()
        val start = from ?: (versions.map { it.from } + overrideDates).minOrNull() ?: LocalDate.now()
        val result = mutableListOf<ScheduledWorkout>()
        var date = start
        while (!date.isAfter(through)) {
            val items = if (overrides.has(date.toString())) {
                decodeWorkouts(overrides.optJSONArray(date.toString())).map { it.copy(day = date.dayOfWeek.value) }
            } else workoutsForDate(versions, date)
            items.forEach { result += ScheduledWorkout(it, date) }
            date = date.plusDays(1)
        }
        return result.sortedWith(compareBy<ScheduledWorkout> { it.date }.thenBy { it.workout.time.ifBlank { "00:00" } })
    }

    fun nextIndex(items: List<ScheduledWorkout>, now: ZonedDateTime = ZonedDateTime.now()): Int =
        items.indexOfFirst { item ->
            val time = item.workout.time.takeIf { it.isNotBlank() }?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            item.date.isAfter(now.toLocalDate()) || (item.date == now.toLocalDate() && (time == null || time.isAfter(now.toLocalTime())))
        }.takeIf { it >= 0 } ?: items.lastIndex.coerceAtLeast(0)

    fun timeFocus(items: List<ScheduledWorkout>, now: ZonedDateTime = ZonedDateTime.now()): WorkoutTimeFocus {
        fun time(item: ScheduledWorkout) = item.workout.time.takeIf(String::isNotBlank)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        val current = items.filter { item ->
            if (item.date != now.toLocalDate()) return@filter false
            val startTime = time(item) ?: return@filter false
            val duration = item.workout.durationMinutes()
            if (duration <= 0L) return@filter false
            val start = item.date.atTime(startTime).atZone(now.zone)
            !now.isBefore(start) && now.isBefore(start.plusMinutes(duration))
        }.maxByOrNull { it.workout.time }
        val next = items.filter { item ->
            val startTime = time(item)
            item.date.isAfter(now.toLocalDate()) || (item.date == now.toLocalDate() && (startTime == null || startTime.isAfter(now.toLocalTime())))
        }.minWithOrNull(compareBy<ScheduledWorkout> { it.date }.thenBy { it.workout.time.ifBlank { "00:00" } })
        return WorkoutTimeFocus(current, next)
    }

    fun hasPlans(context: Context, from: LocalDate, through: LocalDate): Set<LocalDate> {
        ensureMigrated(context)
        val versions = readVersions(context)
        val overrides = readOverrides(context)
        val planned = mutableSetOf<LocalDate>()
        var date = from
        while (!date.isAfter(through)) {
            val items = if (overrides.has(date.toString())) decodeWorkouts(overrides.optJSONArray(date.toString())) else workoutsForDate(versions, date)
            if (items.isNotEmpty()) planned += date
            date = date.plusDays(1)
        }
        return planned
    }

    fun repeatsWeekly(context: Context): Boolean {
        ensureMigrated(context)
        return readVersions(context).lastOrNull()?.workouts?.isNotEmpty() == true
    }

    fun lastDatedPlan(context: Context): LocalDate? {
        ensureMigrated(context)
        val overrides = readOverrides(context)
        return overrides.keys().asSequence().mapNotNull { key ->
            val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@mapNotNull null
            date.takeIf { decodeWorkouts(overrides.optJSONArray(key)).isNotEmpty() }
        }.maxOrNull()
    }

    fun earliestPlanDate(context: Context): LocalDate? {
        ensureMigrated(context)
        val versionDates = readVersions(context).map { it.from }
        val overrideDates = readOverrides(context).keys().asSequence().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toList()
        return (versionDates + overrideDates).minOrNull()
    }

    fun parseImport(raw: String): List<Workout> {
        if (!raw.trimStart().startsWith("{")) return MarkdownImporter.workouts(raw)
        val root = try { JSONObject(raw) } catch (e: Exception) {
            throw IllegalArgumentException("El texto no es JSON válido: ${e.message ?: "revisa el formato"}")
        }
        val week = root.optJSONArray("entrenamiento") ?: throw IllegalArgumentException("Falta la lista «entrenamiento».")
        val output = mutableListOf<Workout>()
        for (i in 0 until week.length()) {
            val item = week.optJSONObject(i) ?: throw IllegalArgumentException("Cada día debe ser un objeto JSON.")
            val dayName = item.optString("dia").trim()
            val day = MenuData.days.indexOfFirst { normalize(it) == normalize(dayName) }
            if (day < 0) throw IllegalArgumentException("Día no reconocido: «$dayName».")
            val category = item.optString("tipo", "Entrenamiento").trim().ifBlank { "Entrenamiento" }
            val title = item.optString("titulo").trim()
            if (title.isBlank()) throw IllegalArgumentException("Falta «titulo» en ${MenuData.days[day]}.")
            val time = item.optString("hora", "").trim()
            if (time.isNotBlank() && !time.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d"))) throw IllegalArgumentException("La hora de «$title» debe tener formato HH:mm.")
            val exercises = item.optJSONArray("ejercicios")?.let { values ->
                (0 until values.length()).mapNotNull { values.optString(it).trim().takeIf(String::isNotBlank) }.joinToString("\n")
            } ?: item.optString("ejercicios", "")
            output.add(Workout(day + 1, category, title, exercises, time,
                item.optString("duracion"), item.optString("intensidad"), item.optString("calentamiento"), item.optString("vuelta_calma"), item.optString("notas")))
        }
        if (output.isEmpty()) throw IllegalArgumentException("No se encontraron rutinas para importar.")
        return output
    }

    fun templateMarkdown() = """# Plan semanal de entrenamiento
Semana del: ${LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))}

<!--
INSTRUCCIONES PARA CREAR O PEDIR ESTE PLAN A UNA IA
Devuelve Markdown siguiendo estos encabezados y nombres de campo. No uses tablas.
Conserva series, repeticiones, distancias, descansos y notas aportadas; no inventes
información ausente. Devuelve solo el plan. Fecha: lunes en formato AAAA-MM-DD.
Cada sesión va bajo su día. Hora opcional en formato HH:mm. Sin hora, deja el campo fuera.

## Lunes
### 18:30 | Gimnasio | Fuerza de tren inferior
- Duración: 50 min
- Intensidad: RPE 7/10
- Calentamiento: 8 min de movilidad de cadera y tobillo
- Ejercicios:
  - Sentadilla: 3 x 8, descanso 90 s
  - Peso muerto rumano: 3 x 10
- Vuelta a la calma: 5 min suave
- Objetivo: Técnica y fuerza
- Notas: Detener si aparece dolor

## Martes
### Carrera | Rodaje suave
- Duración: 35 min
- Intensidad: Conversacional
- Ejercicios: 5 km por terreno llano
-->

## Lunes
## Martes
## Miércoles
## Jueves
## Viernes
## Sábado
## Domingo
""".trimIndent()

    fun importedWeekStart(raw: String): LocalDate? = MenuData.importedWeekStart(raw)

    private fun workoutsForDate(versions: List<WorkoutVersion>, date: LocalDate): List<Workout> =
        versions.lastOrNull { !it.from.isAfter(date) }?.workouts.orEmpty()
            .filter { it.day == date.dayOfWeek.value }
            .map { it.copy(day = date.dayOfWeek.value) }

    private fun ensureMigrated(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(MIGRATED, false)) return
        synchronized(this) {
            if (prefs.getBoolean(MIGRATED, false)) return
            val legacyRaw = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).getString(LEGACY_KEY, "[]") ?: "[]"
            val legacy = runCatching { decodeWorkouts(JSONArray(legacyRaw)) }.getOrDefault(emptyList())
            if (legacy.isNotEmpty() && readVersions(context).isEmpty()) {
                val start = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                writeVersions(context, listOf(WorkoutVersion(start, legacy)))
            }
            prefs.edit().putBoolean(MIGRATED, true).apply()
        }
    }

    private fun readVersions(context: Context): List<WorkoutVersion> = runCatching {
        val array = JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(VERSIONS, "[]") ?: "[]")
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val start = runCatching { LocalDate.parse(item.optString("from")) }.getOrNull() ?: return@mapNotNull null
            WorkoutVersion(start, decodeWorkouts(item.optJSONArray("workouts")))
        }.sortedBy { it.from }
    }.getOrDefault(emptyList())

    private fun writeVersions(context: Context, versions: List<WorkoutVersion>) {
        val array = JSONArray()
        versions.forEach { version -> array.put(JSONObject().put("from", version.from.toString()).put("workouts", encodeWorkouts(version.workouts))) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(VERSIONS, array.toString()).apply()
    }

    private fun readOverrides(context: Context) = runCatching {
        JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(OVERRIDES, "{}") ?: "{}")
    }.getOrDefault(JSONObject())

    private fun writeOverrides(context: Context, overrides: JSONObject) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(OVERRIDES, overrides.toString()).apply()
    }

    private fun encodeWorkouts(workouts: List<Workout>) = JSONArray().apply {
        workouts.forEach { item -> put(JSONObject().put("day", item.day).put("category", item.category).put("title", item.title).put("exercises", item.exercises).put("time", item.time).put("duration", item.duration).put("intensity", item.intensity).put("warm_up", item.warmUp).put("cool_down", item.coolDown).put("notes", item.notes)) }
    }

    private fun decodeWorkouts(array: JSONArray?): List<Workout> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            Workout(item.optInt("day", 1), item.optString("category").ifBlank { "Entrenamiento" }, item.optString("title"), item.optString("exercises"), item.optString("time"), item.optString("duration"), item.optString("intensity"), item.optString("warm_up"), item.optString("cool_down"), item.optString("notes"))
        }
    }

    private fun changed(context: Context) {
        WorkoutWidget.refresh(context)
        WorkoutReminderScheduler.scheduleNext(context)
    }

    private fun normalize(value: String) = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").trim().lowercase()
}

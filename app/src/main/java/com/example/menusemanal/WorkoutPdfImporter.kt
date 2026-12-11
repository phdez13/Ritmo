package com.ritmo.app

import java.text.Normalizer
import java.time.LocalDate
import java.time.Month

/** Structure-first, best-effort parser for common coach PDFs (session headings, tables and prose). */
object WorkoutPdfImporter {
    private val heading = Regex("(?im)^\\s*(?:SESI[ÓO]N|ENTRENAMIENTO|WORKOUT|D[IÍ]A|DAY)\\s+([A-Z0-9]+)\\s*[·|—–:-]\\s*(.{2,100})\\s*$")
    private val months = mapOf("enero" to 1, "febrero" to 2, "marzo" to 3, "abril" to 4, "mayo" to 5, "junio" to 6, "julio" to 7, "agosto" to 8, "septiembre" to 9, "setiembre" to 9, "octubre" to 10, "noviembre" to 11, "diciembre" to 12)

    fun parse(text: String): List<ScheduledWorkout> {
        val matches = heading.findAll(text).toList()
        if (matches.isEmpty()) throw IllegalArgumentException("No he encontrado títulos de sesión reconocibles. Prueba con ‘Sesión A · Fuerza’ o añade los días a los títulos.")
        val globalYear = Regex("(?<!\\d)(20\\d{2})(?!\\d)").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: LocalDate.now().year
        val sessions = matches.mapIndexedNotNull { index, match ->
            val end = matches.getOrNull(index + 1)?.range?.first ?: text.length
            val body = text.substring(match.range.last + 1, end).trim()
            val date = extractDate(match.value + "\n" + body, globalYear) ?: return@mapIndexedNotNull null
            val title = clean(match.groupValues[2]).trimEnd('.', ':')
            if (title.isBlank()) return@mapIndexedNotNull null
            val lines = body.lines().map { clean(it).trim() }.filter(String::isNotBlank)
            val duration = Regex("(?i)\\b\\d{1,3}\\s*[–-]\\s*\\d{1,3}\\s*min(?:utos?)?\\b|\\b\\d{1,3}\\s*min(?:utos?)?\\b").find(body)?.value.orEmpty()
            val intensity = Regex("(?i)\\b(?:RPE\\s*\\d+(?:\\s*[-–/]\\s*\\d+)?(?:/10)?|intensidad\\s*[:–-]?\\s*[^\\n.;]{1,30})").find(body)?.value.orEmpty()
            val warm = section(lines, "calentamiento", "warm up", "warm-up", "activación")
            val cool = section(lines, "vuelta a la calma", "enfriamiento", "cool down", "cool-down", "estiramientos")
            val objective = section(lines, "objetivo", "focus")
            val details = lines.filterNot { line ->
                val n = normalize(line)
                n.startsWith("sesion ") || n.startsWith("entrenamiento ") || n.startsWith("workout ") || n.startsWith("objetivo") || n.startsWith("calentamiento") || n.startsWith("vuelta a la calma") || n.startsWith("enfriamiento") || n.startsWith("cool down") || n.startsWith("estiramientos") || n.startsWith("version corta") || n.startsWith("alternativa") || n.startsWith("recuperacion") || n.startsWith("registro") || n.startsWith("fecha") || n.startsWith("duracion") || n.startsWith("intensidad")
            }.filterNot { line -> Regex("(?i)^(ejercicio|dosis|pausa|indicaciones|series|repeticiones)\\b.*$").matches(line) }
                .filterNot { it == title }
                .distinct()
            val category = when {
                normalize(title).contains("fuerza") -> "Gimnasio"
                normalize(title).contains("interval") -> "Carrera"
                normalize(title).contains("rodaje") || normalize(title).contains("carrera") -> "Carrera"
                else -> "Entrenamiento"
            }
            val workout = Workout(date.dayOfWeek.value, category, title, details.joinToString("\n"), duration = duration,
                intensity = intensity, warmUp = warm, coolDown = cool, notes = objective)
            ScheduledWorkout(workout, date)
        }
        if (sessions.isEmpty()) throw IllegalArgumentException("He reconocido secciones de entrenamiento, pero no he encontrado fechas. Incluye una fecha (por ejemplo, ‘Viernes 11 de diciembre’) o usa el formato semanal Markdown.")
        return sessions.sortedBy { it.date }
    }

    private fun extractDate(body: String, year: Int): LocalDate? {
        val normalized = normalize(body)
        val month = months.entries.firstOrNull { normalized.contains(it.key) }?.value ?: return null
        val day = Regex("(?i)(?:lunes|martes|miercoles|jueves|viernes|sabado|domingo)?\\s*(\\d{1,2})\\s*(?:de\\s+)?" + months.entries.first { it.value == month }.key).find(normalized)?.groupValues?.get(1)?.toIntOrNull()
            ?: return null
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    private fun section(lines: List<String>, vararg labels: String): String {
        val start = lines.indexOfFirst { line -> val n = normalize(line); labels.any { n.startsWith(normalize(it)) } }
        if (start < 0) return ""
        return lines.drop(start).drop(1).takeWhile { line ->
            val n = normalize(line)
            !n.startsWith("ejercicio") && !n.startsWith("objetivo") && !n.startsWith("vuelta a la calma") && !n.startsWith("enfriamiento") && !n.startsWith("version corta") && !n.startsWith("sesion ")
        }.take(3).joinToString(" ")
    }
    private fun clean(value: String) = value.replace(Regex("[\\t|]+"), " ").replace(Regex("\\s{2,}"), " ")
    private fun normalize(value: String) = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").trim()
}

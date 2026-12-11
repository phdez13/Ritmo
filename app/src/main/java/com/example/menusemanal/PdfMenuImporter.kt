package com.ritmo.app

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.text.Normalizer
import java.time.LocalDate

object PdfMenuImporter {
    private val caloriesPattern = Regex("(?i)(\\d{2,4})\\s*(?:kcal|calor[ií]as?)")
    private val dayHeader = Regex("""^(?:D[IÍ]A\s*\d+\s*[:|.-]?\s*)?(LUNES|MARTES|MI[EÉ]RCOLES|JUEVES|VIERNES|S[AÁ]BADO|DOMINGO|MONDAY|TUESDAY|WEDNESDAY|THURSDAY|FRIDAY|SATURDAY|SUNDAY)\b\s*[:|,–—-]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val mealHeader = Regex("""^(DESAYUNO|BREAKFAST|COMIDA|ALMUERZO|LUNCH|MERIENDA|SNACK|CENA|DINNER)\b\s*[:|,–—-]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val timedHeader = Regex("""^(\d{1,2})[:.](\d{2})\s*(?:[|–—-]\s*)?(.*)$""")
    private val englishDays = mapOf("MONDAY" to 1, "TUESDAY" to 2, "WEDNESDAY" to 3, "THURSDAY" to 4, "FRIDAY" to 5, "SATURDAY" to 6, "SUNDAY" to 7)

    fun extractText(context: Context, uri: Uri): String {
        PDFBoxResourceLoader.init(context.applicationContext)
        return context.contentResolver.openInputStream(uri)?.use { input ->
            PDDocument.load(input).use { document ->
                PDFTextStripper().apply { sortByPosition = true }.getText(document).trim()
            }
        } ?: throw IllegalArgumentException("No se pudo abrir el archivo PDF.")
    }

    /** Best-effort extraction for text PDFs with recognizable day, meal, or time headings. */
    fun parse(text: String): List<Meal> {
        val result = mutableListOf<Meal>()
        var day = 0
        var type = ""
        var time = ""
        var timeExplicit = false
        var currentCalories = ""
        var currentLink = ""
        val body = StringBuilder()

        fun finish() {
            if (type.isBlank()) return
            val full = body.toString().replace(Regex("\\s+"), " ").trim()
            if (day > 0 && full.isNotBlank()) {
                val forUser = beforeMatch(full, Regex("(?i)\\bPaula\\s*:")).trim()
                val withoutPrefix = forUser.replace(Regex("(?i)^Tu raci[oó]n:\\s*"), "").trim()
                val nameText = beforeMatch(withoutPrefix, Regex("(?i)\\bTu raci[oó]n:")).trim().trimEnd('.', ':')
                val title = nameText.ifBlank { type }.take(72).trimEnd()
                val resolvedTime = time.ifBlank { defaultTime(type) }
                result.add(Meal(day, resolvedTime, "$type · $title", withoutPrefix, currentCalories, MealMoments.normalizedId(type), timeExplicit, currentLink))
            }
            type = ""
            time = ""
            timeExplicit = false
            currentCalories = ""
            currentLink = ""
            body.setLength(0)
        }

        fun append(value: String) {
            Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(value)?.value?.trimEnd('.', ',', ')', ']')?.let { currentLink = it }
            val withoutUrl = value.replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), " ")
            val clean = beforeMatch(caloriesPattern.replace(withoutUrl, ""), Regex("(?i)\\bPaula\\s*:")).trim()
            if (clean.isNotBlank()) {
                if (body.isNotEmpty()) body.append(' ')
                body.append(clean)
            }
        }

        text.lineSequence().forEach { rawLine ->
            var line = rawLine.replace(Regex("\\s+"), " ").trim()
            if (line.isBlank()) return@forEach
            val dayMatch = dayHeader.matchEntire(line)
            if (dayMatch != null) {
                finish()
                val normalizedDay = normalize(dayMatch.groupValues[1])
                day = englishDays[normalizedDay] ?: (MenuData.days.indexOfFirst { normalize(it) == normalizedDay } + 1)
                line = dayMatch.groupValues[2].trim()
                if (line.isBlank()) return@forEach
            } else if (normalize(line).contains("ENERGIA ESTIMADA") || normalize(line).contains("MENU Y CANTIDADES POR PERSONA")) {
                return@forEach
            }
            if (normalize(line).matches(Regex(".*\\bTOTAL(?: DEL)? D[IÍ]A\\b.*")) || normalize(line).contains("KCAL/DIA")) return@forEach

            val mealMatch = mealHeader.matchEntire(line)
            if (mealMatch != null) {
                finish()
                val label = normalize(mealMatch.groupValues[1])
                type = when (label) {
                    "DESAYUNO", "BREAKFAST" -> "Desayuno"
                    "MERIENDA", "SNACK" -> "Merienda"
                    "CENA", "DINNER" -> "Cena"
                    else -> "Comida"
                }
                time = defaultTime(type)
                timeExplicit = false
                append(mealMatch.groupValues[2])
            } else {
                val timed = timedHeader.matchEntire(line)
                if (timed != null) {
                    finish()
                    type = inferType(timed.groupValues[2])
                    time = normalizeTime("${timed.groupValues[1]}:${timed.groupValues[2]}")
                    timeExplicit = true
                    append(timed.groupValues[3])
                } else if (type.isNotBlank()) {
                    append(line)
                }
            }

            if (type.isNotBlank() && caloriesPattern.containsMatchIn(line)) {
                currentCalories = caloriesPattern.find(line)?.groupValues?.getOrNull(1).orEmpty()
                finish()
            }
        }
        finish()
        if (result.isEmpty()) throw IllegalArgumentException("No he podido separar comidas de forma fiable. Este PDF necesita revisión o conversión a la plantilla Markdown.")
        return result
    }

    fun toMarkdown(meals: List<Meal>, weekStart: LocalDate? = null): String = buildString {
        appendLine("# Menú semanal")
        weekStart?.let { appendLine("Semana del: $it") }
        appendLine("Ración: Tu ración")
        MenuData.days.forEachIndexed { index, day ->
            val entries = meals.filter { it.day == index + 1 }.sortedBy { it.time }
            if (entries.isNotEmpty()) {
                appendLine("\n## $day")
                entries.forEach { meal ->
                    val heading = if (meal.timeExplicit) "${meal.time} | ${MealMoments.labelFor(meal.slot)}" else MealMoments.labelFor(meal.slot)
                    appendLine("### $heading")
                    appendLine("- Plato: ${meal.name}")
                    if (meal.ingredients.isNotBlank()) appendLine("- Cantidades: ${meal.ingredients}")
                    if (meal.calories.isNotBlank()) appendLine("- Calorías: ${meal.calories} kcal")
                    if (meal.link.isNotBlank()) appendLine("- Enlace: ${meal.link}")
                }
            }
        }
    }

    private fun inferType(text: String) = when {
        normalize(text).contains("DESAYUNO") || normalize(text).contains("BREAKFAST") -> "Desayuno"
        normalize(text).contains("MERIENDA") || normalize(text).contains("SNACK") -> "Merienda"
        normalize(text).contains("CENA") || normalize(text).contains("DINNER") -> "Cena"
        else -> "Comida"
    }
    private fun defaultTime(type: String) = when (type) { "Desayuno" -> "08:00"; "Comida" -> "14:00"; "Merienda" -> "17:30"; else -> "21:00" }
    private fun normalizeTime(value: String): String {
        val parts = value.split(':')
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return "14:00"
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: return "14:00"
        return if (hour in 0..23 && minute in 0..59) "%02d:%02d".format(hour, minute) else "14:00"
    }
    private fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").uppercase().trim()
    private fun beforeMatch(value: String, regex: Regex) = regex.find(value)?.let { value.substring(0, it.range.first) } ?: value
}

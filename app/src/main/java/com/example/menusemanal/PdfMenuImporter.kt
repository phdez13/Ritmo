package com.ritmo.app

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.text.Normalizer
import java.time.LocalDate

object PdfMenuImporter {
    private val caloriesPattern = Regex("(?i)(?:≈|~|aprox(?:imadamente)?\\.?\\s*)?\\s*(\\d{2,4})\\s*(?:kcal|calor[ií]as?)")
    private val dayHeader = Regex("""^(?:D[IÍ]A\s*\d+\s*[:|.-]?\s*)?(LUNES|MARTES|MI[EÉ]RCOLES|JUEVES|VIERNES|S[AÁ]BADO|DOMINGO|MONDAY|TUESDAY|WEDNESDAY|THURSDAY|FRIDAY|SATURDAY|SUNDAY)\b\s*[:|,–—-]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val mealHeader = Regex("""^(DESAYUNO|BREAKFAST|COMIDA|ALMUERZO|LUNCH|MERIENDA|SNACK|CENA|DINNER)\b\s*[:|,–—-]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val timedHeader = Regex("""^(\d{1,2})[:.](\d{2})\s*(?:[|–—-]\s*)?(.*)$""")
    private val englishDays = mapOf("MONDAY" to 1, "TUESDAY" to 2, "WEDNESDAY" to 3, "THURSDAY" to 4, "FRIDAY" to 5, "SATURDAY" to 6, "SUNDAY" to 7)

    fun extractText(context: Context, uri: Uri): String {
        PDFBoxResourceLoader.init(context.applicationContext)
        return context.contentResolver.openInputStream(uri)?.use { input ->
            PDDocument.load(input).use { document ->
                val tableStripper = TableAwarePdfStripper()
                val text = tableStripper.getText(document).trim()
                tableStripper.asMarkdown()?.takeIf { it.isNotBlank() } ?: text
            }
        } ?: throw IllegalArgumentException("No se pudo abrir el archivo PDF.")
    }

    /** Rebuilds nutritionist table rows from PDF character coordinates instead of trusting
     * PDFBox's visual reading order, which interleaves cells across a wide page. */
    private class TableAwarePdfStripper : PDFTextStripper() {
        private data class Fragment(val page: Int, val text: String, val x: Float, val y: Float)
        private val fragments = mutableListOf<Fragment>()
        private var pageNumber = -1

        init { sortByPosition = true }

        override fun writePageStart() {
            pageNumber++
            super.writePageStart()
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            textPositions.firstOrNull()?.let { fragments += Fragment(pageNumber, text, it.xDirAdj, it.yDirAdj) }
            super.writeString(text, textPositions)
        }

        fun asMarkdown(): String? {
            val baselines = fragments.groupBy { it.page }.toSortedMap().values.flatMap { page ->
                page.groupBy { (it.y * 2).toInt() }.toSortedMap().values.map { row -> row.sortedBy { it.x } }
            }
            fun rowText(row: List<Fragment>) = row.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ").trim()
            val header = baselines.firstOrNull { rowText(it).contains("MOMENTO", true) && rowText(it).contains("INGREDIENTES", true) }
                ?: return null
            fun xOf(regex: Regex) = header.firstOrNull { regex.containsMatchIn(it.text) }?.x
            val titleX = xOf(Regex("(?i)T[IÍ]TULO")) ?: return null
            val descriptionX = xOf(Regex("(?i)DESCRIPCI[ÓO]N")) ?: return null
            val ingredientsX = xOf(Regex("(?i)INGREDIENTES")) ?: return null
            val caloriesX = xOf(Regex("(?i)CALOR[IÍ]A")) ?: return null
            if (!(titleX < descriptionX && descriptionX < ingredientsX && ingredientsX < caloriesX)) return null

            fun cells(row: List<Fragment>): List<String> = (0..4).map { cell ->
                row.filter { f -> when (cell) {
                    0 -> f.x < titleX
                    1 -> f.x >= titleX && f.x < descriptionX
                    2 -> f.x >= descriptionX && f.x < ingredientsX
                    3 -> f.x >= ingredientsX && f.x < caloriesX
                    else -> f.x >= caloriesX
                } }.sortedBy { it.x }.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ").trim()
            }

            val output = StringBuilder()
            baselines.map(::rowText).firstOrNull { it.contains("MENÚ SEMANAL", true) || it.contains("MENU SEMANAL", true) }
                ?.let { output.appendLine("# $it") }
            var currentDay = 0
            var mealType = ""
            var parts = Array(5) { StringBuilder() }
            val mealName = Regex("(?i)^(Desayuno|Comida|Almuerzo|Merienda|Cena)\\b")
            fun flushMeal() {
                if (mealType.isBlank()) return
                val first = parts[0].toString().trim()
                val time = Regex("\\b\\d{1,2}:\\d{2}\\b").find(first)?.value.orEmpty()
                val title = parts[1].toString().trim()
                val description = parts[2].toString().trim()
                val ingredients = parts[3].toString().trim()
                val kcal = Regex("(?:≈|~)?\\s*\\d{2,4}").find(parts[4].toString())?.value?.trim().orEmpty()
                if (title.isNotBlank()) {
                    output.appendLine("### ${time.takeIf { it.isNotBlank() }?.let { "$it | " }.orEmpty()}$mealType")
                    output.appendLine("- Plato: $title")
                    if (description.isNotBlank()) output.appendLine("- Descripción: $description")
                    if (ingredients.isNotBlank()) output.appendLine("- Cantidades: $ingredients")
                    if (kcal.isNotBlank()) output.appendLine("- Calorías: $kcal kcal")
                }
                mealType = ""
                parts = Array(5) { StringBuilder() }
            }

            for (line in baselines) {
                val full = rowText(line)
                val day = dayHeader.matchEntire(full)
                if (day != null) {
                    flushMeal()
                    val dayName = MenuData.days.firstOrNull { normalize(it) == normalize(day.groupValues[1]) } ?: continue
                    currentDay = MenuData.days.indexOf(dayName) + 1
                    output.appendLine("## $dayName")
                    continue
                }
                if (full.contains("MOMENTO", true) || full.contains("TÍTULO BREVE", true) || full.contains("TITULO BREVE", true) || full.startsWith("MI NUTRICIÓN", true)) continue
                val row = cells(line)
                val start = mealName.find(row[0])
                if (start != null) {
                    flushMeal()
                    if (currentDay == 0) continue
                    mealType = when (normalize(start.groupValues[1])) {
                        "DESAYUNO" -> "Desayuno"; "MERIENDA" -> "Merienda"; "CENA" -> "Cena"; else -> "Comida"
                    }
                    row.forEachIndexed { i, value -> parts[i].append(value.removePrefix(start.value).trim()) }
                } else if (mealType.isNotBlank()) {
                    row.forEachIndexed { i, value -> if (value.isNotBlank()) parts[i].append(' ').append(value) }
                }
            }
            flushMeal()
            return output.toString().takeIf { it.contains("### ") }
        }
    }

    /** Best-effort extraction for text PDFs with recognizable day, meal, or time headings. */
    fun parse(text: String): List<Meal> {
        // Table-aware extraction emits the same explicit Markdown contract used by manual import.
        if (text.lineSequence().any { it.trimStart().startsWith("## ") } && text.contains("### ")) {
            return MarkdownImporter.meals(text)
        }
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
                val structured = splitTableMeal(withoutPrefix)
                val title = (structured?.title ?: nameText).ifBlank { type }.take(100).trimEnd()
                val resolvedTime = time.ifBlank { defaultTime(type) }
                result.add(Meal(day, resolvedTime, title, structured?.ingredients ?: withoutPrefix, currentCalories,
                    MealMoments.normalizedId(type), timeExplicit, currentLink, structured?.description.orEmpty()))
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
                val suffix = mealMatch.groupValues[2].trim()
                val rowTime = Regex("^(\\d{1,2})[:.](\\d{2})\\s*(?:[|–—-]\\s*)?(.*)$").matchEntire(suffix)
                time = rowTime?.let { normalizeTime("${it.groupValues[1]}:${it.groupValues[2]}") } ?: defaultTime(type)
                timeExplicit = rowTime != null
                append(rowTime?.groupValues?.get(3) ?: suffix)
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
                val calorie = caloriesPattern.find(line)
                currentCalories = calorie?.let {
                    (if (it.value.trimStart().startsWith("≈") || it.value.trimStart().startsWith("~") || it.value.contains("aprox", true)) "≈" else "") + it.groupValues[1]
                }.orEmpty()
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
                    if (meal.description.isNotBlank()) appendLine("- Descripción: ${meal.description}")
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

    private data class TableMealParts(val title: String, val description: String, val ingredients: String)

    /** Separates the title, preparation and repeated quantities used in nutritionist tables. */
    private fun splitTableMeal(raw: String): TableMealParts? {
        val text = raw.replace(Regex("\\s+"), " ").trim().trimEnd('≈', '~')
        val quantity = Regex("(?i)\\b\\d+(?:[.,]\\d+)?\\s*(?:g|gr|kg|ml|l|uds?\\.?|unidades?)\\b")
        val separators = Regex(";").findAll(text).toList()
        if (separators.size < 2) return null

        val segmentStarts = listOf(0) + separators.map { it.range.last + 1 }
        val segmentEnds = separators.map { it.range.first } + text.length
        var bestStart = -1
        var bestRun = 0
        for (start in segmentStarts.indices) {
            var run = 0
            for (i in start until segmentStarts.size) {
                val segment = text.substring(segmentStarts[i], segmentEnds[i])
                if (quantity.containsMatchIn(segment)) run++ else if (run > 0) break
            }
            if (run > bestRun) { bestRun = run; bestStart = start }
        }
        if (bestRun < 2 || bestStart < 0) return null

        val candidate = text.substring(segmentStarts[bestStart], segmentEnds[bestStart])
        val measure = quantity.find(candidate) ?: return null
        val sentenceBoundary = Regex("[.!?]\\s+").findAll(candidate.substring(0, measure.range.first)).lastOrNull()
        val ingredientStart = segmentStarts[bestStart] + (sentenceBoundary?.range?.last ?: 0)
        val ingredients = text.substring(ingredientStart).trim().trimStart('.', ':', ';').trim()
        val mealText = text.substring(0, ingredientStart).trim().trimEnd('.', ':', ';')
        if (ingredients.isBlank() || mealText.isBlank()) return null

        val actions = Regex("(?i)\\b(?:mezcla|calienta|pocha|tuesta|corta|hornea|dora|sirve|prepara|añade|anade|incorpora|cuece|saltea|bate|forma|rellena|lleva|tritura|cocina|pela|abre|escurre|coloca|reparte|reserva|combina|salpimienta|distribuye|retira|termina|escala)\\b")
        val action = actions.find(mealText)?.takeIf { it.range.first >= 4 }
        if (action != null) {
            val title = mealText.substring(0, action.range.first).trim().trimEnd('.', ':', '·')
            val description = mealText.substring(action.range.first).trim()
            if (title.isNotBlank() && description.isNotBlank()) return TableMealParts(title, description, ingredients)
        }
        val sentenceStart = Regex("\\s+(?=[A-ZÁÉÍÓÚÑ][a-záéíóúñ]{2,}\\b)").find(mealText)?.takeIf { it.range.first >= 8 }
        if (sentenceStart != null) {
            val title = mealText.substring(0, sentenceStart.range.first).trim()
            val description = mealText.substring(sentenceStart.range.last + 1).trim()
            if (title.isNotBlank() && description.isNotBlank()) return TableMealParts(title, description, ingredients)
        }
        return TableMealParts(mealText, "", ingredients)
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

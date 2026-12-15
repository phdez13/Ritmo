package com.ritmo.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.*
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

class WorkoutActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var dayRail: LinearLayout
    private lateinit var timelineScroll: ScrollView
    private val pdfRequest = 721
    private val templateRequest = 722
    private val calendarRequest = 723
    private var selectedDate: LocalDate = LocalDate.now()
    private var windowStart: LocalDate = LocalDate.now()
    private var firstLoadedDate: LocalDate = LocalDate.now()
    private var lastLoadedDate: LocalDate = LocalDate.now().plusDays(6)
    private var loadingPreviousDays = false

    override fun onResume() {
        super.onResume()
        WorkoutWidget.refresh(this)
        WorkoutReminderScheduler.scheduleNext(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val requestedDate = (intent.getStringExtra(EXTRA_OPEN_DATE) ?: intent.getStringExtra(WorkoutWidget.EXTRA_DATE))
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val restoredDate = if (isChangingConfigurations) savedInstanceState?.getString("selected_date")
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } else null
        selectedDate = requestedDate ?: restoredDate ?: LocalDate.now()
        windowStart = if (isChangingConfigurations) savedInstanceState?.getString("window_start")
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: selectedDate else selectedDate

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(12)); setBackgroundColor(AppStyle.cream) }
        root.setOnApplyWindowInsetsListener { view, insets ->
            val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).top else insets.systemWindowInsetTop
            val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).bottom else insets.systemWindowInsetBottom
            view.setPadding(dp(18), dp(18) + top, dp(18), dp(12) + bottom)
            insets
        }
        root.addView(MaterialToolbar(this).apply {
            title = "Entrenamientos"
            setNavigationIcon(R.drawable.ic_menu_24)
            navigationContentDescription = "Abrir ajustes"
            setNavigationOnClickListener { showSettings(this) }
            setBackgroundColor(AppStyle.cream)
        }, LinearLayout.LayoutParams(-1, dp(64)))

        dayRail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(6)); setBackgroundColor(AppStyle.cream) }
        root.addView(dayRail, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        val content = FrameLayout(this)
        val scroll = ScrollView(this).apply { clipToPadding = false }
        timelineScroll = scroll
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(92)) }
        scroll.addView(list)
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> updateSelectedFromScroll(y) }
        content.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        val fab = FloatingActionButton(this).apply {
            contentDescription = "Crear o importar un entrenamiento"
            setImageResource(R.drawable.ic_add_24)
            backgroundTintList = ColorStateList.valueOf(0xFF245E54.toInt())
            imageTintList = ColorStateList.valueOf(AppStyle.white)
            setOnClickListener { showCreateMenu(this) }
        }
        content.addView(fab, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.END or Gravity.BOTTOM).apply {
            marginEnd = dp(16); bottomMargin = dp(16)
        })
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bottomNavigation(), LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)
        val title = intent.getStringExtra(EXTRA_OPEN_TITLE) ?: intent.getStringExtra(WorkoutWidget.EXTRA_TITLE)
        val widgetTime = intent.getStringExtra(WorkoutWidget.EXTRA_TIME)
        val widgetCategory = intent.getStringExtra(WorkoutWidget.EXTRA_CATEGORY)
        WorkoutData.day(this, selectedDate) // Migrates the existing weekly routine once.
        val requestedWorkout = if (title != null && requestedDate != null) {
            WorkoutData.day(this, requestedDate).firstOrNull { workout ->
                workout.title == title && (widgetTime == null || workout.time == widgetTime) && (widgetCategory == null || workout.category == widgetCategory)
            }?.let { ScheduledWorkout(it, requestedDate) }
        } else null
        val today = LocalDate.now()
        val timeline = WorkoutData.timeline(this, from = today.minusDays(7))
        val initialFocus = requestedWorkout ?: WorkoutData.timeFocus(timeline).highlighted
        val anchorDate = initialFocus?.date ?: selectedDate
        firstLoadedDate = minOf(selectedDate, anchorDate.minusDays(7))
        lastLoadedDate = maxOf(selectedDate.plusDays(6), anchorDate.plusDays(6))
        render(initialFocus)
        if (requestedWorkout != null) list.post {
            WorkoutData.day(this, requestedDate!!).firstOrNull { workout ->
                workout.title == title && (widgetTime == null || workout.time == widgetTime) && (widgetCategory == null || workout.category == widgetCategory)
            }?.let { showWorkout(it, requestedDate) }
        }
        if (intent.getBooleanExtra(EXTRA_SHOW_CREATE, false)) list.post { showCreateMenu() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selected_date", selectedDate.toString())
        outState.putString("window_start", windowStart.toString())
        super.onSaveInstanceState(outState)
    }

    private var focusedWorkout: ScheduledWorkout? = null

    private fun render(focus: ScheduledWorkout? = focusedWorkout) {
        focusedWorkout = focus
        renderDayRail()
        rebuildDayStream(selectedDate, focus = focus)
    }

    private fun renderDayRail() {
        if (!::dayRail.isInitialized) return
        dayRail.removeAllViews()
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(2), 0, dp(6)) }
        header.addView(navDateButton("‹") { moveDayCarousel(-1) })
        header.addView(TextView(this).apply {
            text = "${selectedDate.format(DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale("es", "ES")))} · ${selectedDate.plusDays(6).format(DateTimeFormatter.ofPattern("d MMM", java.util.Locale("es", "ES")))}"
            textSize = 14f; setTextColor(AppStyle.muted); setTypeface(null, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, dp(38), 1f))
        header.addView(navDateButton("›") { moveDayCarousel(1) })
        header.addView(TextView(this).apply {
            text = "Hoy"; gravity = Gravity.CENTER; textSize = 13f; setTextColor(0xFF245E54.toInt()); setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(8), 0, dp(4), 0); setOnClickListener { jumpToDate(LocalDate.now()) }
        }, LinearLayout.LayoutParams(dp(42), dp(38)))
        dayRail.addView(header)
        val dates = DayRibbonLayout(this) { direction -> moveDayCarousel(direction) }.apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(5)); isClickable = true
        }
        val plannedDates = WorkoutData.hasPlans(this, selectedDate, selectedDate.plusDays(6))
        (0..6).forEach { offset ->
            val date = selectedDate.plusDays(offset.toLong())
            val planned = date in plannedDates
            val picked = date == selectedDate
            val chip = FrameLayout(this).apply {
                background = rounded(if (picked) 0xFF245E54.toInt() else if (planned) 0xFFE7F3ED.toInt() else AppStyle.white, 15f)
                contentDescription = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale("es", "ES"))) + if (planned) ", con entrenamiento previsto" else ", sin entrenamiento previsto"
                setOnClickListener { jumpToDate(date) }
            }
            val label = date.format(DateTimeFormatter.ofPattern("EEE", java.util.Locale("es", "ES"))).replace(".", "")
            chip.addView(TextView(this).apply {
                text = "${label.replaceFirstChar { it.uppercase() }}\n${date.dayOfMonth}"
                gravity = Gravity.CENTER; textSize = 13f; setTypeface(null, if (picked) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                setTextColor(if (picked) AppStyle.white else AppStyle.ink)
            }, FrameLayout.LayoutParams(-1, -1))
            dates.addView(chip, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(4) })
        }
        dayRail.addView(dates)
        dayRail.addView(TextView(this).apply {
            text = "▦  Calendario completo"; textSize = 13f; setTextColor(0xFF245E54.toInt()); setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(5), 0, dp(5), dp(4)); setOnClickListener { openCalendar() }
        })
    }

    private fun rebuildDayStream(scrollTo: LocalDate, offset: Int = 0, focus: ScheduledWorkout? = null) {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val repeats = WorkoutData.repeatsWeekly(this)
        val lastPlanned = WorkoutData.lastDatedPlan(this)
        val neededEnd = maxOf(LocalDate.now(), scrollTo, focus?.date ?: scrollTo, lastPlanned ?: scrollTo)
        val streamEnd = if (repeats) lastLoadedDate else minOf(lastLoadedDate, neededEnd)
        if (!streamEnd.isBefore(firstLoadedDate)) {
            var date = firstLoadedDate
            while (!date.isAfter(streamEnd)) { addWorkoutDay(date); date = date.plusDays(1) }
        }
        val more = repeats || (lastPlanned != null && lastPlanned > lastLoadedDate)
        if (more) list.addView(MaterialButton(this).apply { text = "Seguir viendo días"; setOnClickListener { showNextDays() } },
            LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8); bottomMargin = dp(14) })
        else if (!repeats && lastPlanned != null && lastPlanned >= firstLoadedDate) list.addView(TextView(this).apply {
            text = "Hasta aquí llega tu planificación."; textSize = 13f; setTextColor(AppStyle.muted); gravity = Gravity.CENTER; setPadding(dp(16), dp(10), dp(16), dp(24))
        })
        list.post { if (focus != null) scrollToWorkout(focus) else scrollToDate(scrollTo, offset) }
    }

    private fun addWorkoutDay(date: LocalDate) {
        val daySection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; tag = date }
        val fullDate = date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", java.util.Locale("es", "ES"))).replaceFirstChar { it.uppercase() }
        daySection.addView(TextView(this).apply {
            text = fullDate; textSize = 16f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(2), dp(12), dp(2), dp(10))
        })
        val sessions = WorkoutData.day(this, date).sortedBy { it.time.ifBlank { "00:00" } }
        if (sessions.isEmpty()) daySection.addView(emptyDayCard(if (date == LocalDate.now()) "Hoy queda sin sesión prevista." else "No hay entrenamientos previstos para este día."))
        else sessions.forEach { workout -> daySection.addView(workoutCard(workout, date), LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(9) }) }
        list.addView(daySection, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })
    }

    private fun updateSelectedFromScroll(y: Int) {
        val visible = (0 until list.childCount).map { list.getChildAt(it) }.firstOrNull { child -> child.tag is LocalDate && child.bottom > y + dp(8) } ?: return
        val date = visible.tag as LocalDate
        if (date != selectedDate) { selectedDate = date; windowStart = date; renderDayRail() }
        if (y <= dp(24)) prependPreviousDays()
    }

    private fun prependPreviousDays() {
        if (loadingPreviousDays) return
        val oldestPlan = WorkoutData.earliestPlanDate(this) ?: return
        if (firstLoadedDate <= oldestPlan) return
        val anchor = (list.getChildAt(0)?.tag as? LocalDate) ?: firstLoadedDate
        val screenOffset = list.getChildAt(0)?.top?.minus(timelineScroll.scrollY) ?: 0
        firstLoadedDate = maxOf(oldestPlan, firstLoadedDate.minusDays(7))
        loadingPreviousDays = true
        rebuildDayStream(anchor, offset = screenOffset)
        list.post { loadingPreviousDays = false }
    }

    private fun scrollToDate(date: LocalDate, offset: Int = 0) {
        val child = (0 until list.childCount).map { list.getChildAt(it) }.firstOrNull { it.tag == date } ?: return
        timelineScroll.smoothScrollTo(0, (child.top - offset).coerceAtLeast(0))
    }

    private fun scrollToWorkout(item: ScheduledWorkout) {
        val card = list.findViewWithTag<View>(item) ?: run { scrollToDate(item.date); return }
        val position = android.graphics.Rect(0, 0, card.width, card.height)
        list.offsetDescendantRectToMyCoords(card, position)
        timelineScroll.smoothScrollTo(0, position.top)
    }

    private fun jumpToDate(date: LocalDate) {
        selectedDate = date
        if (date < firstLoadedDate) { firstLoadedDate = date.minusDays(6); rebuildDayStream(date) }
        else if (date > lastLoadedDate) { lastLoadedDate = date.plusDays(6); rebuildDayStream(date) }
        else if ((0 until list.childCount).none { list.getChildAt(it).tag == date }) rebuildDayStream(date)
        else scrollToDate(date)
        renderDayRail()
    }

    private fun showPreviousDays() {
        moveDayCarousel(-1)
    }

    private fun showNextDays(navigate: Boolean = false) {
        val target = if (navigate) selectedDate.plusDays(1) else lastLoadedDate.plusDays(1)
        val repeats = WorkoutData.repeatsWeekly(this)
        val lastPlanned = WorkoutData.lastDatedPlan(this)
        if (navigate && !repeats && lastPlanned != null && target > lastPlanned) { firstLoadedDate = target; lastLoadedDate = target.plusDays(6) }
        else if (target > lastLoadedDate) lastLoadedDate = maxOf(lastLoadedDate.plusDays(7), target.plusDays(6))
        selectedDate = target
        windowStart = target
        rebuildDayStream(target)
        renderDayRail()
    }

    private fun moveDayCarousel(direction: Int) {
        val target = selectedDate.plusDays(direction.toLong())
        selectedDate = target; windowStart = target
        var rebuild = false
        if (target < firstLoadedDate) { firstLoadedDate = target.minusDays(6); rebuild = true }
        if (target > lastLoadedDate) { lastLoadedDate = target.plusDays(6); rebuild = true }
        if (rebuild || (0 until list.childCount).none { list.getChildAt(it).tag == target }) rebuildDayStream(target)
        else timelineScroll.post { scrollToDate(target) }
        renderDayRail()
    }

    private fun emptyDayCard(message: String): MaterialCardView = MaterialCardView(this).apply {
        radius = dp(16).toFloat(); cardElevation = 0f; setCardBackgroundColor(0xFFF3EEE8.toInt())
        val row = LinearLayout(this@WorkoutActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(13), dp(14), dp(13)) }
        row.addView(TextView(this@WorkoutActivity).apply { text = "○"; textSize = 18f; setTextColor(0xFF819087.toInt()) }, LinearLayout.LayoutParams(dp(28), -2))
        row.addView(TextView(this@WorkoutActivity).apply { text = message; textSize = 14f; setTextColor(AppStyle.muted) })
        addView(row)
    }

    private fun workoutCard(workout: Workout, date: LocalDate): MaterialCardView {
        val card = MaterialCardView(this).apply {
            radius = dp(18).toFloat(); cardElevation = 0f; setCardBackgroundColor(0xFFE7F3ED.toInt()); isClickable = true; isFocusable = true
            tag = ScheduledWorkout(workout, date)
            if (ScheduledWorkout(workout, date) == focusedWorkout) { strokeWidth = dp(2); setStrokeColor(0xFF80A797.toInt()) }
            contentDescription = "${workout.category}, ${WorkoutPresentation.displayTitle(workout)}. Toca para ver detalles"
            setOnClickListener { showWorkout(workout, date) }
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(13)) }
        val meta = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (workout.time.isNotBlank()) meta.addView(TextView(this).apply {
            text = workout.time; textSize = 15f; setTextColor(0xFF245E54.toInt()); setTypeface(null, android.graphics.Typeface.BOLD)
        })
        meta.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 1f))
        meta.addView(TextView(this).apply {
            text = workout.category.uppercase(java.util.Locale("es", "ES")); textSize = 11f; setTextColor(0xFF245E54.toInt()); setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(9), dp(5), dp(9), dp(5)); background = rounded(AppStyle.white, 12f)
        })
        body.addView(meta)
        body.addView(TextView(this).apply {
            text = WorkoutPresentation.displayTitle(workout); textSize = 19f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(8), 0, dp(4))
        })
        body.addView(TextView(this).apply {
            text = WorkoutPresentation.exercisePreview(workout); textSize = 14f; setTextColor(AppStyle.muted); maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, 0) }
        actions.addView(TextView(this).apply {
            val completion = PlanCompletion.workout(this@WorkoutActivity, ScheduledWorkout(workout, date))
            text = when (completion) { PlanCompletion.DONE -> "✓ Cumplido · Detalles →"; PlanCompletion.SKIPPED -> "– No realizado · Detalles →"; else -> "◷ Pendiente · Detalles →" }
            textSize = 13f; setTextColor(AppStyle.muted); contentDescription = "Estado: $text. Toca para ver detalles y actualizarlo"
            setOnClickListener { showWorkout(workout, date) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(TextView(this).apply {
            text = "✎  Editar"; textSize = 13f; setTextColor(0xFF245E54.toInt()); setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.END; contentDescription = "Editar ${WorkoutPresentation.displayTitle(workout)}"
            setOnClickListener { editWorkout(date, workout) }
        })
        body.addView(actions)
        card.addView(body)
        return card
    }

    private fun navDateButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label; gravity = Gravity.CENTER; textSize = 25f; setTextColor(AppStyle.ink); background = rounded(AppStyle.white, 14f)
        setOnClickListener { action() }
    }.also { it.layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(5) } }

    private fun showCreateMenu(anchor: android.view.View? = null) {
        RitmoActionSheet.show(this, "Añadir entrenamiento", "Elige cómo quieres preparar tu próxima sesión", listOf(
            RitmoSheetChoice("＋", "Añadir sesión", "Escribir la rutina manualmente") { addWorkout(selectedDate) },
            RitmoSheetChoice("▤", "Importar un PDF", "Leer un plan de entrenamiento") { pickPdf() },
            RitmoSheetChoice("{ }", "Pegar Markdown o JSON", "Pegar un plan generado o una plantilla") { importWorkouts() }
        ))
    }

    private fun bottomNavigation() = BottomNavigationView(this).apply {
        menu.add(android.view.Menu.NONE, NAV_MENU, android.view.Menu.NONE, "Menú").setIcon(R.drawable.ic_restaurant_24)
        menu.add(android.view.Menu.NONE, NAV_TRAINING, android.view.Menu.NONE, "Entrenamientos").setIcon(R.drawable.ic_workout_24)
        selectedItemId = NAV_TRAINING
        setOnItemSelectedListener { item ->
            if (item.itemId == NAV_MENU) finish()
            true
        }
    }

    private fun showSettings(anchor: android.view.View) {
        RitmoActionSheet.show(this, "Ritmo", "Planifica tu día a día", listOf(
            RitmoSheetChoice("◔", "Progreso", "Ver cómo va tu planificación") { startActivity(Intent(this, DashboardActivity::class.java)) },
            RitmoSheetChoice("▦", "Calendario", "Consultar sesiones anteriores") { openCalendar() },
            RitmoSheetChoice("☀", "Menú", "Volver a tus comidas") { finish() },
            RitmoSheetChoice("⚙", "Ajustes", "Personalizar preferencias") { startActivity(Intent(this, SettingsActivity::class.java)) }
        ))
    }

    private fun openCalendar() {
        startActivityForResult(Intent(this, CalendarActivity::class.java)
            .putExtra(CalendarActivity.EXTRA_SELECTED_DATE, selectedDate.toString())
            .putExtra(CalendarActivity.EXTRA_PLAN_TYPE, CalendarActivity.PLAN_TRAINING), calendarRequest)
    }

    private fun addWorkout(date: LocalDate) = editWorkout(date, null)

    private fun editWorkout(date: LocalDate, existing: Workout?) {
        val category = field("Tipo · gimnasio, carrera, movilidad…", existing?.category.orEmpty())
        val title = field("Nombre de la sesión", existing?.let(WorkoutPresentation::displayTitle).orEmpty())
        val time = field("Hora · opcional, HH:mm", existing?.time.orEmpty())
        val duration = field("Duración · por ejemplo 45–55 min", existing?.duration.orEmpty())
        val intensity = field("Intensidad · RPE u otra escala", existing?.intensity.orEmpty())
        val warmUp = field("Calentamiento", existing?.warmUp.orEmpty())
        val exercises = field("Ejercicios, series, repeticiones o distancia", existing?.exercises.orEmpty()).apply { minLines = 4; gravity = Gravity.TOP }
        val coolDown = field("Vuelta a la calma", existing?.coolDown.orEmpty())
        val notes = field("Objetivo o notas", existing?.notes.orEmpty())
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(4), dp(8), 0)
            addView(category); addView(title); addView(time); addView(duration); addView(intensity); addView(warmUp); addView(exercises); addView(coolDown); addView(notes)
        }
        val dialog = AlertDialog.Builder(this).setTitle("${if (existing == null) "Añadir sesión" else "Editar sesión"} · ${date.format(DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale("es", "ES")))}")
            .setView(box).setNegativeButton("Cancelar", null).setPositiveButton("Guardar", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val enteredTitle = title.text.toString().trim()
                val enteredTime = time.text.toString().trim()
                if (enteredTitle.isBlank()) { title.error = "Escribe el nombre de la sesión"; return@setOnClickListener }
                if (enteredTime.isNotBlank() && !enteredTime.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d"))) {
                    time.error = "Usa HH:mm, por ejemplo 18:30"; return@setOnClickListener
                }
                val items = WorkoutData.day(this, date).toMutableList()
                existing?.let { items.remove(it) }
                items += Workout(date.dayOfWeek.value, category.text.toString().trim().ifBlank { "Entrenamiento" }, enteredTitle,
                    exercises.text.toString().trim(), enteredTime, duration.text.toString().trim(), intensity.text.toString().trim(), warmUp.text.toString().trim(), coolDown.text.toString().trim(), notes.text.toString().trim())
                WorkoutData.saveDay(this, date, items)
                render(); dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showWorkout(workout: Workout, date: LocalDate) {
        val fullDate = date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy", java.util.Locale("es", "ES"))).replaceFirstChar { it.uppercase() }
        val subtitle = listOf(fullDate, workout.category, workout.time).filter(String::isNotBlank).joinToString(" · ")
        val items = listOf(
            RitmoDetailItem("Ejercicios", workout.exercises.ifBlank { "Aún no has añadido ejercicios." }),
            RitmoDetailItem("Duración", workout.duration),
            RitmoDetailItem("Intensidad", workout.intensity),
            RitmoDetailItem("Calentamiento", workout.warmUp),
            RitmoDetailItem("Vuelta a la calma", workout.coolDown),
            RitmoDetailItem("Objetivo y notas", workout.notes)
        )
        RitmoDetailsSheet.show(this, WorkoutPresentation.displayTitle(workout), subtitle, items,
            onEdit = { editWorkout(date, workout) },
            onDelete = {
                AlertDialog.Builder(this).setTitle("Eliminar sesión")
                    .setMessage("¿Quieres eliminar ${WorkoutPresentation.displayTitle(workout)} de este día?")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Eliminar") { _, _ ->
                val items = WorkoutData.day(this, date).toMutableList()
                val index = items.indexOf(workout)
                if (index >= 0) items.removeAt(index)
                WorkoutData.saveDay(this, date, items); render()
                    }.show()
            },
            completionStatus = PlanCompletion.workout(this, ScheduledWorkout(workout, date)),
            onCompletionChange = { status ->
                PlanCompletion.setWorkout(this, ScheduledWorkout(workout, date), status)
                render()
            })
    }

    private fun field(hint: String, initial: String = "") = EditText(this).apply { this.hint = hint; setText(initial); textSize = 15f }

    private fun pickPdf() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "application/pdf" }
        startActivityForResult(intent, pdfRequest)
    }

    private fun downloadTemplate() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "text/markdown"; putExtra(Intent.EXTRA_TITLE, "plantilla_entrenamiento_semanal.md")
        }
        startActivityForResult(intent, templateRequest)
    }

    private fun chooseWeekDate(initial: LocalDate, onChosen: (LocalDate) -> Unit) {
        val picker = DatePickerDialog(this, { _, year, month, day ->
            val chosen = LocalDate.of(year, month + 1, day)
            val monday = chosen.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            onChosen(monday)
        }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
        picker.setTitle("Elige un día de esa semana")
        picker.show()
    }

    private fun importWorkouts() {
        showImportEditor("Pegar plan de entrenamiento", "", "Pega Markdown o JSON. Puedes omitir la hora si no quieres programar recordatorios para esa sesión.", "texto")
    }

    private fun showImportEditor(title: String, initial: String, help: String, source: String) {
        val instructions = TextView(this).apply { text = help; textSize = 14f; setTextColor(AppStyle.muted); setPadding(dp(8), dp(8), dp(8), dp(10)) }
        val input = EditText(this).apply {
            hint = "Pega aquí el plan en Markdown o JSON"; gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 12; maxLines = 18; textSize = 13f; setText(initial)
        }
        val error = TextView(this).apply { setTextColor(0xFFB3261E.toInt()); textSize = 13f }
        val template = MaterialButton(this).apply { text = "Descargar plantilla Markdown"; setOnClickListener { downloadTemplate() } }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), 0)
            addView(instructions); addView(template, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            addView(ScrollView(this@WorkoutActivity).apply { addView(input) }, LinearLayout.LayoutParams(-1, dp(320))); addView(error)
        }
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(content)
            .setNegativeButton("Cancelar", null).setNeutralButton("Copiar texto", null).setPositiveButton("Continuar", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Plan de entrenamiento", input.text.toString()))
                Toast.makeText(this, "Texto copiado", Toast.LENGTH_SHORT).show()
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                try {
                    val imported = WorkoutData.parseImport(input.text.toString())
                    val importedStart = WorkoutData.importedWeekStart(input.text.toString())
                    val confirm: (LocalDate) -> Unit = { start ->
                        AlertDialog.Builder(this).setTitle("Guardar plan semanal")
                            .setMessage("Se aplicarán ${imported.size} sesiones desde el lunes ${start.format(DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale("es", "ES")))} y se repetirán cada semana hasta que importes otro plan. Las ediciones de días anteriores se conservan.")
                            .setNegativeButton("Volver", null)
                            .setPositiveButton("Guardar plan") { _, _ ->
                                WorkoutData.saveWeek(this, start, imported)
                                selectedDate = start; windowStart = start; render(); dialog.dismiss()
                                Toast.makeText(this, "Plan de entrenamiento guardado", Toast.LENGTH_SHORT).show()
                            }.show()
                    }
                    if (importedStart != null) confirm(importedStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
                    else chooseWeekDate(LocalDate.now(), confirm)
                } catch (e: IllegalArgumentException) {
                    error.text = e.message ?: "No se pudo importar. Revisa el formato."
                }
            }
        }
        dialog.show()
    }

    @Deprecated("Uses the platform document picker for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == calendarRequest && resultCode == RESULT_OK) {
            data?.getStringExtra(CalendarActivity.EXTRA_SELECTED_DATE)?.let { raw ->
                runCatching { LocalDate.parse(raw) }.getOrNull()?.let { selectedDate = it; windowStart = it; render() }
            }
            return
        }
        if (requestCode == templateRequest && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            runCatching { contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(WorkoutData.templateMarkdown()) } }
                .onSuccess { Toast.makeText(this, "Plantilla guardada", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(this, "No se pudo guardar la plantilla", Toast.LENGTH_LONG).show() }
            return
        }
        if (requestCode != pdfRequest || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        try {
            val extracted = PdfMenuImporter.extractText(this, uri)
            val parsed = WorkoutPdfImporter.parse(extracted)
            val summary = parsed.joinToString("\n\n") { item ->
                "${item.date.format(DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale("es", "ES")))} · ${item.workout.title}\n${listOf(item.workout.duration, item.workout.intensity).filter(String::isNotBlank).joinToString(" · ")}\n${item.workout.exercises.take(180)}"
            }
            AlertDialog.Builder(this).setTitle("Revisa el plan · ${parsed.size} sesiones")
                .setMessage(summary + "\n\nSe guardarán en estas fechas sin repetirse automáticamente.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Importar") { _, _ ->
                    WorkoutData.saveDated(this, parsed)
                    selectedDate = parsed.first().date; windowStart = selectedDate; render()
                    Toast.makeText(this, "${parsed.size} sesiones importadas", Toast.LENGTH_SHORT).show()
                }.show()
        } catch (e: Exception) {
            AlertDialog.Builder(this).setTitle("No se pudo leer el PDF")
                .setMessage(e.message ?: "Comprueba que el PDF tenga texto seleccionable.")
                .setPositiveButton("Entendido", null).show()
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Float = 20f) = AppStyle.run { this@WorkoutActivity.roundRect(color, radius) }

    companion object {
        const val EXTRA_OPEN_DATE = "open_training_date"
        const val EXTRA_OPEN_TITLE = "open_training_title"
        const val EXTRA_SHOW_CREATE = "show_training_create"
        private const val ACTION_ADD = 1
        private const val ACTION_PDF = 2
        private const val ACTION_PASTE = 3
        private const val NAV_MENU = 10
        private const val NAV_TRAINING = 11
    }
}

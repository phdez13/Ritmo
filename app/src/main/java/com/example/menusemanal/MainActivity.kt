package com.ritmo.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.ViewGroup
import android.widget.*
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek

class MainActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var dayRail: LinearLayout
    private lateinit var timelineScroll: ScrollView
    private val pdfRequest = 811
    private val templateRequest = 812
    private val calendarRequest = 813
    private var selectedDate: LocalDate = LocalDate.now()
    private var windowStart: LocalDate = LocalDate.now()
    private var firstLoadedDate: LocalDate = LocalDate.now()
    private var lastLoadedDate: LocalDate = LocalDate.now().plusDays(6)
    private var focusedMeal: ScheduledMeal? = null
    private var loadingPreviousDays = false

    override fun onResume() {
        super.onResume()
        MenuWidget.refresh(this)
        MealReminderScheduler.scheduleNext(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val requestedDate = (intent.getStringExtra(EXTRA_OPEN_DATE) ?: intent.getStringExtra(MenuWidget.EXTRA_MEAL_DATE))
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val restoredDate = if (isChangingConfigurations) savedInstanceState?.getString("selected_date")
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } else null
        selectedDate = requestedDate ?: restoredDate ?: LocalDate.now()
        firstLoadedDate = selectedDate
        lastLoadedDate = selectedDate.plusDays(6)
        windowStart = if (isChangingConfigurations) savedInstanceState?.getString("window_start")
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: selectedDate else selectedDate
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(12)); setBackgroundColor(AppStyle.cream) }
        root.setOnApplyWindowInsetsListener { view, insets ->
            val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).top else insets.systemWindowInsetTop
            val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).bottom else insets.systemWindowInsetBottom
            view.setPadding(dp(18), dp(18) + top, dp(18), dp(12) + bottom)
            insets
        }
        val toolbar = MaterialToolbar(this).apply {
            title = "Menú"
            setNavigationIcon(R.drawable.ic_menu_24)
            navigationContentDescription = "Calendario y ajustes"
            setNavigationOnClickListener { showNavigationMenu(this) }
            setBackgroundColor(AppStyle.cream)
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, dp(64)))
        dayRail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(6)); setBackgroundColor(AppStyle.cream) }
        root.addView(dayRail, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        val contentFrame = FrameLayout(this)
        val scroll = ScrollView(this).apply { clipToPadding = false }
        timelineScroll = scroll
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(92)) }
        scroll.addView(list)
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> updateSelectedFromScroll(y) }
        contentFrame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        val addFab = FloatingActionButton(this).apply {
            contentDescription = "Crear o importar contenido del menú"
            setImageResource(R.drawable.ic_add_24)
            backgroundTintList = ColorStateList.valueOf(0xFF245E54.toInt())
            imageTintList = ColorStateList.valueOf(AppStyle.white)
            setOnClickListener { showCreateMenu(this) }
        }
        contentFrame.addView(addFab, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.END or Gravity.BOTTOM).apply {
            marginEnd = dp(16); bottomMargin = dp(16)
        })
        root.addView(contentFrame, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bottomNavigation(), LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)
        val mealName = intent.getStringExtra(MenuWidget.EXTRA_MEAL_NAME)
        val mealTime = intent.getStringExtra(MenuWidget.EXTRA_MEAL_TIME)
        val dateString = intent.getStringExtra(MenuWidget.EXTRA_MEAL_DATE) ?: intent.getStringExtra(EXTRA_OPEN_DATE)
        val targetDate = dateString?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        PlanData.day(this, selectedDate) // Runs the one-time migration before the date rail is drawn.
        val requestedMeal = if (mealName != null && targetDate != null) {
            PlanData.day(this, targetDate).firstOrNull { it.name == mealName && (mealTime == null || it.time == mealTime) }
                ?.let { ScheduledMeal(it, targetDate) }
        } else null
        val initialFocus = requestedMeal ?: PlanData.mealTimeFocus(PlanData.history(this)).highlighted
        val anchorDate = initialFocus?.date ?: selectedDate
        firstLoadedDate = minOf(selectedDate, anchorDate.minusDays(7))
        lastLoadedDate = maxOf(selectedDate.plusDays(6), anchorDate.plusDays(6))
        render(initialFocus)
        if (requestedMeal != null) list.post {
            PlanData.day(this, targetDate!!).firstOrNull { it.name == mealName && (mealTime == null || it.time == mealTime) }?.let { showDetails(it, targetDate) }
        }
        if (intent.getBooleanExtra(EXTRA_SHOW_CREATE, false)) list.post { showCreateMenu() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selected_date", selectedDate.toString())
        outState.putString("window_start", windowStart.toString())
        super.onSaveInstanceState(outState)
    }

    private fun render(focus: ScheduledMeal? = null) {
        focusedMeal = focus
        renderDayRail()
        rebuildDayStream(selectedDate, focusMeal = focus)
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
        val plannedDates = PlanData.hasPlans(this, selectedDate, selectedDate.plusDays(6))
        (0..6).forEach { offset ->
            val date = selectedDate.plusDays(offset.toLong())
            val planned = date in plannedDates
            val picked = date == selectedDate
            val chip = FrameLayout(this).apply {
                background = rounded(if (picked) 0xFF245E54.toInt() else if (planned) 0xFFE7F3ED.toInt() else AppStyle.white, 15f)
                contentDescription = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale("es", "ES"))) + if (planned) ", con comidas previstas" else ", sin comidas previstas"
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

    private fun rebuildDayStream(scrollTo: LocalDate, offset: Int = 0, focusMeal: ScheduledMeal? = null) {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val lastPlanned = PlanData.history(this).maxOfOrNull { it.date }
        val neededEnd = maxOf(LocalDate.now(), scrollTo, focusMeal?.date ?: scrollTo, lastPlanned ?: scrollTo)
        val streamEnd = minOf(lastLoadedDate, neededEnd)
        if (!streamEnd.isBefore(firstLoadedDate)) {
            var date = firstLoadedDate
            while (!date.isAfter(streamEnd)) { addMealDay(date); date = date.plusDays(1) }
        }
        val more = lastPlanned != null && lastPlanned > lastLoadedDate
        if (more) list.addView(MaterialButton(this).apply { text = "Seguir viendo días"; setOnClickListener { showNextDays() } },
            LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8); bottomMargin = dp(14) })
        else if (lastPlanned != null && lastPlanned >= firstLoadedDate) list.addView(TextView(this).apply {
            text = "Hasta aquí llega tu planificación."; textSize = 13f; setTextColor(AppStyle.muted); gravity = Gravity.CENTER; setPadding(dp(16), dp(10), dp(16), dp(24))
        })
        list.post { if (focusMeal != null) scrollToMeal(focusMeal) else scrollToDate(scrollTo, offset) }
    }

    private fun addMealDay(date: LocalDate) {
        val daySection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; tag = date }
        val fullDate = date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", java.util.Locale("es", "ES"))).replaceFirstChar { it.uppercase() }
        daySection.addView(TextView(this).apply {
            text = fullDate; textSize = 16f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(2), dp(12), dp(2), dp(10))
        })
        val meals = PlanData.day(this, date).sortedBy { it.time }
        if (meals.isEmpty()) daySection.addView(emptyDayCard(if (date == LocalDate.now()) "Hoy queda sin comidas previstas." else "No hay comidas previstas para este día."))
        else meals.forEach { meal -> daySection.addView(mealCard(meal, date), LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(9) }) }
        list.addView(daySection, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })
    }

    private fun updateSelectedFromScroll(y: Int) {
        val visible = (0 until list.childCount).map { list.getChildAt(it) }.firstOrNull { child ->
            child.tag is LocalDate && child.bottom > y + dp(8)
        } ?: return
        val date = visible.tag as LocalDate
        if (date != selectedDate) { selectedDate = date; windowStart = date; renderDayRail() }
        if (y <= dp(24)) prependPreviousDays()
    }

    private fun prependPreviousDays() {
        if (loadingPreviousDays) return
        val oldestPlan = PlanData.history(this).minOfOrNull { it.date } ?: return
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

    private fun scrollToMeal(item: ScheduledMeal) {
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
        val lastPlanned = PlanData.history(this).maxOfOrNull { it.date }
        if (navigate && lastPlanned != null && target > lastPlanned) { firstLoadedDate = target; lastLoadedDate = target.plusDays(6) }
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
        val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(13), dp(14), dp(13)) }
        row.addView(TextView(this@MainActivity).apply { text = "○"; textSize = 18f; setTextColor(0xFF819087.toInt()) }, LinearLayout.LayoutParams(dp(28), -2))
        row.addView(TextView(this@MainActivity).apply { text = message; textSize = 14f; setTextColor(AppStyle.muted) })
        addView(row)
    }

    private fun mealCard(meal: Meal, date: LocalDate): MaterialCardView {
        val card = MaterialCardView(this).apply {
            radius = dp(18).toFloat(); cardElevation = 0f; setCardBackgroundColor(0xFFFFF3E9.toInt()); isClickable = true; isFocusable = true
            tag = ScheduledMeal(meal, date)
            if (ScheduledMeal(meal, date) == focusedMeal) { strokeWidth = dp(2); setStrokeColor(0xFF80A797.toInt()) }
            contentDescription = "${MealMoments.labelFor(meal.slot)}, ${displayMealName(meal)}. Toca para ver detalles"
            setOnClickListener { showDetails(meal, date) }
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(13)) }
        val meta = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        meta.addView(TextView(this).apply { text = meal.time; textSize = 15f; setTextColor(0xFF245E54.toInt()); setTypeface(null, android.graphics.Typeface.BOLD) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        meta.addView(TextView(this).apply {
            text = MealMoments.labelFor(meal.slot).uppercase(); textSize = 11f; setTextColor(0xFF245E54.toInt()); setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(9), dp(5), dp(9), dp(5)); background = rounded(AppStyle.green, 12f)
        })
        body.addView(meta)
        body.addView(TextView(this).apply {
            text = displayMealName(meal); textSize = 19f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(7), 0, dp(4)); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val cardDescription = meal.description.ifBlank { meal.ingredients.takeUnless { isDuplicateDescription(meal) }.orEmpty() }
        if (cardDescription.isNotBlank()) body.addView(TextView(this).apply {
            text = cardDescription; textSize = 14f; setTextColor(AppStyle.muted); maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (meal.calories.isNotBlank()) body.addView(TextView(this).apply { text = "${meal.calories} kcal"; textSize = 13f; setTextColor(AppStyle.muted); setPadding(0, dp(6), 0, 0) })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, 0) }
        actions.addView(TextView(this).apply {
            val completion = PlanCompletion.meal(this@MainActivity, ScheduledMeal(meal, date))
            text = when (completion) { PlanCompletion.DONE -> "✓ Cumplida · Detalles →"; PlanCompletion.SKIPPED -> "– No realizada · Detalles →"; else -> "◷ Pendiente · Detalles →" }
            textSize = 13f; setTextColor(AppStyle.muted); contentDescription = "Estado: $text. Toca para ver detalles y actualizarlo"
            setOnClickListener { showDetails(meal, date) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(TextView(this).apply {
            text = "✎  Editar"; textSize = 13f; setTextColor(0xFF245E54.toInt()); setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.END; contentDescription = "Editar ${displayMealName(meal)}"
            setOnClickListener { editMeal(date, meal) }
        })
        body.addView(actions)
        card.addView(body)
        return card
    }

    private fun displayMealName(meal: Meal): String = MealPresentation.displayName(meal)

    private fun isDuplicateDescription(meal: Meal): Boolean = MealPresentation.descriptionIsDuplicate(meal)

    private fun navDateButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label; gravity = Gravity.CENTER; textSize = 25f; setTextColor(AppStyle.ink); background = rounded(AppStyle.white, 14f)
        setOnClickListener { action() }
    }.also { it.layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(5) } }

    private fun showCreateMenu(anchor: android.view.View? = null) {
        RitmoActionSheet.show(this, "Añadir al menú", "Elige cómo quieres incorporar tus comidas", listOf(
            RitmoSheetChoice("＋", "Añadir comida", "Completar los datos a mano") { addMeal(selectedDate) },
            RitmoSheetChoice("▤", "Importar un PDF", "Leer un plan que ya tienes") { pickPdf() },
            RitmoSheetChoice("{ }", "Pegar Markdown o JSON", "Pegar un plan generado o una plantilla") { importWeek() }
        ))
    }

    private fun bottomNavigation() = BottomNavigationView(this).apply {
        menu.add(android.view.Menu.NONE, NAV_MENU, android.view.Menu.NONE, "Menú").setIcon(R.drawable.ic_restaurant_24)
        menu.add(android.view.Menu.NONE, NAV_TRAINING, android.view.Menu.NONE, "Entrenamientos").setIcon(R.drawable.ic_workout_24)
        selectedItemId = NAV_MENU
        setOnItemSelectedListener { item ->
            if (item.itemId == NAV_TRAINING) startActivity(Intent(this@MainActivity, WorkoutActivity::class.java))
            true
        }
    }

    private fun showNavigationMenu(anchor: android.view.View) {
        RitmoActionSheet.show(this, "Ritmo", "Planifica tu día a día", listOf(
            RitmoSheetChoice("◔", "Progreso", "Ver cómo va tu planificación") { startActivity(Intent(this, DashboardActivity::class.java)) },
            RitmoSheetChoice("▦", "Calendario", "Consultar planes anteriores") { openCalendar() },
            RitmoSheetChoice("🏋", "Entrenamientos", "Abrir el otro espacio de planificación") { startActivity(Intent(this, WorkoutActivity::class.java)) },
            RitmoSheetChoice("⚙", "Ajustes", "Personalizar horarios y preferencias") { startActivity(Intent(this, SettingsActivity::class.java)) }
        ))
    }

    private fun openCalendar() {
        startActivityForResult(Intent(this, CalendarActivity::class.java).putExtra(CalendarActivity.EXTRA_SELECTED_DATE, selectedDate.toString()), calendarRequest)
    }

    private fun addMeal(date: LocalDate) = editMeal(date, null)

    private fun editMeal(date: LocalDate, existing: Meal?) {
        val slotIds = MealMoments.all.map { it.id }
        val slotSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, MealMoments.all.map { it.label })
            setSelection(slotIds.indexOf(existing?.slot).coerceAtLeast(0))
        }
        val time = field("Hora (HH:mm)", existing?.time ?: MealMoments.time(this, MealMoments.all[0].id))
        slotSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                if (existing == null) time.setText(MealMoments.time(this@MainActivity, slotIds[position]))
            }
        }
        val name = field("Nombre del plato", existing?.let(::displayMealName).orEmpty())
        val description = field("Descripción (opcional)", existing?.description.orEmpty()).apply { minLines = 2; gravity = Gravity.TOP }
        val ingredients = field("Ingredientes y cantidades (opcional)", existing?.ingredients.orEmpty()).apply { minLines = 2; gravity = Gravity.TOP }
        val calories = field("Calorías · kcal (opcional)", existing?.calories.orEmpty())
        val link = field("Enlace a receta (opcional)", existing?.link.orEmpty())
        val dialog = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(12), dp(24), dp(20)); setBackgroundColor(0xFFFFFBF7.toInt())
        }
        box.addView(View(this).apply { background = AppStyle.run { this@MainActivity.roundRect(0xFFD8D0C7.toInt(), 4f) } }, LinearLayout.LayoutParams(dp(36), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(18) })
        box.addView(TextView(this).apply { text = "${if (existing == null) "Nueva comida" else "Editar comida"}"; textSize = 22f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD) })
        box.addView(TextView(this).apply { text = date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", java.util.Locale("es", "ES"))).replaceFirstChar { it.uppercase() }; textSize = 14f; setTextColor(AppStyle.muted); setPadding(0, dp(3), 0, dp(14)) })
        val fields = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fields.addView(TextView(this).apply { text = "MOMENTO"; textSize = 11f; setTextColor(0xFF47766C.toInt()); setTypeface(null, android.graphics.Typeface.BOLD); setPadding(dp(4), dp(4), 0, dp(2)) })
        fields.addView(slotSpinner)
        fields.addView(materialField("Plato", name))
        fields.addView(materialField("Hora · HH:mm", time))
        fields.addView(materialField("Descripción", description))
        fields.addView(materialField("Ingredientes y cantidades", ingredients))
        fields.addView(materialField("Calorías · kcal", calories))
        fields.addView(materialField("Enlace a receta", link))
        val scroll = ScrollView(this).apply { isFillViewport = false; addView(fields) }
        box.addView(scroll, LinearLayout.LayoutParams(-1, dp(440)))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END; setPadding(0, dp(12), 0, 0) }
        actions.addView(MaterialButton(this).apply { text = "Cancelar"; setOnClickListener { dialog.dismiss() } })
        actions.addView(MaterialButton(this).apply { text = "Guardar"; setOnClickListener {
            val enteredName = name.text.toString().trim()
            val enteredTime = time.text.toString().trim()
            if (enteredName.isBlank()) { name.error = "Escribe el nombre del plato"; return@setOnClickListener }
            if (!enteredTime.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d"))) { time.error = "Usa HH:mm, por ejemplo 14:00"; return@setOnClickListener }
            val items = PlanData.day(this@MainActivity, date).toMutableList()
            existing?.let { items.remove(it) }
            items += Meal(date.dayOfWeek.value, enteredTime, enteredName, ingredients.text.toString().trim(), calories.text.toString().trim(), slotIds[slotSpinner.selectedItemPosition], true, link.text.toString().trim(), description.text.toString().trim())
            PlanData.saveDay(this@MainActivity, date, items)
            dialog.dismiss(); render()
        } }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        box.addView(actions)
        dialog.setContentView(box)
        dialog.show()
    }

    private fun materialField(label: String, editText: EditText): TextInputLayout = TextInputLayout(this).apply {
        hint = label; boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        setBoxCornerRadii(dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat())
        addView(editText, -1, -2)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun field(hintText: String, initial: String = ""): EditText = TextInputEditText(this).apply { setText(initial); textSize = 15f; if (hintText.startsWith("Calorías")) inputType = InputType.TYPE_CLASS_NUMBER }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Float = 20f) = AppStyle.run { this@MainActivity.roundRect(color, radius) }

    private fun pickPdf() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "application/pdf" }
        startActivityForResult(intent, pdfRequest)
    }

    private fun downloadTemplate() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/markdown"
            putExtra(Intent.EXTRA_TITLE, "plantilla_menu_semanal.md")
        }
        startActivityForResult(intent, templateRequest)
    }

    private fun chooseWeekDate(initial: LocalDate, onChosen: (LocalDate) -> Unit) {
        val date = DatePickerDialog(this, { _, year, month, day ->
            val chosen = LocalDate.of(year, month + 1, day)
            val monday = chosen.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            if (chosen != monday) Toast.makeText(this, "La semana empieza el lunes ${monday.dayOfMonth}/${monday.monthValue}", Toast.LENGTH_SHORT).show()
            onChosen(monday)
        }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
        date.setTitle("Elige un día de esa semana")
        date.show()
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
            runCatching { contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(MenuData.templateMarkdown(MenuData.servingLabel(this))) } }
                .onSuccess { Toast.makeText(this, "Plantilla guardada", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(this, "No se pudo guardar la plantilla", Toast.LENGTH_LONG).show() }
            return
        }
        if (requestCode != pdfRequest || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        try {
            val extracted = PdfMenuImporter.extractText(this, uri)
            val parsed = runCatching { PdfMenuImporter.parse(extracted) }.getOrNull()
            val draft = parsed?.let { PdfMenuImporter.toMarkdown(it, MenuData.importedWeekStart(extracted)) } ?: extracted
            val instructions = if (parsed != null) {
                "He detectado ${parsed.size} ingestas. Revisa y corrige este borrador antes de importarlo."
            } else {
                "No he podido separar con seguridad todas las comidas. Revisa el texto o cópialo para pedir a ChatGPT que lo convierta a la plantilla Markdown de esta app; luego pega aquí el resultado."
            }
            showImportEditor("Revisar texto del PDF", draft, instructions, "PDF")
        } catch (e: Exception) {
            AlertDialog.Builder(this).setTitle("No se pudo leer el menú")
                .setMessage(e.message ?: "Comprueba que el PDF tenga texto seleccionable.")
                .setPositiveButton("Entendido", null).show()
        }
    }

    private fun importWeek() {
        showImportEditor("Importar menú", "", "Pega o redacta el plan. Si indicas el momento (Desayuno, Media mañana, Comida, Merienda o Cena), puedes omitir la hora y se aplicará la predefinida en Ajustes.", "texto")
    }

    private fun showImportEditor(title: String, initial: String, help: String, source: String) {
        val instructions = TextView(this).apply { text = help; textSize = 14f; setTextColor(0xFF6D6258.toInt()); setPadding(8, 8, 8, 10) }
        val input = EditText(this).apply {
            hint = "Pega aquí Markdown o JSON"
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 12
            maxLines = 18
            setTextSize(13f)
            setText(initial)
        }
        val error = TextView(this).apply { setTextColor(0xFFB3261E.toInt()); textSize = 13f }
        val template = MaterialButton(this).apply {
            text = "Descargar plantilla Markdown"
            setOnClickListener { downloadTemplate() }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 0, 20, 0)
            addView(instructions)
            addView(template, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            addView(ScrollView(this@MainActivity).apply { addView(input) }, LinearLayout.LayoutParams(-1, dp(320)))
            addView(error)
        }
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(content)
            .setNegativeButton("Cancelar", null).setNeutralButton("Copiar texto", null).setPositiveButton("Continuar", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Texto del menú", input.text.toString()))
                Toast.makeText(this, "Texto copiado", Toast.LENGTH_SHORT).show()
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                try {
                    val imported = MenuData.withDefaultTimes(this, MenuData.parseImport(input.text.toString()))
                    val importedStart = MenuData.importedWeekStart(input.text.toString())
                    val confirm: (LocalDate) -> Unit = { startDate ->
                    AlertDialog.Builder(this)
                        .setTitle("Sustituir menú actual")
                        .setMessage("Se importarán ${imported.size} comidas desde $source para la semana del ${startDate.format(DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale("es", "ES")))}. El menú guardado se reemplazará.")
                        .setNegativeButton("Volver", null)
                        .setPositiveButton("Importar semana") { _, _ ->
                            MenuData.setWeekStart(this, startDate)
                            MenuData.importedServing(input.text.toString())?.let { MenuData.setServingLabel(this, it) }
                            PlanData.saveWeek(this, startDate, imported)
                            selectedDate = startDate
                            windowStart = startDate
                            render()
                            dialog.dismiss()
                            Toast.makeText(this, "Semana importada: ${imported.size} comidas", Toast.LENGTH_LONG).show()
                        }.show()
                    }
                    if (importedStart != null) confirm(importedStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
                    else chooseWeekDate(MenuData.weekStart(this), confirm)
                } catch (e: IllegalArgumentException) {
                    error.text = e.message ?: "No se pudo importar. Revisa el formato."
                }
            }
        }
        dialog.show()
    }

    private fun showDetails(meal: Meal, date: LocalDate = selectedDate) {
        val fullDate = date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy", java.util.Locale("es", "ES"))).replaceFirstChar { it.uppercase() }
        val items = buildList {
            add(RitmoDetailItem("Descripción", meal.description.ifBlank { "Sin descripción añadida." }))
            if (meal.ingredients.isNotBlank() && !isDuplicateDescription(meal)) add(RitmoDetailItem("Ingredientes y cantidades", meal.ingredients))
            add(RitmoDetailItem("Energía", meal.calories.takeIf { it.isNotBlank() }?.let { "$it kcal" } ?: "Sin dato de calorías."))
            if (meal.link.isNotBlank()) add(RitmoDetailItem("Receta", meal.link, isLink = true))
        }
        RitmoDetailsSheet.show(this, displayMealName(meal), "$fullDate · ${meal.time} · ${MealMoments.labelFor(meal.slot)}", items,
            onEdit = { editMeal(date, meal) },
            onDelete = {
                AlertDialog.Builder(this).setTitle("Eliminar comida")
                    .setMessage("¿Quieres eliminar ${displayMealName(meal)} de este día?")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Eliminar") { _, _ ->
                val meals = PlanData.day(this, date).toMutableList()
                val index = meals.indexOf(meal)
                if (index >= 0) meals.removeAt(index)
                PlanData.saveDay(this, date, meals); render()
                    }.show()
            },
            completionStatus = PlanCompletion.meal(this, ScheduledMeal(meal, date)),
            onCompletionChange = { status ->
                PlanCompletion.setMeal(this, ScheduledMeal(meal, date), status)
                render()
            })
    }

    companion object {
        const val EXTRA_OPEN_DATE = "open_plan_date"
        const val EXTRA_SHOW_CREATE = "show_menu_create"
        private const val ACTION_ADD = 1
        private const val ACTION_PDF = 2
        private const val ACTION_PASTE = 3
        private const val NAV_MENU = 10
        private const val NAV_TRAINING = 11
    }
}

package com.ritmo.app

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.setPadding
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

class CalendarActivity : Activity() {
    private lateinit var month: LocalDate
    private lateinit var selected: LocalDate
    private lateinit var monthTitle: TextView
    private lateinit var grid: LinearLayout
    private var trainingMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        trainingMode = intent.getStringExtra(EXTRA_PLAN_TYPE) == PLAN_TRAINING
        selected = intent.getStringExtra(EXTRA_SELECTED_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        month = selected.withDayOfMonth(1)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(AppStyle.cream) }
        root.setOnApplyWindowInsetsListener { view, insets ->
            val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).top else insets.systemWindowInsetTop
            val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).bottom else insets.systemWindowInsetBottom
            view.setPadding(dp(16), top, dp(16), bottom + dp(12))
            insets
        }
        root.addView(MaterialToolbar(this).apply {
            title = if (trainingMode) "Calendario · Entrenamientos" else "Calendario · Menú"
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            navigationContentDescription = "Volver a la agenda"
            setNavigationOnClickListener { finish() }
            setBackgroundColor(AppStyle.cream)
        }, LinearLayout.LayoutParams(-1, dp(56)))
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(16)) }
        content.addView(TextView(this).apply {
            text = if (trainingMode) "Entrenamientos por fecha" else "Menú por fecha"; textSize = 24f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD); setPadding(dp(4), 0, 0, dp(3))
        })
        content.addView(TextView(this).apply {
            text = "Toca un día para consultar lo que estaba planificado."; textSize = 14f; setTextColor(AppStyle.muted); setPadding(dp(4), 0, 0, dp(14))
        })

        val card = MaterialCardView(this).apply { radius = dp(22).toFloat(); cardElevation = 0f; setCardBackgroundColor(AppStyle.white); useCompatPadding = true }
        val calendar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(14)) }
        val monthRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        monthRow.addView(navButton("‹") { month = month.minusMonths(1); renderMonth() })
        monthTitle = TextView(this).apply { gravity = Gravity.CENTER; textSize = 18f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD) }
        monthRow.addView(monthTitle, LinearLayout.LayoutParams(0, dp(44), 1f))
        monthRow.addView(navButton("›") { month = month.plusMonths(1); renderMonth() })
        calendar.addView(monthRow)

        val weekdays = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(4)) }
        listOf("L", "M", "X", "J", "V", "S", "D").forEach { label ->
            weekdays.addView(TextView(this).apply { text = label; gravity = Gravity.CENTER; textSize = 12f; setTextColor(AppStyle.muted); setTypeface(null, android.graphics.Typeface.BOLD) }, LinearLayout.LayoutParams(0, dp(28), 1f))
        }
        calendar.addView(weekdays)
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        calendar.addView(grid)
        card.addView(calendar)
        content.addView(card)

        content.addView(TextView(this).apply {
            text = if (trainingMode) "•  Día con sesión planificada" else "•  Día con comidas planificadas"; textSize = 13f; setTextColor(0xFF245E54.toInt()); setPadding(dp(8), dp(12), dp(8), dp(8))
        })
        content.addView(MaterialButton(this).apply {
            text = "Ir a hoy"
            setOnClickListener { selected = LocalDate.now(); returnSelectedDate() }
        }, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        renderMonth()
    }

    private fun renderMonth() {
        monthTitle.text = month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale("es", "ES"))).replaceFirstChar { it.uppercase() }
        grid.removeAllViews()
        val first = month.withDayOfMonth(1)
        val mondayOffset = first.dayOfWeek.value - DayOfWeek.MONDAY.value
        val firstCell = first.minusDays(mondayOffset.toLong())
        val planned = if (trainingMode) WorkoutData.hasPlans(this, firstCell, firstCell.plusDays(41))
            else PlanData.hasPlans(this, firstCell, firstCell.plusDays(41))
        repeat(6) { week ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            repeat(7) { weekday ->
                val date = firstCell.plusDays((week * 7 + weekday).toLong())
                val inMonth = date.month == month.month
                val selectedDay = date == selected
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    setPadding(0, dp(3), 0, dp(3))
                    background = if (selectedDay) AppStyle.run { this@CalendarActivity.roundRect(0xFF245E54.toInt(), 16f) } else null
                    contentDescription = date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale("es", "ES"))) + if (planned.contains(date)) ", con plan" else ", sin plan"
                    isClickable = true; isFocusable = true
                    setOnClickListener { selected = date; returnSelectedDate() }
                }
                cell.addView(TextView(this).apply {
                    text = date.dayOfMonth.toString(); gravity = Gravity.CENTER; textSize = 14f
                    setTextColor(when { selectedDay -> AppStyle.white; inMonth -> AppStyle.ink; else -> 0xFFB7AFA6.toInt() })
                }, LinearLayout.LayoutParams(-1, dp(28)))
                cell.addView(TextView(this).apply {
                    text = if (planned.contains(date)) "•" else " "
                    gravity = Gravity.CENTER; textSize = 13f
                    setTextColor(if (selectedDay) AppStyle.white else 0xFF4F8B77.toInt())
                    setLineSpacing(0f, 0.75f)
                }, LinearLayout.LayoutParams(-1, dp(12)))
                row.addView(cell, LinearLayout.LayoutParams(0, dp(44), 1f))
            }
            grid.addView(row)
        }
    }

    private fun returnSelectedDate() {
        setResult(RESULT_OK, intent.putExtra(EXTRA_SELECTED_DATE, selected.toString()))
        finish()
    }

    private fun navButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; gravity = Gravity.CENTER; textSize = 25f; setTextColor(AppStyle.ink); background = AppStyle.run { this@CalendarActivity.roundRect(AppStyle.cream, 14f) }
        setOnClickListener { onClick() }
    }.also { it.layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)) }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_SELECTED_DATE = "calendar_selected_date"
        const val EXTRA_PLAN_TYPE = "calendar_plan_type"
        const val PLAN_TRAINING = "training"
    }
}

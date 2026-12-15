package com.ritmo.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class ExecutionStats(val planned: Int, val done: Int, val skipped: Int, val unmarked: Int) {
    val recorded: Int get() = done + skipped
    val percent: Int get() = if (recorded == 0) 0 else (done * 100f / recorded).toInt()
}

/** A simple rolling 7-day view of recorded plan execution. */
class DashboardActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val today = LocalDate.now()
        val from = today.minusDays(6)
        val now = java.time.ZonedDateTime.now()
        val meals = PlanData.history(this).filter { isDue(it.date, it.meal.time, today, now.toLocalTime()) && it.date >= from }
        val workouts = WorkoutData.timeline(this, from, today).filter { isDue(it.date, it.workout.time, today, now.toLocalTime()) }
        val mealStats = stats(meals.map { PlanCompletion.meal(this, it) })
        val workoutStats = stats(workouts.map { PlanCompletion.workout(this, it) })
        val all = ExecutionStats(
            mealStats.planned + workoutStats.planned,
            mealStats.done + workoutStats.done,
            mealStats.skipped + workoutStats.skipped,
            mealStats.unmarked + workoutStats.unmarked
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(AppStyle.cream)
        }
        val toolbar = MaterialToolbar(this).apply {
            title = "Progreso"
            setNavigationIcon(R.drawable.ic_arrow_back_24)
            navigationContentDescription = "Volver"
            setNavigationOnClickListener { finish() }
            setBackgroundColor(AppStyle.cream)
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, dp(60)))
        val scroll = ScrollView(this).apply { clipToPadding = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(6), dp(18), dp(28))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        val rangeLabel = DateTimeFormatter.ofPattern("d MMM", Locale("es", "ES"))
        content.addView(TextView(this).apply {
            text = "${from.format(rangeLabel)} – ${today.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale("es", "ES")))}"
            textSize = 14f
            setTextColor(AppStyle.muted)
            setPadding(dp(2), dp(3), 0, dp(14))
        })

        val overview = card(0xFFE5F2EC.toInt())
        val overviewBody = verticalBody(overview)
        overviewBody.addView(TextView(this).apply {
            text = "CUMPLIMIENTO REGISTRADO"
            textSize = 12f
            setTextColor(0xFF47766C.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        val rate = if (all.recorded == 0) "—" else "${all.percent}%"
        overviewBody.addView(TextView(this).apply {
            text = rate
            textSize = 36f
            setTextColor(0xFF183C38.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(3), 0, 0)
        })
        overviewBody.addView(TextView(this).apply {
            text = if (all.recorded == 0) "Marca tus comidas y sesiones para empezar a ver el progreso."
            else "${all.done} de ${all.recorded} elementos registrados se cumplieron."
            textSize = 14f
            setTextColor(0xFF526E69.toInt())
        })
        overviewBody.addView(LinearProgressIndicator(this).apply {
            isIndeterminate = false
            max = 100
            progress = all.percent
            trackColor = 0xFFD3E5DD.toInt()
            setIndicatorColor(0xFF26705F.toInt())
            visibility = if (all.recorded == 0) View.GONE else View.VISIBLE
        }, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(14) })
        content.addView(overview, bottomSpace(14))

        content.addView(TextView(this).apply {
            text = "Desglose"
            textSize = 20f
            setTextColor(AppStyle.ink)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(10))
        })
        addStatsCard(content, "Comidas", "🍽", mealStats, 0xFFFFF1E7.toInt())
        addStatsCard(content, "Entrenamientos", "🏋", workoutStats, 0xFFE7F3ED.toInt())
        content.addView(TextView(this).apply {
            text = "El porcentaje se calcula solo con lo que marcaste como hecho o no hecho. Lo no marcado aparece aparte y no reduce el resultado."
            textSize = 12f
            setTextColor(AppStyle.muted)
            setPadding(dp(3), dp(2), dp(3), 0)
        })
    }

    private fun addStatsCard(parent: LinearLayout, title: String, icon: String, stats: ExecutionStats, color: Int) {
        val card = card(color)
        val body = verticalBody(card)
        val heading = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        heading.addView(TextView(this).apply { text = icon; textSize = 18f; setPadding(0, 0, dp(9), 0) })
        heading.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setTextColor(AppStyle.ink)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(TextView(this).apply {
            text = if (stats.recorded == 0) "—" else "${stats.percent}%"
            textSize = 16f
            setTextColor(0xFF245E54.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        body.addView(heading)
        val counts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(13), 0, 0)
        }
        addCount(counts, "Hechas", stats.done, 0xFF26705F.toInt())
        addCount(counts, "No hechas", stats.skipped, 0xFFAC654B.toInt())
        addCount(counts, "Sin marcar", stats.unmarked, AppStyle.muted)
        body.addView(counts)
        if (stats.planned == 0) body.addView(TextView(this).apply {
            text = "No había planificación en estos días."
            textSize = 13f
            setTextColor(AppStyle.muted)
            setPadding(0, dp(10), 0, 0)
        })
        parent.addView(card, bottomSpace(10))
    }

    private fun addCount(row: LinearLayout, label: String, count: Int, color: Int) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(TextView(this).apply {
            text = count.toString()
            textSize = 21f
            setTextColor(color)
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        box.addView(TextView(this).apply { text = label; textSize = 11f; setTextColor(AppStyle.muted) })
        row.addView(box, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun stats(statuses: List<String>) = ExecutionStats(
        planned = statuses.size,
        done = statuses.count { it == PlanCompletion.DONE },
        skipped = statuses.count { it == PlanCompletion.SKIPPED },
        unmarked = statuses.count { it == PlanCompletion.PENDING }
    )

    private fun isDue(date: LocalDate, time: String, today: LocalDate, now: LocalTime): Boolean {
        if (date.isBefore(today)) return true
        if (date.isAfter(today) || time.isBlank()) return false
        val start = runCatching { LocalTime.parse(time) }.getOrNull() ?: return false
        return !start.isAfter(now)
    }

    private fun card(color: Int) = MaterialCardView(this).apply {
        radius = dp(20).toFloat()
        cardElevation = 0f
        setCardBackgroundColor(color)
        strokeWidth = dp(1)
        setStrokeColor(0xFFE9E2DA.toInt())
    }

    private fun verticalBody(card: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(15), dp(16), dp(15))
        card.addView(this)
    }

    private fun bottomSpace(bottom: Int) = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(bottom) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

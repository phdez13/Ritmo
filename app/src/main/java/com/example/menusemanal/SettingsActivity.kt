package com.ritmo.app

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.switchmaterial.SwitchMaterial

class SettingsActivity : Activity() {
    private lateinit var kcalSwitch: SwitchMaterial
    private lateinit var reminderSwitch: SwitchMaterial
    private lateinit var workoutReminderSwitch: SwitchMaterial
    private lateinit var serving: EditText
    private val timeButtons = linkedMapOf<String, MaterialButton>()
    private val widgetSwitches = linkedMapOf<String, SwitchMaterial>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(AppStyle.cream) }
        root.setOnApplyWindowInsetsListener { view, insets ->
            val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).top else insets.systemWindowInsetTop
            val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).bottom else insets.systemWindowInsetBottom
            view.setPadding(dp(16), top, dp(16), bottom + dp(12))
            insets
        }
        root.addView(MaterialToolbar(this).apply {
            title = "Ajustes"
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            navigationContentDescription = "Volver"
            setNavigationOnClickListener { finish() }
            setBackgroundColor(AppStyle.cream)
        }, LinearLayout.LayoutParams(-1, dp(56)))

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
        content.addView(TextView(this).apply {
            text = "Adapta Ritmo a tu semana"; textSize = 24f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(4), 0, dp(4), dp(4))
        })
        content.addView(TextView(this).apply {
            text = "Horarios y vistas pensados para tus planes diarios."; textSize = 14f; setTextColor(AppStyle.muted); setPadding(dp(4), 0, dp(4), dp(16))
        })

        val calendar = sectionCard("Historial por fecha")
        val calendarBody = calendar.tag as LinearLayout
        calendarBody.addView(TextView(this).apply {
            text = "El menú se guarda por fecha y no registra consumo. Las rutinas guardan versiones semanales recurrentes; puedes consultar lo planificado en cada fecha."
            textSize = 13f; setTextColor(AppStyle.muted); setPadding(dp(3), dp(8), dp(3), 0)
        })
        content.addView(calendar, cardMargins())

        val widgetCard = sectionCard("Widget de comidas")
        val widgetBody = widgetCard.tag as LinearLayout
        kcalSwitch = SwitchMaterial(this).apply { text = "Mostrar kcal"; isChecked = MenuData.showKcal(this@SettingsActivity); setTextColor(AppStyle.ink) }
        widgetBody.addView(kcalSwitch)
        widgetBody.addView(TextView(this).apply {
            text = "Oculta tipos de comida que no usas. Las comidas sin planificar nunca aparecen."
            textSize = 13f; setTextColor(AppStyle.muted); setPadding(dp(3), dp(3), dp(3), dp(7))
        })
        MealMoments.all.forEach { moment ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
            val name = TextView(this).apply { text = moment.label; textSize = 15f; setTextColor(AppStyle.ink) }
            row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val timeButton = MaterialButton(this).apply {
                text = MealMoments.time(this@SettingsActivity, moment.id)
                minWidth = dp(82)
                setOnClickListener { chooseTime(moment.id, this) }
            }
            timeButtons[moment.id] = timeButton
            row.addView(timeButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)).apply { marginEnd = dp(8) })
            val visible = SwitchMaterial(this).apply {
                text = "Widget"
                textSize = 12f
                contentDescription = "Mostrar ${moment.label} en el widget"
                isChecked = MealMoments.visibleInWidget(this@SettingsActivity, moment.id)
            }
            widgetSwitches[moment.id] = visible
            row.addView(visible)
            widgetBody.addView(row)
        }
        content.addView(widgetCard, cardMargins())

        val mealCard = sectionCard("Tu ración")
        val mealBody = mealCard.tag as LinearLayout
        serving = EditText(this).apply {
            setText(MenuData.servingLabel(this@SettingsActivity)); hint = "Ej. Pablo, Mi ración"; isSingleLine = true; textSize = 16f
        }
        mealBody.addView(TextView(this).apply { text = "Nombre que aparece en los detalles"; textSize = 13f; setTextColor(AppStyle.muted) })
        mealBody.addView(serving, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(mealCard, cardMargins())

        val reminderCard = sectionCard("Recordatorios de comidas")
        val reminderBody = reminderCard.tag as LinearLayout
        reminderSwitch = SwitchMaterial(this).apply {
            text = "Avisarme a la hora de la siguiente comida"
            isChecked = MealReminderScheduler.enabled(this@SettingsActivity)
            setTextColor(AppStyle.ink)
        }
        reminderBody.addView(reminderSwitch)
        reminderBody.addView(TextView(this).apply {
            text = "La notificación indica el plato y su hora. Solo se programan comidas planificadas."
            textSize = 13f; setTextColor(AppStyle.muted); setPadding(dp(3), dp(4), dp(3), 0)
        })
        content.addView(reminderCard, cardMargins())
        reminderSwitch.setOnCheckedChangeListener { _, checked -> onReminderChanged(checked) }

        val workoutReminderCard = sectionCard("Recordatorios de entrenamiento")
        val workoutReminderBody = workoutReminderCard.tag as LinearLayout
        workoutReminderSwitch = SwitchMaterial(this).apply {
            text = "Avisarme a la hora de la próxima sesión"
            isChecked = WorkoutReminderScheduler.enabled(this@SettingsActivity)
            setTextColor(AppStyle.ink)
        }
        workoutReminderBody.addView(workoutReminderSwitch)
        workoutReminderBody.addView(TextView(this).apply {
            text = "Solo se avisa para sesiones con una hora indicada. Puedes añadirla al editar o importar el plan."
            textSize = 13f; setTextColor(AppStyle.muted); setPadding(dp(3), dp(4), dp(3), 0)
        })
        content.addView(workoutReminderCard, cardMargins())
        workoutReminderSwitch.setOnCheckedChangeListener { _, checked -> onWorkoutReminderChanged(checked) }

        val about = sectionCard("Acerca de Ritmo")
        val aboutBody = about.tag as LinearLayout
        val installed = packageManager.getPackageInfo(packageName, 0)
        val versionLabel = "Versión ${installed.versionName ?: "desconocida"} · código ${installed.longVersionCode}"
        aboutBody.addView(TextView(this).apply {
            text = versionLabel
            textSize = 14f; setTextColor(AppStyle.muted); contentDescription = versionLabel
        })
        content.addView(about, cardMargins())
        content.addView(MaterialButton(this).apply {
            text = "Política de privacidad"
            setOnClickListener { startActivity(android.content.Intent(this@SettingsActivity, PrivacyActivity::class.java)) }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        val save = MaterialButton(this).apply { text = "Guardar ajustes"; setOnClickListener { savePreferences() } }
        content.addView(save, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(4) })
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun sectionCard(title: String) = MaterialCardView(this).apply {
        radius = dp(20).toFloat(); cardElevation = 0f; setCardBackgroundColor(AppStyle.white); useCompatPadding = true
        val body = LinearLayout(this@SettingsActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(16)) }
        body.addView(TextView(this@SettingsActivity).apply {
            text = title; textSize = 16f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD); setPadding(0, 0, 0, dp(10))
        })
        addView(body); tag = body
    }

    private fun cardMargins() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) }

    private fun chooseTime(id: String, button: MaterialButton) {
        val time = MealMoments.time(this, id).split(':')
        TimePickerDialog(this, { _, hour, minute -> button.text = "%02d:%02d".format(hour, minute) },
            time[0].toIntOrNull() ?: 14, time[1].toIntOrNull() ?: 0, true).show()
    }

    private fun onReminderChanged(checked: Boolean) {
        if (!checked) {
            MealReminderScheduler.setEnabled(this, false)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        } else MealReminderScheduler.setEnabled(this, true)
    }

    private fun onWorkoutReminderChanged(checked: Boolean) {
        if (!checked) {
            WorkoutReminderScheduler.setEnabled(this, false)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_WORKOUT_NOTIFICATIONS)
        } else WorkoutReminderScheduler.setEnabled(this, true)
    }

    @Deprecated("Uses the platform permission callback for broad Android compatibility")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS) {
            val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            reminderSwitch.isChecked = granted
            MealReminderScheduler.setEnabled(this, granted)
            if (!granted) Toast.makeText(this, "Activa las notificaciones del sistema para usar recordatorios.", Toast.LENGTH_LONG).show()
        } else if (requestCode == REQUEST_WORKOUT_NOTIFICATIONS) {
            val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            workoutReminderSwitch.isChecked = granted
            WorkoutReminderScheduler.setEnabled(this, granted)
            if (!granted) Toast.makeText(this, "Activa las notificaciones del sistema para usar recordatorios.", Toast.LENGTH_LONG).show()
        }
    }

    private fun savePreferences() {
        timeButtons.forEach { (id, button) ->
            val time = button.text.toString()
            if (!time.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d"))) {
                button.error = "Hora inválida"; return
            }
            val previousTime = MealMoments.time(this, id)
            MealMoments.setTime(this, id, time)
            if (previousTime != time) PlanData.updateDefaultTime(this, id, time)
            MealMoments.setVisibleInWidget(this, id, widgetSwitches[id]?.isChecked ?: true)
        }
        MenuData.setShowKcal(this, kcalSwitch.isChecked)
        MenuData.setServingLabel(this, serving.text.toString().trim().ifBlank { "Mi ración" })
        MealReminderScheduler.setEnabled(this, reminderSwitch.isChecked)
        WorkoutReminderScheduler.setEnabled(this, workoutReminderSwitch.isChecked)
        MenuWidget.refresh(this)
        WorkoutWidget.refresh(this)
        Toast.makeText(this, "Ajustes guardados", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun rounded(color: Int, radius: Float = 18f) = AppStyle.run { this@SettingsActivity.roundRect(color, radius) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_NOTIFICATIONS = 918
        private const val REQUEST_WORKOUT_NOTIFICATIONS = 919
    }
}

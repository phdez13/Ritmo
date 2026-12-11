package com.ritmo.app

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.appbar.MaterialToolbar

class PrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(AppStyle.cream) }
        root.setOnApplyWindowInsetsListener { view, insets ->
            val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).top else insets.systemWindowInsetTop
            val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.systemBars()).bottom else insets.systemWindowInsetBottom
            view.setPadding(dp(16), top, dp(16), bottom + dp(12)); insets
        }
        root.addView(MaterialToolbar(this).apply {
            title = "Privacidad"
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            setNavigationOnClickListener { finish() }
            setBackgroundColor(AppStyle.cream)
        }, LinearLayout.LayoutParams(-1, dp(56)))
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(12), dp(18), dp(24)) }
        content.addView(TextView(this).apply {
            text = "Política de privacidad de Ritmo"
            textSize = 23f; setTextColor(AppStyle.ink); setTypeface(null, android.graphics.Typeface.BOLD); setPadding(0, 0, 0, dp(12))
        })
        content.addView(TextView(this).apply {
            text = "Ritmo guarda en el almacenamiento privado del dispositivo los planes de comidas y entrenamientos, sus fechas, horarios, detalles y preferencias. No crea cuentas ni integra publicidad, analítica o un servidor propio. La app no declara permiso de Internet. Los PDFs seleccionados se leen en el dispositivo."
            textSize = 15f; setTextColor(AppStyle.ink); setLineSpacing(dp(4).toFloat(), 1f)
        })
        content.addView(TextView(this).apply {
            text = "Los recordatorios opcionales se programan localmente y pueden necesitar permiso de notificaciones. Android puede incluir los datos en una copia de seguridad según los ajustes del sistema. Para borrar los datos, usa Ajustes de Android → Aplicaciones → Ritmo → Almacenamiento → Borrar datos, o desinstala la app."
            textSize = 15f; setTextColor(AppStyle.ink); setLineSpacing(dp(4).toFloat(), 1f); setPadding(0, dp(14), 0, 0)
        })
        content.addView(TextView(this).apply {
            text = "Desarrollador y contacto de privacidad: pendiente de completar antes de publicar Ritmo en Google Play."
            textSize = 14f; setTextColor(AppStyle.muted); setLineSpacing(dp(3).toFloat(), 1f); setPadding(0, dp(18), 0, 0)
        })
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

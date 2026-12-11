package com.ritmo.app

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView

data class RitmoSheetChoice(val icon: String, val title: String, val description: String, val action: () -> Unit)

/** Compact Material 3 styled action/navigation surface shared by both planning areas. */
object RitmoActionSheet {
    fun show(context: Context, title: String, subtitle: String, choices: List<RitmoSheetChoice>) {
        val dialog = BottomSheetDialog(context)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 22), dp(context, 20), dp(context, 22), dp(context, 28))
            setBackgroundColor(0xFFFFFBF7.toInt())
        }
        content.addView(TextView(context).apply {
            text = title; textSize = 21f; setTextColor(0xFF29231D.toInt()); setTypeface(null, android.graphics.Typeface.BOLD)
        })
        content.addView(TextView(context).apply {
            text = subtitle; textSize = 14f; setTextColor(0xFF746A61.toInt()); setPadding(0, dp(context, 4), 0, dp(context, 14))
        })
        choices.forEach { choice ->
            val row = MaterialCardView(context).apply {
                radius = dp(context, 18).toFloat(); cardElevation = 0f; setCardBackgroundColor(0xFFF3EEE8.toInt())
                isClickable = true; isFocusable = true
            }
            val horizontal = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12)) }
            horizontal.addView(TextView(context).apply {
                text = choice.icon; textSize = 22f; gravity = Gravity.CENTER; setTextColor(0xFF245E54.toInt())
            }, LinearLayout.LayoutParams(dp(context, 42), dp(context, 42)))
            val labels = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(context, 10), 0, 0, 0) }
            labels.addView(TextView(context).apply { text = choice.title; textSize = 16f; setTextColor(0xFF29231D.toInt()); setTypeface(null, android.graphics.Typeface.BOLD) })
            labels.addView(TextView(context).apply { text = choice.description; textSize = 13f; setTextColor(0xFF746A61.toInt()); setPadding(0, dp(context, 2), 0, 0) })
            horizontal.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(horizontal)
            row.setOnClickListener { dialog.dismiss(); choice.action() }
            content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(context, 8) })
        }
        dialog.setContentView(content)
        dialog.show()
    }
    private fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density).toInt()
}

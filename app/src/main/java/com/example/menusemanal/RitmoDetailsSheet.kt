package com.ritmo.app

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

data class RitmoDetailItem(val label: String, val value: String, val isLink: Boolean = false)

/** Full, scrollable plan detail with editing kept as an explicit secondary action. */
object RitmoDetailsSheet {
    fun show(
        context: Context,
        title: String,
        subtitle: String,
        items: List<RitmoDetailItem>,
        onEdit: () -> Unit,
        onDelete: () -> Unit,
        completionStatus: String = PlanCompletion.PENDING,
        onCompletionChange: ((String) -> Unit)? = null
    ) {
        val dialog = BottomSheetDialog(context)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 22), dp(context, 22), dp(context, 22), dp(context, 20))
            setBackgroundColor(0xFFFFFBF7.toInt())
        }
        val handle = View(context).apply { background = AppStyle.run { context.roundRect(0xFFD8D0C7.toInt(), 4f) } }
        content.addView(handle, LinearLayout.LayoutParams(dp(context, 34), dp(context, 4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(context, 2)
            bottomMargin = dp(context, 16)
        })
        content.addView(TextView(context).apply {
            text = title
            textSize = 23f
            setTextColor(AppStyle.ink)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, dp(context, 4))
        })
        content.addView(TextView(context).apply {
            text = subtitle
            textSize = 14f
            setTextColor(AppStyle.muted)
            setPadding(0, 0, 0, dp(context, 16))
        })

        if (onCompletionChange != null) {
            content.addView(TextView(context).apply {
                text = "CUMPLIMIENTO"
                textSize = 11f
                setTextColor(0xFF47766C.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 0, 0, dp(context, 6))
            })
            val statusRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            listOf(PlanCompletion.PENDING to "Pendiente", PlanCompletion.DONE to "Hecha", PlanCompletion.SKIPPED to "No hecha").forEach { (value, label) ->
                statusRow.addView(MaterialButton(context).apply {
                    text = if (completionStatus == value) "✓ $label" else label
                    textSize = 11f
                    minHeight = dp(context, 42)
                    insetTop = 0
                    insetBottom = 0
                    setPadding(dp(context, 3), 0, dp(context, 3), 0)
                    setOnClickListener { dialog.dismiss(); onCompletionChange(value) }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (value != PlanCompletion.SKIPPED) marginEnd = dp(context, 5) })
            }
            content.addView(statusRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(context, 12) })
        }

        val detailColumn = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        items.filter { it.value.isNotBlank() }.forEach { item ->
            val card = MaterialCardView(context).apply {
                radius = dp(context, 16).toFloat()
                cardElevation = 0f
                setCardBackgroundColor(0xFFF7F3EE.toInt())
                strokeWidth = dp(context, 1)
                setStrokeColor(0xFFE9E2DA.toInt())
            }
            val body = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 13))
            }
            body.addView(TextView(context).apply {
                text = item.label
                textSize = 14f
                setTextColor(0xFF47766C.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 0, 0, dp(context, 7))
            })
            body.addView(TextView(context).apply {
                text = item.value
                textSize = 16f
                setTextColor(AppStyle.ink)
                if (item.isLink) {
                    Linkify.addLinks(this, Linkify.WEB_URLS)
                    movementMethod = LinkMovementMethod.getInstance()
                    setTextColor(0xFF245E54.toInt())
                }
            })
            card.addView(body)
            detailColumn.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(context, 8) })
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = false
            clipToPadding = false
            addView(detailColumn)
        }
        val scrollHeight = minOf(dp(context, 460), (context.resources.displayMetrics.heightPixels * 0.58f).toInt())
        content.addView(scroll, LinearLayout.LayoutParams(-1, scrollHeight))

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 10), 0, dp(context, 4))
        }
        actions.addView(MaterialButton(context).apply {
            text = "Editar"
            setOnClickListener { dialog.dismiss(); onEdit() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(TextView(context).apply {
            text = "Eliminar"
            textSize = 13f
            setTextColor(AppStyle.muted)
            gravity = Gravity.CENTER
            setPadding(dp(context, 12), dp(context, 12), dp(context, 8), dp(context, 12))
            contentDescription = "Eliminar este elemento"
            setOnClickListener { dialog.dismiss(); onDelete() }
        })
        content.addView(actions)
        dialog.setContentView(content)
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        dialog.show()
    }

    private fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density).toInt()
}

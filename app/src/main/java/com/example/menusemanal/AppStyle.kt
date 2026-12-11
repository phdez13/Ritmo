package com.ritmo.app

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.widget.TextView

object AppStyle {
    const val ink = 0xFF29231D.toInt()
    const val muted = 0xFF746A61.toInt()
    const val cream = 0xFFFFF8F0.toInt()
    const val orange = 0xFFF3B183.toInt()
    const val green = 0xFFE7F3ED.toInt()
    const val lilac = 0xFFF0EAF8.toInt()
    const val white = 0xFFFFFFFF.toInt()

    fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    fun Context.roundRect(color: Int, radiusDp: Float = 20f) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp.toInt()).toFloat()
    }
    fun TextView.label(color: Int = ink, size: Float = 15f) {
        setTextColor(color)
        textSize = size
    }
}

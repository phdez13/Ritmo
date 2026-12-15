package com.ritmo.app

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.LinearLayout
import kotlin.math.abs

/** A seven-day strip that responds to a horizontal swipe anywhere across the ribbon. */
class DayRibbonLayout(context: Context, private val onSwipe: (Int) -> Unit) : LinearLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f
    private var horizontalGesture = false

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                horizontalGesture = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - startX
                val dy = event.y - startY
                if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    horizontalGesture = true
                    return true
                }
            }
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - startX
                val dy = event.y - startY
                if (horizontalGesture && abs(dx) > touchSlop * 2 && abs(dx) > abs(dy)) {
                    onSwipe(if (dx < 0) 1 else -1)
                }
                horizontalGesture = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                horizontalGesture = false
                return true
            }
        }
        return true
    }
}

package com.ritmo.app

import android.appwidget.AppWidgetManager
import android.content.Context

enum class WidgetSizeMode { COMPACT, WIDE, FULL }

object WidgetSizing {
    fun mode(context: Context, appWidgetId: Int): WidgetSizeMode {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return WidgetSizeMode.FULL
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        return when {
            width >= 300 && height >= 200 -> WidgetSizeMode.FULL
            width >= 220 -> WidgetSizeMode.WIDE
            else -> WidgetSizeMode.COMPACT
        }
    }
}

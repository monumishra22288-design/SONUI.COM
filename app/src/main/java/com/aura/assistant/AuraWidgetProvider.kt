package com.aura.assistant

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews

/** Basic home-screen launcher widget. Tap opens AURA. */
class AuraWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            val views = RemoteViews(context.packageName, android.R.layout.simple_list_item_1)
            views.setTextViewText(android.R.id.text1, "⚡ AURA • OPEN ASSISTANT")
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (intent != null) views.setOnClickPendingIntent(android.R.id.text1,
                android.app.PendingIntent.getActivity(context, 0, intent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(id, views)
        }
    }
}

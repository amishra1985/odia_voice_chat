package com.aaryan.odiachat

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Home-screen widget with one "Talk to Aaryan" button. Tapping it opens the app with
 * [MainActivity.ACTION_TALK], which starts a push-to-talk turn straight away.
 * (The app has to come to the front: Android only lets apps use the mic from the background
 * while the "listening" foreground service is running.)
 */
class TalkWidget : AppWidgetProvider() {
  override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
    val intent = Intent(context, MainActivity::class.java)
      .setAction(MainActivity.ACTION_TALK)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val tap = PendingIntent.getActivity(
      context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val views = RemoteViews(context.packageName, R.layout.talk_widget)
    views.setOnClickPendingIntent(R.id.talk_button, tap)
    manager.updateAppWidget(widgetIds, views)
  }
}

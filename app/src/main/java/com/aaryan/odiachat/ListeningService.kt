package com.aaryan.odiachat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps wake word listening when the app is in the background or the screen is off.
 *
 * Android only lets apps use the microphone in the background from a *foreground service*
 * of type "microphone", which must show a notification the whole time. Android 14+ adds
 * one more rule: that service may only be started while the app is visible, which is why
 * it is only ever started from the "Start listening" button.
 *
 * The service itself is thin: the real work happens in [AssistantEngine].
 */
class ListeningService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val engine get() = (application as OdiaChatApp).engine
  private var started = false

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      engine.stopListening()
      stopSelf()
      return START_NOT_STICKY
    }

    // Must be called within a few seconds of starting the service.
    ServiceCompat.startForeground(
      this, NOTIFICATION_ID, buildNotification(engine.ui.value.state),
      ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
    )
    if (started) return START_NOT_STICKY // already running
    started = true
    engine.startListening()

    scope.launch {
      engine.ui.map { it.state to it.listeningEnabled }.distinctUntilChanged().collect { (state, on) ->
        if (!on) {
          stopSelf() // listening was switched off (in the app, or after an error)
        } else {
          getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(state))
        }
      }
    }
    // If Android kills the service, don't restart it: restarting a microphone service from
    // the background is not allowed on Android 14+ anyway.
    return START_NOT_STICKY
  }

  override fun onDestroy() {
    scope.cancel()
    engine.stopListening()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun buildNotification(state: AssistantState): Notification {
    val openApp = PendingIntent.getActivity(
      this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
    val stop = PendingIntent.getService(
      this, 1, Intent(this, ListeningService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_btn_speak_now)
      .setContentTitle("Aaryan: ${state.label}")
      .setContentText("Say \"${(application as OdiaChatApp).settings.settings.value.wakeWordName}\" to talk")
      .setContentIntent(openApp)
      .addAction(android.R.drawable.ic_media_pause, "Stop", stop)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .build()
  }

  companion object {
    private const val CHANNEL_ID = "listening"
    private const val NOTIFICATION_ID = 1
    private const val ACTION_STOP = "com.aaryan.odiachat.STOP"

    /** Call only while the app is on screen (Android 14+ rule for microphone services). */
    fun start(context: Context) {
      createChannel(context)
      ContextCompat.startForegroundService(context, Intent(context, ListeningService::class.java))
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, ListeningService::class.java))
    }

    private fun createChannel(context: Context) {
      val channel = NotificationChannel(CHANNEL_ID, "Wake word listening", NotificationManager.IMPORTANCE_LOW)
      context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
  }
}

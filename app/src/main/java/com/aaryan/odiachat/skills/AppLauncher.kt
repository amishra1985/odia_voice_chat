package com.aaryan.odiachat.skills

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner

/**
 * Opening another app, shared by the open_app and play_music skills.
 *
 * Android blocks apps from opening other apps while they are in the background (e.g. you said
 * "Hey Aaryan" with another app on screen). Two ways around it:
 *  - Odia Voice Chat is on screen, or
 *  - you allowed it to "Display over other apps" (Settings button), which Android treats as an
 *    exception to that rule.
 * Without either, the start would silently do nothing, so we tell the LLM instead.
 */
object AppLauncher {
  fun isOnScreen(): Boolean =
    ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

  fun canOpenApps(context: Context): Boolean = isOnScreen() || Settings.canDrawOverlays(context)

  /** Message for the LLM when [canOpenApps] is false. */
  const val BLOCKED =
    "Error: Android does not let Aaryan open apps while it is in the background. Tell the user to " +
      "open the Odia Voice Chat app and ask again, or to turn on \"Allow opening apps\" in its Settings."

  fun start(context: Context, intent: Intent) {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }
}

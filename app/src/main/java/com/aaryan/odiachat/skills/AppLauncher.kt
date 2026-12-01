package com.aaryan.odiachat.skills

import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner

/**
 * Opening another app (the open_app skill).
 *
 * Android blocks apps from opening other apps while they are in the background (e.g. you said
 * "Hey Aaryan" with another app on screen), so this only works while Odia Voice Chat is on screen.
 * Otherwise the start would silently do nothing, so we tell the LLM instead.
 * (We don't ask for "Display over other apps", which would lift the limit: Google Play
 * scrutinises that permission.)
 */
object AppLauncher {
  fun isOnScreen(): Boolean =
    ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

  fun canOpenApps(): Boolean = isOnScreen()

  /** Message for the LLM when [canOpenApps] is false. */
  const val BLOCKED =
    "Error: Android does not let Aaryan open apps while it is in the background. Tell the user to " +
      "open the Odia Voice Chat app and ask again."

  fun start(context: Context, intent: Intent) {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }
}

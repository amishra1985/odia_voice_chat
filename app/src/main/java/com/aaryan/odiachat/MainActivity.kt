package com.aaryan.odiachat

import android.Manifest
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.aaryan.odiachat.audio.Microphone
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import com.aaryan.odiachat.ui.AppScaffold

class MainActivity : ComponentActivity() {
  /**
   * Counts "start talking" requests from the shortcut or widget (ACTION_TALK).
   * AppScaffold starts a push-to-talk turn each time it goes up.
   */
  private val talkRequests = MutableStateFlow(0)

  /** The app was already open and the shortcut/widget was tapped again. */
  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleTalkIntent(intent)
  }

  private fun handleTalkIntent(intent: Intent?) {
    if (intent?.action == ACTION_TALK) talkRequests.update { it + 1 }
  }

  /** Hold the microphone the whole time the app is visible, so no other app takes it. */
  override fun onStart() {
    super.onStart()
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
      Microphone.hold("screen")
    }
  }

  override fun onStop() {
    Microphone.release("screen") // listening (if on) keeps its own hold in the background
    super.onStop()
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    // Only on a fresh start: after a screen rotation the same intent would start a turn again.
    if (savedInstanceState == null) handleTalkIntent(intent)
    // Keep the screen on while the app is visible (if enabled in Settings).
    val settings = (application as OdiaChatApp).settings.settings
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        settings.collect { s ->
          if (s.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
          else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
      }
    }
    // Restart another app's Home Assistant screen-timeout every 3 minutes while we're visible.
    val keepAwake = HaKeepAwake((application as OdiaChatApp).settings)
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
          keepAwake.ping()
          delay(3 * 60_000L)
        }
      }
    }
    setContent {
      MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) { AppScaffold(talkRequests) }
      }
    }
  }

  companion object {
    /** Intent action used by the "Talk to Aaryan" shortcut and widget. */
    const val ACTION_TALK = "com.aaryan.odiachat.action.TALK"
  }
}

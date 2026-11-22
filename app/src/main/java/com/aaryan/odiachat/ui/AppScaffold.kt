package com.aaryan.odiachat.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aaryan.odiachat.MainViewModel

private enum class Screen(val label: String, val icon: ImageVector) {
  HOME("Home", Icons.Default.Home),
  SETTINGS("Settings", Icons.Default.Settings),
}

/** Meta Portal draws its back/home buttons over the top ~64dp of every app, so leave room. */
private val isPortal = Build.MODEL.startsWith("Portal")

/**
 * Top-level layout. NavigationSuiteScaffold picks the navigation style from the window size:
 * a bottom bar on phones, a side rail on tablets and unfolded foldables. No extra code needed.
 */
@Composable
fun AppScaffold(vm: MainViewModel = viewModel()) {
  var current by rememberSaveable { mutableStateOf(Screen.HOME) }
  val ui by vm.ui.collectAsStateWithLifecycle()
  val settings by vm.settings.collectAsStateWithLifecycle()
  val hasApiKey by vm.hasApiKey.collectAsStateWithLifecycle()

  // Ask for the microphone permission the first time it's needed, then run the action.
  val context = LocalContext.current
  var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
  val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) pendingAction?.invoke()
    pendingAction = null
  }
  fun withMicPermission(action: () -> Unit) {
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
    if (granted) {
      action()
    } else {
      pendingAction = action
      micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  NavigationSuiteScaffold(
    modifier = Modifier.padding(top = if (isPortal) 64.dp else 0.dp),
    navigationSuiteItems = {
      Screen.entries.forEach { screen ->
        item(
          selected = current == screen,
          onClick = { current = screen },
          icon = { Icon(screen.icon, contentDescription = screen.label) },
          label = { Text(screen.label) },
        )
      }
    },
  ) {
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
      when (current) {
        Screen.HOME -> HomeScreen(
          ui,
          onToggleListening = { withMicPermission(vm::toggleListening) },
          onPushToTalk = { withMicPermission(vm::pushToTalk) },
          onStop = vm::stop,
          onClear = vm::clearConversation,
        )
        Screen.SETTINGS -> SettingsScreen(
          saved = settings,
          hasApiKey = hasApiKey,
          onSave = vm::saveSettings,
          onSaveApiKey = vm::saveApiKey,
        )
      }
    }
  }
}

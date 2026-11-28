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
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.StateFlow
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
import com.aaryan.odiachat.audio.Microphone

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
fun AppScaffold(talkRequests: StateFlow<Int>, vm: MainViewModel = viewModel()) {
  var current by rememberSaveable { mutableStateOf(Screen.HOME) }
  val ui by vm.ui.collectAsStateWithLifecycle()
  val settings by vm.settings.collectAsStateWithLifecycle()
  val hasApiKey by vm.hasApiKey.collectAsStateWithLifecycle()
  val hasSarvamKey by vm.hasSarvamKey.collectAsStateWithLifecycle()
  val mcpServers by vm.mcpServers.collectAsStateWithLifecycle()
  val mcpTestResult by vm.mcpTestResult.collectAsStateWithLifecycle()
  val cameraTest by vm.cameraTest.collectAsStateWithLifecycle()
  val wakeWordStatus by vm.wakeWordStatus.collectAsStateWithLifecycle()

  // Ask for permissions the first time they're needed, then run the action.
  // The microphone is required; notifications (Android 13+) are optional - without them
  // listening still works, you just don't see the notification with the Stop button.
  val context = LocalContext.current
  var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
      if (result[Manifest.permission.RECORD_AUDIO] == true) {
        Microphone.hold("screen") // first time: start holding the mic now that we're allowed to
        pendingAction?.invoke()
      }
      pendingAction = null
    }
  var askedForCamera by rememberSaveable { mutableStateOf(false) }
  fun hasPermission(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
  fun withPermissions(action: () -> Unit, wantNotifications: Boolean, camera: Boolean = false) {
    val needed = buildList {
      if (!hasPermission(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
      // Optional: lets Aaryan answer "what do you see?" (asked once, together with the mic).
      if (!hasPermission(Manifest.permission.CAMERA) && (camera || !askedForCamera)) {
        add(Manifest.permission.CAMERA)
        askedForCamera = true
      }
      if (wantNotifications && Build.VERSION.SDK_INT >= 33 &&
        !hasPermission(Manifest.permission.POST_NOTIFICATIONS)
      ) add(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (needed.isEmpty()) {
      action()
    } else {
      pendingAction = action
      permissionLauncher.launch(needed.toTypedArray())
    }
  }

  // The "Talk to Aaryan" shortcut or widget was tapped: show Home and start a turn.
  val talkCount by talkRequests.collectAsStateWithLifecycle()
  LaunchedEffect(talkCount) {
    if (talkCount > 0) {
      current = Screen.HOME
      withPermissions(vm::pushToTalk, wantNotifications = false)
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
          wakeWord = settings.wakeWordName,
          followUp = settings.followUp,
          onFollowUpChange = vm::setFollowUp,
          onToggleListening = { withPermissions(vm::toggleListening, wantNotifications = true) },
          onPushToTalk = { withPermissions(vm::pushToTalk, wantNotifications = false) },
          onStop = vm::stop,
          onClear = vm::clearConversation,
        )
        Screen.SETTINGS -> SettingsScreen(
          saved = settings,
          hasApiKey = hasApiKey,
          onSave = vm::saveSettings,
          onSaveApiKey = vm::saveApiKey,
          hasSarvamKey = hasSarvamKey,
          onSaveSarvamApiKey = vm::saveSarvamApiKey,
          mcpServers = mcpServers,
          mcpTestResult = mcpTestResult,
          onAddMcpServer = vm::addMcpServer,
          onRemoveMcpServer = vm::removeMcpServer,
          onTestMcpServers = vm::testMcpServers,
          cameraTest = cameraTest,
          onTestCamera = { withPermissions(vm::testCamera, wantNotifications = false, camera = true) },
          wakeWordStatus = wakeWordStatus,
          onPickWakeWordModel = vm::importWakeWordModel,
          wakeWordFolder = vm.wakeWordFolder,
          onLoadWakeWordFromFolder = vm::importWakeWordFromFolder,
          onUseBuiltInWakeWord = vm::useBuiltInWakeWord,
        )
      }
    }
  }
}

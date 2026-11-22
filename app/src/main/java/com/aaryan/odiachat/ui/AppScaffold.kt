package com.aaryan.odiachat.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aaryan.odiachat.MainViewModel

private enum class Screen(val label: String, val icon: ImageVector) {
  HOME("Home", Icons.Default.Home),
  SETTINGS("Settings", Icons.Default.Settings),
}

/**
 * Top-level layout. NavigationSuiteScaffold picks the navigation style from the window size:
 * a bottom bar on phones, a side rail on tablets and unfolded foldables. No extra code needed.
 */
@Composable
fun AppScaffold(vm: MainViewModel = viewModel()) {
  var current by rememberSaveable { mutableStateOf(Screen.HOME) }
  val ui by vm.ui.collectAsStateWithLifecycle()

  NavigationSuiteScaffold(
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
    when (current) {
      Screen.HOME -> HomeScreen(ui, onToggleListening = vm::toggleListening, onPushToTalk = vm::pushToTalk)
      Screen.SETTINGS -> SettingsScreen()
    }
  }
}

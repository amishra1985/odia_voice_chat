package com.aaryan.odiachat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aaryan.odiachat.mcp.McpServerConfig
import com.aaryan.odiachat.settings.AppSettings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import com.aaryan.odiachat.settings.DEFAULT_SYSTEM_PROMPT
import com.aaryan.odiachat.settings.GEMINI_VOICES
import com.aaryan.odiachat.settings.LANGUAGES
import com.aaryan.odiachat.settings.THINKING_LEVELS
import java.util.Locale

/**
 * Settings form. Edits a local copy ("draft") and only writes it when you press Save.
 * The API key field is always empty: the saved key is never read back into the UI.
 */
@Composable
fun SettingsScreen(
  saved: AppSettings,
  hasApiKey: Boolean,
  onSave: (AppSettings) -> Unit,
  onSaveApiKey: (String) -> Unit,
  mcpServers: List<McpServerConfig>,
  mcpTestResult: String?,
  onAddMcpServer: (McpServerConfig) -> Unit,
  onRemoveMcpServer: (String) -> Unit,
  onTestMcpServers: () -> Unit,
  cameraTest: Pair<ByteArray?, String>?,
  onTestCamera: () -> Unit,
) {
  var draft by remember(saved) { mutableStateOf(saved) }
  var newKey by remember { mutableStateOf("") }
  val focusManager = LocalFocusManager.current

  // Center a max-600dp column so it doesn't stretch across a tablet.
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
      Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text("Settings", style = MaterialTheme.typography.headlineMedium)

      // --- API key ---
      Text(if (hasApiKey) "Gemini API key: saved ✓" else "Gemini API key: not set",
        style = MaterialTheme.typography.titleMedium)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = newKey,
          onValueChange = { newKey = it },
          label = { Text(if (hasApiKey) "Replace key" else "Paste key") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
          modifier = Modifier.weight(1f),
        )
        Button(
          onClick = { onSaveApiKey(newKey); newKey = ""; focusManager.clearFocus() },
          enabled = newKey.isNotBlank(),
          modifier = Modifier.heightIn(min = 64.dp),
        ) { Text("Save key") }
      }

      // --- Models, voice, language ---
      OutlinedTextField(draft.chatModel, { draft = draft.copy(chatModel = it) },
        label = { Text("Chat model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      Dropdown("Thinking level (lower = faster)", draft.thinkingLevel, THINKING_LEVELS) {
        draft = draft.copy(thinkingLevel = it)
      }
      OutlinedTextField(draft.ttsModel, { draft = draft.copy(ttsModel = it) },
        label = { Text("Speech (TTS) model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      Dropdown("Voice", draft.voice, GEMINI_VOICES) { draft = draft.copy(voice = it) }
      Dropdown("Reply language", draft.language, LANGUAGES) { draft = draft.copy(language = it) }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("Google Search skill")
          Text(
            "Lets Aaryan look up news, weather, scores. Needs billing enabled on your Gemini API key.",
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Switch(draft.googleSearch, { draft = draft.copy(googleSearch = it) })
      }
      Dropdown("Camera for \"what do you see?\"", draft.camera, listOf("Front", "Back")) {
        draft = draft.copy(camera = it)
      }
      OutlinedButton(onClick = onTestCamera) { Text("Take test photo") }
      cameraTest?.let { (jpeg, message) ->
        if (jpeg != null) PhotoThumbnail(jpeg) else Text(message)
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("Continue the conversation")
          Text(
            "After each reply Aaryan beeps and listens again, so you can ask a follow-up without " +
              "saying \"Hey Aaryan\". Stay quiet for a few seconds to end the conversation.",
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Switch(draft.followUp, { draft = draft.copy(followUp = it) })
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("Keep screen on while the app is open")
          Text(
            "Stops the screensaver (or another app) from taking over, so Aaryan keeps the " +
              "microphone. Turn off on a phone to save battery.",
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Switch(draft.keepScreenOn, { draft = draft.copy(keepScreenOn = it) })
      }
      OutlinedTextField(
        draft.haKeepAwakeEntity, { draft = draft.copy(haKeepAwakeEntity = it) },
        label = { Text("Home Assistant screen-timeout entity (optional)") },
        placeholder = { Text("number.portal_screen_timeout_minutes") },
        supportingText = {
          Text("If another app turns the screen off after a timeout it reports to Home Assistant, " +
            "Aaryan restarts that countdown every 3 minutes while it's on screen. Uses the MCP server ending in /api/mcp.")
        },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
      )

      // --- Wake word ---
      Text("Wake word threshold: ${fmt(draft.wakeThreshold)} (higher = fewer false triggers)")
      Slider(draft.wakeThreshold, { draft = draft.copy(wakeThreshold = it) }, valueRange = 0.1f..0.95f)
      Text("Wake word cooldown: ${fmt(draft.cooldownSeconds)} s")
      Slider(draft.cooldownSeconds, { draft = draft.copy(cooldownSeconds = it) }, valueRange = 0.5f..5f)

      // --- System prompt ---
      OutlinedTextField(draft.systemPrompt, { draft = draft.copy(systemPrompt = it) },
        label = { Text("System prompt") }, minLines = 4, modifier = Modifier.fillMaxWidth())
      OutlinedButton(onClick = { draft = draft.copy(systemPrompt = DEFAULT_SYSTEM_PROMPT) }) {
        Text("Reset prompt to default")
      }

      Button(
        onClick = { onSave(draft) },
        enabled = draft != saved,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
      ) { Text("Save settings") }

      HorizontalDivider()
      McpServersSection(mcpServers, mcpTestResult, onAddMcpServer, onRemoveMcpServer, onTestMcpServers)
    }
  }
}

private fun fmt(v: Float) = String.format(Locale.US, "%.2f", v)

/** A simple read-only dropdown picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dropdown(label: String, value: String, options: List<String>, onPick: (String) -> Unit) {
  var expanded by remember { mutableStateOf(false) }
  ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
    OutlinedTextField(
      value = value,
      onValueChange = {},
      readOnly = true,
      label = { Text(label) },
      trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
      modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
    )
    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      options.forEach { option ->
        DropdownMenuItem(text = { Text(option) }, onClick = { onPick(option); expanded = false })
      }
    }
  }
}

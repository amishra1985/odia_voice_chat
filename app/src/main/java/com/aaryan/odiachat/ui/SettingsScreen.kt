package com.aaryan.odiachat.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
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
import com.aaryan.odiachat.settings.GEMINI_VOICES
import com.aaryan.odiachat.settings.Personality
import com.aaryan.odiachat.settings.USER_TITLES
import com.aaryan.odiachat.settings.PROVIDERS
import com.aaryan.odiachat.settings.PROVIDER_SARVAM
import com.aaryan.odiachat.settings.SARVAM_SPEAKERS
import com.aaryan.odiachat.settings.THINKING_LEVELS
import java.util.Locale

/**
 * Settings form. Edits a local copy ("draft") and only writes it when you press Save.
 * API key fields are always empty: saved keys are never read back into the UI.
 */
@Composable
fun SettingsScreen(
  saved: AppSettings,
  hasApiKey: Boolean,
  onSave: (AppSettings) -> Unit,
  onSaveApiKey: (String) -> Unit,
  hasSarvamKey: Boolean,
  onSaveSarvamApiKey: (String) -> Unit,
  mcpServers: List<McpServerConfig>,
  mcpTestResult: String?,
  onAddMcpServer: (McpServerConfig) -> Unit,
  onRemoveMcpServer: (String) -> Unit,
  onTestMcpServers: () -> Unit,
  cameraTest: Pair<ByteArray?, String>?,
  onTestCamera: () -> Unit,
  wakeWordStatus: String?,
  onPickWakeWordModel: (Uri) -> Unit,
  wakeWordFolder: String,
  onLoadWakeWordFromFolder: () -> Unit,
  onUseBuiltInWakeWord: () -> Unit,
) {
  var noFilePicker by remember { mutableStateOf(false) } // e.g. Meta Portal has none
  // System file picker. .tflite files have no standard type, so allow any file; the app checks it.
  val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    uri?.let(onPickWakeWordModel)
  }
  var draft by remember(saved) { mutableStateOf(saved) }

  // Center a max-600dp column so it doesn't stretch across a tablet.
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
      Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text("Settings", style = MaterialTheme.typography.headlineMedium)

      // --- Aaryan's personality (the prompt itself is fixed; replies are always Odia) ---
      Text("Aaryan", style = MaterialTheme.typography.titleMedium)
      Dropdown("Personality", draft.personality, Personality.entries.map { it.label }) {
        draft = draft.copy(personality = it)
      }
      OutlinedTextField(draft.userName, { draft = draft.copy(userName = it) },
        label = { Text("Your name (optional)") },
        supportingText = { Text("Aaryan greets you by this name. Replies are always in Odia.") },
        singleLine = true, modifier = Modifier.fillMaxWidth())
      Dropdown("Address me as", draft.userTitle, USER_TITLES.keys.toList()) { draft = draft.copy(userTitle = it) }
      OutlinedTextField(draft.extraPrompt, { draft = draft.copy(extraPrompt = it) },
        label = { Text("Extra instructions (optional)") },
        supportingText = { Text("Added to the end of Aaryan's system prompt, e.g. \"My wife's name is Priya.\"") },
        minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())

      // --- API keys ---
      ApiKeyRow("Gemini API key", hasApiKey, GEMINI_KEY_HELP, onSaveApiKey)
      ApiKeyRow("Sarvam AI API key", hasSarvamKey, SARVAM_KEY_HELP, onSaveSarvamApiKey)

      // --- Providers: who does each step ---
      Text("Providers", style = MaterialTheme.typography.titleMedium)
      Text(
        "Choose who does each step. Sarvam AI specialises in Indian languages. " +
          "Sarvam chat only reads text, so it always uses Sarvam speech recognition.",
        style = MaterialTheme.typography.bodySmall,
      )
      Dropdown("Speech recognition (Gemini = Gemini hears your audio)", draft.sttProvider, PROVIDERS) {
        draft = draft.copy(sttProvider = it)
      }
      Dropdown("Chat (the brain)", draft.llmProvider, PROVIDERS) { draft = draft.copy(llmProvider = it) }
      Dropdown("Voice (text-to-speech)", draft.ttsProvider, PROVIDERS) { draft = draft.copy(ttsProvider = it) }
      if (draft.llmProvider == PROVIDER_SARVAM) {
        OutlinedTextField(draft.sarvamChatModel, { draft = draft.copy(sarvamChatModel = it) },
          label = { Text("Sarvam chat model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      }
      if (draft.ttsProvider == PROVIDER_SARVAM) {
        Dropdown("Sarvam voice", draft.sarvamSpeaker, SARVAM_SPEAKERS) { draft = draft.copy(sarvamSpeaker = it) }
        Text("Sarvam speaking speed: ${fmt(draft.sarvamPace)}x")
        Slider(draft.sarvamPace, { draft = draft.copy(sarvamPace = it) }, valueRange = 0.75f..2f)
      }

      // --- Models, voice, language ---
      Text("Gemini", style = MaterialTheme.typography.titleMedium)
      OutlinedTextField(draft.chatModel, { draft = draft.copy(chatModel = it) },
        label = { Text("Gemini chat model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      Dropdown("Thinking level (lower = faster)", draft.thinkingLevel, THINKING_LEVELS) {
        draft = draft.copy(thinkingLevel = it)
      }
      OutlinedTextField(draft.ttsModel, { draft = draft.copy(ttsModel = it) },
        label = { Text("Speech (TTS) model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      Dropdown("Gemini voice", draft.voice, GEMINI_VOICES) { draft = draft.copy(voice = it) }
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
      AllowOpeningApps()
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
              "saying \"${draft.wakeWordName}\". Stay quiet for a few seconds to end the conversation.",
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
      HorizontalDivider()
      Text("Wake word", style = MaterialTheme.typography.titleMedium)
      Text(if (saved.wakeWordFile.isEmpty()) "Model: built-in (Hey Aaryan)" else "Model: ${saved.wakeWordFile} (yours)")
      Text(
        "Use your own openWakeWord model: the .tflite file you trained for your phrase " +
          "(the classifier only; the two shared feature models are built in).",
        style = MaterialTheme.typography.bodySmall,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
          try {
            pickModel.launch(arrayOf("*/*"))
          } catch (e: ActivityNotFoundException) {
            noFilePicker = true
          }
        }) { Text("Choose .tflite file") }
        if (saved.wakeWordFile.isNotEmpty()) {
          OutlinedButton(onClick = onUseBuiltInWakeWord) { Text("Use built-in") }
        }
      }
      if (noFilePicker) {
        Text(
          "This device has no file picker. Copy your .tflite file into this folder (over USB or " +
            "with adb push), then tap Load from folder:\n$wakeWordFolder",
          style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = onLoadWakeWordFromFolder) { Text("Load from folder") }
      }
      wakeWordStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
      OutlinedTextField(draft.wakeWordName, { draft = draft.copy(wakeWordName = it) },
        label = { Text("Wake word phrase (shown in the app)") }, singleLine = true,
        modifier = Modifier.fillMaxWidth())
      Text("Wake word threshold: ${fmt(draft.wakeThreshold)} (higher = fewer false triggers)")
      Slider(draft.wakeThreshold, { draft = draft.copy(wakeThreshold = it) }, valueRange = 0.1f..0.95f)
      Text("Wake word cooldown: ${fmt(draft.cooldownSeconds)} s")
      Slider(draft.cooldownSeconds, { draft = draft.copy(cooldownSeconds = it) }, valueRange = 0.5f..5f)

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

/**
 * "Allow opening apps": opens Android's "Display over other apps" screen for this app. With it,
 * Aaryan can open apps even when you used the wake word from another app.
 * Re-checked whenever you come back to this screen.
 */
@Composable
private fun AllowOpeningApps() {
  val context = LocalContext.current
  var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
  var message by remember { mutableStateOf<String?>(null) }
  LifecycleResumeEffect(Unit) {
    allowed = Settings.canDrawOverlays(context)
    onPauseOrDispose { }
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text("Allow opening apps" + if (allowed) ": on ✓" else ": off")
      Text(
        "Lets Aaryan open apps when you say \"Hey Aaryan\" from another app. " +
          "Android calls this permission \"Display over other apps\". Without it, this only " +
          "works while this app is on screen.",
        style = MaterialTheme.typography.bodySmall,
      )
      message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
    if (!allowed) {
      OutlinedButton(onClick = {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
        try {
          context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
          message = "This device doesn't have that setting."
        }
      }) { Text("Allow") }
    }
  }
}

/**
 * Password field + Save button for an API key. The field is always empty: the saved key is
 * never read back into the UI.
 */
@Composable
private fun ApiKeyRow(name: String, saved: Boolean, help: KeyHelp, onSave: (String) -> Unit) {
  var newKey by remember { mutableStateOf("") }
  var showHelp by remember { mutableStateOf(false) }
  val focusManager = LocalFocusManager.current
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(if (saved) "$name: saved ✓" else "$name: not set", style = MaterialTheme.typography.titleMedium)
    IconButton(onClick = { showHelp = true }) {
      Icon(Icons.Default.Info, contentDescription = "How to get the $name")
    }
  }
  if (showHelp) KeyHelpDialog(name, help) { showHelp = false }
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    OutlinedTextField(
      value = newKey,
      onValueChange = { newKey = it },
      label = { Text(if (saved) "Replace key" else "Paste key") },
      singleLine = true,
      visualTransformation = PasswordVisualTransformation(),
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
      modifier = Modifier.weight(1f),
    )
    Button(
      onClick = { onSave(newKey); newKey = ""; focusManager.clearFocus() },
      enabled = newKey.isNotBlank(),
      modifier = Modifier.heightIn(min = 64.dp),
    ) { Text("Save key") }
  }
}

/** Where to get an API key, shown by the ⓘ button next to it. */
private class KeyHelp(val url: String, val steps: String)

private val GEMINI_KEY_HELP = KeyHelp(
  url = "https://aistudio.google.com/apikey",
  steps = "1. Open Google AI Studio and sign in with your Google account.\n" +
    "2. Click \"Create API key\".\n" +
    "3. Copy the key and paste it here.\n\n" +
    "The free tier works without billing, but Google Search needs billing enabled.",
)

private val SARVAM_KEY_HELP = KeyHelp(
  url = "https://indus.sarvam.ai/key-management",
  steps = "1. Sign up on the Sarvam AI dashboard.\n" +
    "2. In the API Keys section, generate a new key.\n" +
    "3. Copy it straight away (it is shown only once) and paste it here.",
)

@Composable
private fun KeyHelpDialog(name: String, help: KeyHelp, onDismiss: () -> Unit) {
  val context = LocalContext.current
  var noBrowser by remember { mutableStateOf(false) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("How to get the $name") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(help.steps)
        // Selectable, so the link can be copied on devices with no browser (e.g. Meta Portal).
        SelectionContainer { Text(help.url, color = MaterialTheme.colorScheme.primary) }
        if (noBrowser) Text("No browser found. Open the link above on another device.",
          color = MaterialTheme.colorScheme.error)
      }
    },
    confirmButton = {
      TextButton(onClick = {
        try {
          context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(help.url)))
        } catch (e: ActivityNotFoundException) {
          noBrowser = true
        }
      }) { Text("Open page") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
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

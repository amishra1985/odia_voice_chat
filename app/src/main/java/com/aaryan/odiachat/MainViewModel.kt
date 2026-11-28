package com.aaryan.odiachat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.aaryan.odiachat.settings.AppSettings
import kotlinx.coroutines.flow.StateFlow
import androidx.lifecycle.viewModelScope
import com.aaryan.odiachat.mcp.McpServerConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import android.net.Uri
import com.aaryan.odiachat.wakeword.WakeWordModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Connects the screens to the shared settings and assistant engine. */
class MainViewModel(app: Application) : AndroidViewModel(app) {
  private val settingsRepo = (app as OdiaChatApp).settings
  private val engine = (app as OdiaChatApp).engine

  val settings: StateFlow<AppSettings> = settingsRepo.settings
  val hasApiKey: StateFlow<Boolean> = settingsRepo.hasApiKey
  val hasSarvamKey: StateFlow<Boolean> = settingsRepo.hasSarvamKey
  val ui: StateFlow<UiState> = engine.ui

  fun saveSettings(s: AppSettings) = settingsRepo.save(s)
  /** The Home screen's "Continuous chat" switch (same setting as in Settings). */
  fun setFollowUp(on: Boolean) = settingsRepo.save(settings.value.copy(followUp = on))
  fun saveApiKey(key: String) = settingsRepo.saveApiKey(key)
  fun saveSarvamApiKey(key: String) = settingsRepo.saveSarvamApiKey(key)

  // MCP servers
  val mcpServers: StateFlow<List<McpServerConfig>> = settingsRepo.mcpServers
  private val _mcpTestResult = MutableStateFlow<String?>(null)
  val mcpTestResult: StateFlow<String?> = _mcpTestResult
  // Camera test (Settings): a photo, or an error message
  private val _cameraTest = MutableStateFlow<Pair<ByteArray?, String>?>(null)
  val cameraTest: StateFlow<Pair<ByteArray?, String>?> = _cameraTest
  fun testCamera() {
    _cameraTest.value = null to "Taking a photo…"
    viewModelScope.launch {
      _cameraTest.value = try {
        val r = engine.skills.camera.runForResult(org.json.JSONObject())
        r.imageJpeg to r.text
      } catch (e: Exception) {
        null to "Error: ${e.message}"
      }
    }
  }

  // Wake word model: your own .tflite file, or the built-in "Hey Aaryan"
  private val _wakeWordStatus = MutableStateFlow<String?>(null)
  val wakeWordStatus: StateFlow<String?> = _wakeWordStatus

  /** Folder to copy a model into on devices without a file picker (shown in Settings). */
  val wakeWordFolder: String = WakeWordModels.dropFolder(app)?.path ?: ""

  fun importWakeWordModel(uri: Uri) = importWakeWord { WakeWordModels.import(getApplication(), uri) }
  fun importWakeWordFromFolder() = importWakeWord { WakeWordModels.importFromFolder(getApplication()) }

  /** Run [import] (returns the file name), then switch to the new model. */
  private fun importWakeWord(import: () -> String) {
    _wakeWordStatus.value = "Checking the model…"
    viewModelScope.launch {
      _wakeWordStatus.value = try {
        val name = withContext(Dispatchers.IO) { import() }
        val phrase = WakeWordModels.phraseFromFileName(name)
        settingsRepo.save(settings.value.copy(wakeWordFile = name, wakeWordName = phrase))
        engine.wakeWordModelChanged()
        "Now using $name. Check the phrase below, then try it: while listening, Home shows the live score."
      } catch (e: Exception) {
        "Not used: ${e.message}"
      }
    }
  }

  fun useBuiltInWakeWord() {
    WakeWordModels.useBuiltIn(getApplication())
    settingsRepo.save(settings.value.copy(wakeWordFile = "", wakeWordName = AppSettings().wakeWordName))
    engine.wakeWordModelChanged()
    _wakeWordStatus.value = "Back to the built-in model."
  }

  fun addMcpServer(server: McpServerConfig) = settingsRepo.addMcpServer(server)
  fun removeMcpServer(name: String) = settingsRepo.removeMcpServer(name)
  fun testMcpServers() {
    _mcpTestResult.value = "Testing…"
    viewModelScope.launch { _mcpTestResult.value = engine.skills.testMcpServers() }
  }

  fun pushToTalk() = engine.pushToTalk()
  /** Listening runs in a foreground service so it keeps going in the background. */
  fun toggleListening() {
    if (ui.value.listeningEnabled) ListeningService.stop(getApplication())
    else ListeningService.start(getApplication())
  }
  fun stop() = engine.stop()
  fun clearConversation() = engine.clearConversation()

}

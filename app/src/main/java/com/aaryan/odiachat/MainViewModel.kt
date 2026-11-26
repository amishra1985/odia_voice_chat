package com.aaryan.odiachat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.aaryan.odiachat.settings.AppSettings
import kotlinx.coroutines.flow.StateFlow
import androidx.lifecycle.viewModelScope
import com.aaryan.odiachat.mcp.McpServerConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Connects the screens to the shared settings and assistant engine. */
class MainViewModel(app: Application) : AndroidViewModel(app) {
  private val settingsRepo = (app as OdiaChatApp).settings
  private val engine = (app as OdiaChatApp).engine

  val settings: StateFlow<AppSettings> = settingsRepo.settings
  val hasApiKey: StateFlow<Boolean> = settingsRepo.hasApiKey
  val ui: StateFlow<UiState> = engine.ui

  fun saveSettings(s: AppSettings) = settingsRepo.save(s)
  fun saveApiKey(key: String) = settingsRepo.saveApiKey(key)

  // MCP servers
  val mcpServers: StateFlow<List<McpServerConfig>> = settingsRepo.mcpServers
  private val _mcpTestResult = MutableStateFlow<String?>(null)
  val mcpTestResult: StateFlow<String?> = _mcpTestResult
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

package com.aaryan.odiachat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.aaryan.odiachat.settings.AppSettings
import com.aaryan.odiachat.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Holds the UI state and settings. The buttons still only change the displayed state;
 * later stages connect it to the real audio + Gemini pipeline.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {
  val settingsRepo = SettingsRepository(app)
  val settings: StateFlow<AppSettings> = settingsRepo.settings
  val hasApiKey: StateFlow<Boolean> = settingsRepo.hasApiKey

  private val _ui = MutableStateFlow(UiState())
  val ui: StateFlow<UiState> = _ui

  fun saveSettings(s: AppSettings) = settingsRepo.save(s)
  fun saveApiKey(key: String) = settingsRepo.saveApiKey(key)

  fun toggleListening() = _ui.update {
    it.copy(state = if (it.state == AssistantState.IDLE) AssistantState.LISTENING else AssistantState.IDLE)
  }

  fun pushToTalk() = _ui.update { it.copy(state = AssistantState.RECORDING) }
}

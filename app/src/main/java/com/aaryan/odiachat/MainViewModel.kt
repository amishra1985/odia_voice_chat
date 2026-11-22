package com.aaryan.odiachat

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Holds the UI state. For now (stage 1) the buttons only change the displayed state;
 * later stages connect it to the real audio + Gemini pipeline.
 */
class MainViewModel : ViewModel() {
  private val _ui = MutableStateFlow(UiState())
  val ui: StateFlow<UiState> = _ui

  fun toggleListening() = _ui.update {
    it.copy(state = if (it.state == AssistantState.IDLE) AssistantState.LISTENING else AssistantState.IDLE)
  }

  fun pushToTalk() = _ui.update { it.copy(state = AssistantState.RECORDING) }
}

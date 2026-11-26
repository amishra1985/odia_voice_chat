package com.aaryan.odiachat

/** The five states shown on the Home screen. The whole app moves through these in a loop. */
enum class AssistantState(val label: String) {
  IDLE("Idle"),                // not listening at all
  LISTENING("Listening"),      // waiting for "Hey Aaryan"
  RECORDING("Recording"),      // wake word heard, recording your question
  THINKING("Thinking"),        // waiting for Gemini
  SPEAKING("Speaking"),        // playing Gemini's spoken reply
}

/** One line of the transcript. */
data class ChatLine(
  val fromUser: Boolean,
  val text: String,
  val isSkill: Boolean = false,
  val imageJpeg: ByteArray? = null, // a photo Aaryan took (shown as a thumbnail)
)

/** Everything the UI needs to draw itself. */
data class UiState(
  val state: AssistantState = AssistantState.IDLE,
  val audioLevel: Float = 0f,            // 0..1, drives the live level meter
  val listeningEnabled: Boolean = false, // wake word mode on/off
  val wakeScore: Float = 0f,             // latest wake word score 0..1 (handy for tuning the threshold)
  val transcript: List<ChatLine> = emptyList(),
  val error: String? = null,
)

package com.aaryan.odiachat.sarvam

import com.aaryan.odiachat.providers.SpeechToText
import com.aaryan.odiachat.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sarvam "Saaras" speech-to-text. Sends the recorded WAV and gets text back.
 * language_code "unknown" lets Sarvam detect the language, so you can speak Odia, Hindi,
 * English, ... (Odia is "od-IN"). One request can hold up to 30 s of audio.
 */
class SarvamSpeechToText(private val settings: SettingsRepository) : SpeechToText {
  override suspend fun transcribe(wav: ByteArray): String = withContext(Dispatchers.IO) {
    val response = SarvamHttp.postMultipart(
      apiKey = settings.sarvamApiKey(),
      path = "/speech-to-text",
      fields = mapOf("model" to MODEL, "mode" to "transcribe", "language_code" to "unknown"),
      fileField = "file", fileName = "speech.wav", fileType = "audio/wav", file = wav,
    )
    val text = response.optString("transcript").trim()
    if (text.isEmpty()) throw SarvamException("Sarvam didn't catch that. Please try again.")
    text
  }

  private companion object {
    const val MODEL = "saaras:v4"
  }
}

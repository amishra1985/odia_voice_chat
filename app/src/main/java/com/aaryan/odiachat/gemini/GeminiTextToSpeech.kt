package com.aaryan.odiachat.gemini

import android.util.Base64
import com.aaryan.odiachat.audio.Wav
import com.aaryan.odiachat.providers.PcmAudio
import com.aaryan.odiachat.providers.TextToSpeech
import com.aaryan.odiachat.settings.SettingsRepository
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gemini TTS. Returns 24 kHz mono 16-bit audio (per the docs, a WAV file for normal requests).
 * The voice and model come from Settings.
 */
class GeminiTextToSpeech(private val settings: SettingsRepository) : TextToSpeech {
  override suspend fun synthesize(text: String): PcmAudio {
    val s = settings.settings.value
    val body = JSONObject()
      .put("model", s.ttsModel)
      .put(
        "input",
        JSONArray().put(
          JSONObject()
            .put("type", "user_input")
            .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
        ),
      )
      .put("response_format", JSONObject().put("type", "audio"))
      .put(
        "generation_config",
        JSONObject().put("speech_config", JSONArray().put(JSONObject().put("voice", s.voice))),
      )

    val response = GeminiHttp.post(settings.apiKey(), body)
    val audio = GeminiHttp.outputContent(response, "audio").firstOrNull()
      ?: throw GeminiException("Gemini TTS returned no audio.")
    val bytes = Base64.decode(audio.getString("data"), Base64.DEFAULT)
    // WAV file -> read its header; otherwise it's headerless 24 kHz PCM.
    return if (Wav.isWav(bytes)) Wav.parse(bytes) else PcmAudio(bytes, 24_000)
  }
}

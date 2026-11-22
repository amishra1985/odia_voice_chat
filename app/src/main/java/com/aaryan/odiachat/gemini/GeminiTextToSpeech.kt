package com.aaryan.odiachat.gemini

import android.util.Base64
import com.aaryan.odiachat.providers.PcmAudio
import com.aaryan.odiachat.providers.TextToSpeech
import com.aaryan.odiachat.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gemini TTS, streamed. We ask for raw 24 kHz 16-bit mono PCM ("audio/l16") and receive it
 * in small chunks ("step.delta" events), so the first sound plays after ~1-2 s instead of
 * waiting for the whole reply. The voice and model come from Settings.
 */
class GeminiTextToSpeech(private val settings: SettingsRepository) : TextToSpeech {
  override fun synthesize(text: String): Flow<PcmAudio> = flow {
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
      .put(
        "response_format",
        JSONObject().put("type", "audio").put("mime_type", "audio/l16").put("sample_rate", SAMPLE_RATE),
      )
      .put(
        "generation_config",
        JSONObject().put("speech_config", JSONArray().put(JSONObject().put("voice", s.voice))),
      )

    var gotAudio = false
    GeminiHttp.postStream(settings.apiKey(), body).collect { event ->
      val delta = event.optJSONObject("delta") ?: return@collect
      if (event.optString("event_type") == "step.delta" && delta.optString("type") == "audio") {
        gotAudio = true
        emit(PcmAudio(Base64.decode(delta.getString("data"), Base64.DEFAULT), SAMPLE_RATE))
      }
    }
    if (!gotAudio) throw GeminiException("Gemini TTS returned no audio.")
  }

  private companion object {
    const val SAMPLE_RATE = 24_000
  }
}

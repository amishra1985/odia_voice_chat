package com.aaryan.odiachat.sarvam

import com.aaryan.odiachat.providers.PcmAudio
import com.aaryan.odiachat.providers.TextToSpeech
import com.aaryan.odiachat.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONObject

/**
 * Sarvam "Bulbul" text-to-speech, streamed (POST /text-to-speech/stream): the answer is raw
 * audio bytes that arrive while they are generated, so playback starts early.
 * We ask for "linear16" (16-bit PCM) at 24 kHz, which AudioPlayer can play directly.
 * The language is picked from the script of the reply (Odia script -> od-IN, ...).
 */
class SarvamTextToSpeech(private val settings: SettingsRepository) : TextToSpeech {
  override fun synthesize(text: String): Flow<PcmAudio> = flow {
    val s = settings.settings.value
    val body = JSONObject()
      .put("text", text.take(MAX_CHARS))
      .put("language_code", SarvamHttp.languageCodeFor(text))
      .put("model", MODEL)
      .put("speaker", s.sarvamSpeaker)
      .put("pace", Math.round(s.sarvamPace * 100) / 100.0) // speaking speed, 0.5..2.0
      .put("speech_sample_rate", SAMPLE_RATE)
      .put("output_audio_codec", "linear16")

    val conn = SarvamHttp.postJson(settings.sarvamApiKey(), "/text-to-speech/stream", body)
    try {
      val input = conn.inputStream
      val buffer = ByteArray(8192)
      var first = true
      while (true) {
        currentCoroutineContext().ensureActive()
        val n = input.read(buffer)
        if (n < 0) break
        var chunk = buffer.copyOf(n)
        // In case the audio comes wrapped in a WAV file, skip its header.
        if (first) chunk = stripWavHeader(chunk)
        first = false
        if (chunk.isNotEmpty()) emit(PcmAudio(chunk, SAMPLE_RATE))
      }
    } finally {
      conn.disconnect()
    }
  }.flowOn(Dispatchers.IO)

  /** If [bytes] start with a WAV ("RIFF") header, return only what follows the "data" tag. */
  private fun stripWavHeader(bytes: ByteArray): ByteArray {
    if (bytes.size < 12 || String(bytes, 0, 4) != "RIFF") return bytes
    for (i in 12 until bytes.size - 8) {
      if (bytes[i] == 'd'.code.toByte() && String(bytes, i, 4) == "data") {
        return bytes.copyOfRange(i + 8, bytes.size)
      }
    }
    return bytes
  }

  private companion object {
    const val MODEL = "bulbul:v3"     // bulbul:v4-flash may not support Odia yet
    const val SAMPLE_RATE = 24_000
    const val MAX_CHARS = 3_500       // limit of the streaming endpoint
  }
}

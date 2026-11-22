package com.aaryan.odiachat

import android.util.Log
import com.aaryan.odiachat.audio.AudioPlayer
import com.aaryan.odiachat.audio.EnergyVad
import com.aaryan.odiachat.audio.MicRecorder
import com.aaryan.odiachat.audio.Wav
import com.aaryan.odiachat.gemini.GeminiLlmClient
import com.aaryan.odiachat.gemini.GeminiTextToSpeech
import com.aaryan.odiachat.providers.LlmClient
import com.aaryan.odiachat.providers.PassThroughSpeechToText
import com.aaryan.odiachat.providers.SpeechToText
import com.aaryan.odiachat.providers.TextToSpeech
import com.aaryan.odiachat.providers.UserTurn
import com.aaryan.odiachat.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The heart of the app: one conversation turn is
 *   record (until you stop talking) -> [SpeechToText] -> [LlmClient] -> [TextToSpeech] -> play.
 *
 * This is the only place that picks provider implementations. To try another provider,
 * change the three lines marked "Providers" below.
 */
class AssistantEngine(private val settings: SettingsRepository) {
  // Providers
  private val stt: SpeechToText = PassThroughSpeechToText()
  private val llm: LlmClient = GeminiLlmClient(settings)
  private val tts: TextToSpeech = GeminiTextToSpeech(settings)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var turnJob: Job? = null

  private val _ui = MutableStateFlow(UiState())
  val ui: StateFlow<UiState> = _ui

  /** Start a turn now. If Aaryan is busy (e.g. speaking), interrupt it first. */
  fun pushToTalk() {
    turnJob?.cancel()
    turnJob = scope.launch { runTurn() }
  }

  /** Stop whatever is happening (recording, waiting, or speaking). */
  fun stop() {
    turnJob?.cancel()
  }

  fun clearConversation() {
    stop()
    llm.resetConversation()
    _ui.update { it.copy(transcript = emptyList(), error = null) }
  }

  private suspend fun runTurn() {
    try {
      _ui.update { it.copy(state = AssistantState.RECORDING, error = null) }
      val wav = recordUtterance()
      if (wav == null) {
        _ui.update { it.copy(error = "I didn't hear anything.") }
        return
      }

      val t0 = System.currentTimeMillis()
      _ui.update { it.copy(state = AssistantState.THINKING, audioLevel = 0f) }
      val text = stt.transcribe(wav) // null = send the audio itself to the LLM
      val turn = if (text != null) UserTurn(text = text) else UserTurn(audioWav = wav)
      val reply = llm.send(turn, systemPrompt())
      val t1 = System.currentTimeMillis()
      _ui.update {
        it.copy(
          transcript = it.transcript +
            ChatLine(fromUser = true, text = text ?: reply.userTranscript.ifBlank { "(audio)" }) +
            ChatLine(fromUser = false, text = reply.replyText)
        )
      }

      AudioPlayer.play(tts.synthesize(reply.replyText)) {
        val t2 = System.currentTimeMillis()
        Log.i(TAG, "Timing: LLM ${t1 - t0} ms, TTS first audio ${t2 - t1} ms, total ${t2 - t0} ms")
        _ui.update { it.copy(state = AssistantState.SPEAKING) }
      }
    } catch (e: CancellationException) {
      throw e // normal: the user pressed stop or started a new turn
    } catch (e: Exception) {
      Log.w(TAG, "Turn failed: ${e.message}") // message only; never contains the API key
      _ui.update { it.copy(error = e.message ?: e.toString()) }
    } finally {
      _ui.update { it.copy(state = AssistantState.IDLE, audioLevel = 0f) }
    }
  }

  /** Record until the VAD says you stopped talking. Returns a WAV file, or null if silent. */
  private suspend fun recordUtterance(): ByteArray? {
    val vad = EnergyVad()
    val frames = mutableListOf<ShortArray>()
    var result = EnergyVad.Result.CONTINUE
    MicRecorder.frames().first { frame ->
      frames += frame
      _ui.update { it.copy(audioLevel = MicRecorder.level(frame)) }
      result = vad.accept(frame)
      result != EnergyVad.Result.CONTINUE // returning true stops the mic
    }
    if (result == EnergyVad.Result.NO_SPEECH) return null
    return Wav.fromPcm(Wav.shortsToBytes(frames), MicRecorder.SAMPLE_RATE)
  }

  private fun systemPrompt(): String {
    val s = settings.settings.value
    return s.systemPrompt +
      "\n\nPreferred reply language: ${s.language} (use it unless the user speaks a different language)."
  }

  private companion object {
    const val TAG = "AssistantEngine"
  }
}

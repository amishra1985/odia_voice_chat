package com.aaryan.odiachat

import android.content.Context
import android.util.Log
import com.aaryan.odiachat.audio.Beep
import com.aaryan.odiachat.audio.Microphone
import kotlinx.coroutines.withTimeoutOrNull
import com.aaryan.odiachat.audio.MicUnavailableException
import kotlinx.coroutines.delay
import com.aaryan.odiachat.providers.WakeWordDetector
import com.aaryan.odiachat.skills.SkillRegistry
import com.aaryan.odiachat.wakeword.OpenWakeWordDetector
import kotlinx.coroutines.cancelAndJoin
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
import com.aaryan.odiachat.sarvam.SarvamLlmClient
import com.aaryan.odiachat.sarvam.SarvamSpeechToText
import com.aaryan.odiachat.sarvam.SarvamTextToSpeech
import com.aaryan.odiachat.settings.PROVIDER_SARVAM
import com.aaryan.odiachat.settings.Personality
import com.aaryan.odiachat.settings.buildSystemPrompt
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
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The heart of the app: one conversation turn is
 *   record (until you stop talking) -> [SpeechToText] -> [LlmClient] -> [TextToSpeech] -> play.
 *
 * This is the only place that picks provider implementations: Gemini or Sarvam AI for each
 * step, as chosen in Settings (see "Providers" below). Adding another provider = one more
 * implementation of the interface and one more branch here.
 */
class AssistantEngine(private val context: Context, private val settings: SettingsRepository) {
  // Providers. Each is created once; Settings decides which one each turn uses.
  private val geminiStt: SpeechToText = PassThroughSpeechToText() // Gemini hears the audio itself
  private val sarvamStt: SpeechToText = SarvamSpeechToText(settings)
  private val geminiLlm: LlmClient = GeminiLlmClient(settings)
  private val sarvamLlm: LlmClient = SarvamLlmClient(settings)
  private val geminiTts: TextToSpeech = GeminiTextToSpeech(settings)
  private val sarvamTts: TextToSpeech = SarvamTextToSpeech(settings)

  private val llm: LlmClient
    get() = if (settings.settings.value.llmProvider == PROVIDER_SARVAM) sarvamLlm else geminiLlm
  // Sarvam chat reads text only, so it always needs a real speech-to-text step.
  private val stt: SpeechToText
    get() = settings.settings.value.let {
      if (it.sttProvider == PROVIDER_SARVAM || it.llmProvider == PROVIDER_SARVAM) sarvamStt else geminiStt
    }
  private val tts: TextToSpeech
    get() = if (settings.settings.value.ttsProvider == PROVIDER_SARVAM) sarvamTts else geminiTts
  // Loaded on first use; set back to null when you pick another wake word model in Settings.
  private var wakeWordDetector: WakeWordDetector? = null
  private val wakeWord: WakeWordDetector
    get() = wakeWordDetector ?: OpenWakeWordDetector(context).also { wakeWordDetector = it }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  /** Everything the LLM can do (built-in skills + MCP server tools). */
  val skills = SkillRegistry(
    context, settings, scope,
    onTimerDone = { label ->
      announce("⏰ $label", "$label ଟାଇମର ଶେଷ ହେଲା।") // "<label> timer finished."
    },
    onPhoto = { jpeg -> pendingPhoto = jpeg },
  )
  @Volatile private var pendingPhoto: ByteArray? = null // shown with the skill line that took it
  private var job: Job? = null       // the one thing running right now (listening or a turn)
  private var listeningEnabled = false

  private val _ui = MutableStateFlow(UiState())
  val ui: StateFlow<UiState> = _ui

  init {
    // The level meter and the "mic unavailable" message come straight from the shared mic.
    scope.launch { Microphone.level.collect { level -> _ui.update { it.copy(audioLevel = level) } } }
    scope.launch {
      Microphone.available.collect { ok ->
        _ui.update {
          when {
            !ok -> it.copy(error = MicUnavailableException().message + " Retrying…")
            it.error?.startsWith("No sound") == true -> it.copy(error = null)
            else -> it
          }
        }
      }
    }
  }

  /** Listen for "Hey Aaryan" continuously; each detection starts a conversation turn. */
  fun startListening() {
    Microphone.hold("listening") // keep the mic open the whole time, even while thinking/speaking
    listeningEnabled = true
    _ui.update { it.copy(listeningEnabled = true) }
    restart { listenLoop() }
  }

  /**
   * The wake word model was changed in Settings. Stop whatever is running (so the old model
   * isn't in use), unload it, and start listening again with the new one if listening was on.
   */
  fun wakeWordModelChanged() = restart {
    wakeWordDetector?.close()
    wakeWordDetector = null
    if (listeningEnabled) listenLoop() else _ui.update { it.copy(state = AssistantState.IDLE) }
  }

  fun stopListening() {
    listeningEnabled = false
    Microphone.release("listening")
    _ui.update { it.copy(listeningEnabled = false) }
    restart { _ui.update { it.copy(state = AssistantState.IDLE) } }
  }

  /** Start a turn now. If Aaryan is busy (e.g. speaking), interrupt it first. */
  fun pushToTalk() = restart {
    conversation()
    if (listeningEnabled) listenLoop()
  }

  /** Stop the current turn (recording, waiting, or speaking); keep listening if it was on. */
  fun stop() = restart { if (listeningEnabled) listenLoop() }

  /**
   * Cancel the running job, wait for it to finish (so two loops never use the mic or the
   * wake word models at the same time), then run [block].
   */
  private fun restart(block: suspend () -> Unit) {
    val previous = job
    job = scope.launch {
      previous?.cancelAndJoin()
      block()
    }
  }

  private suspend fun listenLoop() {
    try {
      while (true) {
        waitForWakeWord()
        _ui.update { it.copy(error = null) }
        Beep.play() // tell the user we heard them
        conversation()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Listening failed: ${e.message}")
      listeningEnabled = false
      Microphone.release("listening")
      _ui.update {
        it.copy(state = AssistantState.IDLE, listeningEnabled = false,
          error = "Wake word stopped: ${e.message}")
      }
    }
  }

  /** Read the mic until the wake word score passes the threshold (outside the cooldown). */
  private suspend fun waitForWakeWord() {
    _ui.update { it.copy(state = AssistantState.LISTENING) }
    wakeWord.reset()
    val s = settings.settings.value
    val ignoreUntil = lastDetection + (s.cooldownSeconds * 1000).toLong()
    try {
      Microphone.frames.first { frame ->
        val score = wakeWord.process(frame)
        _ui.update { it.copy(wakeScore = score) }
        score >= s.wakeThreshold && System.currentTimeMillis() > ignoreUntil
      }
      lastDetection = System.currentTimeMillis()
      Log.i(TAG, "Wake word detected")
    } finally {
      _ui.update { it.copy(wakeScore = 0f) }
    }
  }

  private var lastDetection = 0L

  fun clearConversation() {
    stop()
    geminiLlm.resetConversation()
    sarvamLlm.resetConversation()
    _ui.update { it.copy(transcript = emptyList(), error = null) }
  }

  /**
   * A conversation: one turn, then (if "Continue conversation" is on) keep listening for
   * follow-up questions without the wake word, until you stay quiet for a few seconds.
   */
  private suspend fun conversation() {
    var followUp = false
    while (runTurn(followUp) && settings.settings.value.followUp) {
      followUp = true
    }
  }

  /** One question and answer. Returns true if Aaryan answered (so a follow-up makes sense). */
  private suspend fun runTurn(followUp: Boolean = false): Boolean {
    var answered = false
    try {
      if (followUp) {
        delay(300)  // let the room go quiet after Aaryan's voice, so it isn't recorded
        Beep.play() // "your turn"
      }
      _ui.update { it.copy(state = AssistantState.RECORDING, error = null) }
      // A follow-up stops early if "Continuous chat" is switched off meanwhile.
      val wav = recordUtterance(stopEarly = { followUp && !settings.settings.value.followUp })
      if (wav == null) {
        // Silence after a reply just ends the conversation; on a first turn it's worth saying.
        if (!followUp) _ui.update { it.copy(error = "I didn't hear anything.") }
        return false
      }

      val t0 = System.currentTimeMillis()
      _ui.update { it.copy(state = AssistantState.THINKING) }
      val text = stt.transcribe(wav) // null = send the audio itself to the LLM
      val tStt = System.currentTimeMillis()
      // ODIA_NOTE: without it, a question in Hindi was sometimes answered in Hindi.
      val note = turnNote()
      val turn = if (text != null) UserTurn(text = text, note = note)
      else UserTurn(audioWav = wav, note = note)
      val skillLines = mutableListOf<ChatLine>()
      val reply = llm.send(turn, systemPrompt(), skills.skills()) { name, args ->
        skillLines += ChatLine(fromUser = false, text = "🔧 $name $args", isSkill = true)
      }
      // If the camera was used, show the photo under the skill lines.
      pendingPhoto?.let { skillLines += ChatLine(false, "📷", isSkill = true, imageJpeg = it) }
      pendingPhoto = null
      val t1 = System.currentTimeMillis()
      _ui.update {
        it.copy(
          transcript = it.transcript +
            ChatLine(fromUser = true, text = text ?: reply.userTranscript.ifBlank { "(audio)" }) +
            skillLines +
            ChatLine(fromUser = false, text = reply.replyText)
        )
      }

      AudioPlayer.play(tts.synthesize(reply.replyText)) {
        val t2 = System.currentTimeMillis()
        Log.i(TAG, "Timing: STT ${tStt - t0} ms, LLM ${t1 - tStt} ms, " +
          "TTS first audio ${t2 - t1} ms, total ${t2 - t0} ms")
        _ui.update { it.copy(state = AssistantState.SPEAKING) }
      }
      answered = true
    } catch (e: CancellationException) {
      throw e // normal: the user pressed stop or started a new turn
    } catch (e: Exception) {
      Log.w(TAG, "Turn failed: ${e.message}") // message only; never contains the API key
      _ui.update { it.copy(error = e.message ?: e.toString()) }
    } finally {
      _ui.update { it.copy(state = AssistantState.IDLE) }
    }
    return answered
  }

  /**
   * Say something without being asked (e.g. a timer finished). Interrupts whatever is running,
   * then goes back to listening if it was on.
   */
  fun announce(screenText: String, spokenText: String) = restart {
    try {
      _ui.update { it.copy(transcript = it.transcript + ChatLine(false, screenText, isSkill = true)) }
      repeat(3) { Beep.play() }
      _ui.update { it.copy(state = AssistantState.SPEAKING) }
      AudioPlayer.play(tts.synthesize(spokenText))
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Announcement failed: ${e.message}")
    } finally {
      _ui.update { it.copy(state = AssistantState.IDLE) }
    }
    if (listeningEnabled) listenLoop()
  }

  /** Record until the VAD says you stopped talking. Returns a WAV file, or null if silent. */
  private suspend fun recordUtterance(stopEarly: () -> Boolean = { false }): ByteArray? {
    val vad = EnergyVad()
    val frames = mutableListOf<ShortArray>()
    var result = EnergyVad.Result.CONTINUE
    Microphone.hold("turn") // usually already open (screen/listening); this covers the rest
    try {
      // The time limit covers the case where the mic delivers nothing at all.
      withTimeoutOrNull(RECORD_TIMEOUT_MS) {
        Microphone.frames.first { frame ->
          frames += frame
          result = vad.accept(frame)
          if (stopEarly()) result = EnergyVad.Result.NO_SPEECH
          result != EnergyVad.Result.CONTINUE // true = stop reading
        }
      }
    } finally {
      Microphone.release("turn")
    }
    if (result != EnergyVad.Result.END_OF_SPEECH) return null
    return Wav.fromPcm(Wav.shortsToBytes(frames), MicRecorder.SAMPLE_RATE)
  }

  /**
   * Sent after each question: the reply language, plus facts the LLM would otherwise call a
   * tool for (every tool call is another full round trip to the LLM, ~2 s).
   */
  private fun turnNote(): String {
    val now = ZonedDateTime.now()
      .format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH))
    return "$ODIA_NOTE Now: $now. Volume: ${skills.volume.currentPercent()}%."
  }

  private fun systemPrompt(): String {
    val s = settings.settings.value
    return buildSystemPrompt(Personality.fromLabel(s.personality), s.userName, s.userTitle, s.extraPrompt) +
      "\n\nYou can see through the device camera with the take_photo tool." +
      "\n\nUsing tools: most questions need NO tool. Answer greetings, chat, general knowledge, " +
      "advice, and the date, time and volume (given after each question) directly. Call a tool " +
      "only to do an action or to get live data you don't have, and call each tool at most once " +
      "per question. When a question needs a tool, call it BEFORE you answer; never reply that " +
      "you are checking or looking. For questions about the home, call GetLiveContext with no " +
      "arguments (it returns everything at once), then answer from it. If a tool fails twice, " +
      "stop calling tools and tell the user what you could not do."
  }

  private companion object {
    const val TAG = "AssistantEngine"
    const val RECORD_TIMEOUT_MS = 25_000L
    const val ODIA_NOTE = "Reply in Odia script only."
  }
}

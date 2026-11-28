package com.aaryan.odiachat.providers

import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

/*
 * The swappable building blocks of the assistant. Each one is an interface so a
 * different provider (e.g. Sarvam AI for Odia) can be dropped in without touching the rest
 * of the app. Only AssistantEngine decides which implementation is used.
 */

/** Detects the wake word in a stream of audio frames. */
interface WakeWordDetector : AutoCloseable {
  /** Feed one 80 ms frame (1280 samples, 16 kHz mono PCM). Returns the wake word score, 0..1. */
  fun process(frame: ShortArray): Float

  /** Clear internal buffers, e.g. after a detection. */
  fun reset()
}

/** Turns recorded speech into text. */
interface SpeechToText {
  /** Returns the transcript, or null if the LLM should receive the raw audio instead. */
  suspend fun transcribe(wav: ByteArray): String?
}

/**
 * What the user said this turn: either audio, text, or both.
 * [note] is a short instruction for the model, sent right after the user's words (it is not
 * part of what they said). Models follow an instruction placed there much more reliably than
 * one in the long system prompt; we use it to keep replies in Odia.
 */
class UserTurn(val audioWav: ByteArray? = null, val text: String? = null, val note: String? = null)

/** The LLM's answer, plus what it heard the user say (for the on-screen transcript). */
data class LlmReply(val userTranscript: String, val replyText: String)

/**
 * Something the LLM can do: get the time, set a timer, call a Home Assistant tool, ...
 * The LLM reads [name], [description] and [parameters] (a JSON Schema) to decide when and
 * how to call it; the app then calls [run] and sends the returned text back to the LLM.
 */
interface Skill {
  val name: String
  val description: String
  val parameters: JSONObject
  suspend fun run(args: JSONObject): String

  /**
   * Most skills only return text, so they just implement [run]. A skill that also returns a
   * picture for the LLM to look at (like the camera) overrides this instead.
   */
  suspend fun runForResult(args: JSONObject): SkillResult = SkillResult(run(args))
}

/** What a skill gives back to the LLM: text, and optionally a JPEG image. */
class SkillResult(val text: String, val imageJpeg: ByteArray? = null)

/** A chat model that remembers the conversation until [resetConversation] is called. */
interface LlmClient {
  /**
   * Send one user turn. The model may call any of [skills] (possibly several rounds) before
   * answering; [onSkillCall] is told about each call so the UI can show it.
   */
  suspend fun send(
    turn: UserTurn,
    systemPrompt: String,
    skills: List<Skill> = emptyList(),
    onSkillCall: (name: String, args: JSONObject) -> Unit = { _, _ -> },
  ): LlmReply

  fun resetConversation()
}

/** Raw 16-bit mono PCM audio. */
class PcmAudio(val bytes: ByteArray, val sampleRate: Int)

/**
 * Turns text into speech. Returns a stream of audio chunks so playback can start
 * before the whole reply has been generated (much lower delay).
 */
interface TextToSpeech {
  fun synthesize(text: String): Flow<PcmAudio>
}

/**
 * "No speech-to-text step": Gemini understands audio directly, so we just pass the audio
 * through to the LLM. A real STT provider would return text here instead.
 */
class PassThroughSpeechToText : SpeechToText {
  override suspend fun transcribe(wav: ByteArray): String? = null
}

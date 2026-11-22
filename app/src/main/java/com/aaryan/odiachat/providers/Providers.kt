package com.aaryan.odiachat.providers

import kotlinx.coroutines.flow.Flow

/*
 * The four swappable building blocks of the assistant. Each one is an interface so a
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

/** What the user said this turn: either audio, text, or both. */
class UserTurn(val audioWav: ByteArray? = null, val text: String? = null)

/** The LLM's answer, plus what it heard the user say (for the on-screen transcript). */
data class LlmReply(val userTranscript: String, val replyText: String)

/** A chat model that remembers the conversation until [resetConversation] is called. */
interface LlmClient {
  suspend fun send(turn: UserTurn, systemPrompt: String): LlmReply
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

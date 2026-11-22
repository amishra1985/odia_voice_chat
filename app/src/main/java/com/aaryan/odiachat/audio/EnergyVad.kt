package com.aaryan.odiachat.audio

import kotlin.math.max

/**
 * A very simple voice activity detector based on loudness.
 *
 * It tracks the background noise level, treats frames much louder than that as speech,
 * and ends the utterance after [silenceToEndMs] of quiet following some speech.
 * Feed it one 80 ms frame at a time.
 */
class EnergyVad(
  private val silenceToEndMs: Int = 1_000,   // pause length that means "I'm done talking"
  private val noSpeechTimeoutMs: Int = 6_000, // give up if nothing is said at all
  private val maxUtteranceMs: Int = 20_000,   // hard cap on one question
  private val frameMs: Int = 80,
) {
  enum class Result { CONTINUE, END_OF_SPEECH, NO_SPEECH }

  private var noiseFloor = -1.0 // rms of background noise; -1 = not yet measured
  private var heardSpeech = false
  private var silenceMs = 0
  private var totalMs = 0

  fun accept(frame: ShortArray): Result {
    val rms = MicRecorder.rms(frame)
    totalMs += frameMs
    if (noiseFloor < 0) noiseFloor = rms

    // Speech = clearly louder than the background, and not just tiny noise.
    val isSpeech = rms > max(noiseFloor * 3.0, MIN_SPEECH_RMS)
    if (isSpeech) {
      heardSpeech = true
      silenceMs = 0
    } else {
      silenceMs += frameMs
      // Slowly follow the background level while nobody is talking.
      noiseFloor = 0.95 * noiseFloor + 0.05 * rms
    }

    return when {
      heardSpeech && silenceMs >= silenceToEndMs -> Result.END_OF_SPEECH
      heardSpeech && totalMs >= maxUtteranceMs -> Result.END_OF_SPEECH
      !heardSpeech && totalMs >= noSpeechTimeoutMs -> Result.NO_SPEECH
      else -> Result.CONTINUE
    }
  }

  private companion object {
    const val MIN_SPEECH_RMS = 300.0 // about -40 dBFS
  }
}

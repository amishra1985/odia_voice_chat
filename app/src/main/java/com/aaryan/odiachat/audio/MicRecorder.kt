package com.aaryan.odiachat.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

/** Thrown when the mic only delivers digital silence (muted, or another app is using it). */
class MicUnavailableException :
  Exception("No sound from the microphone. It may be muted or in use by another app.")

/**
 * Reads the microphone as a stream of 80 ms frames (1280 samples of 16 kHz mono 16-bit PCM),
 * the frame size openWakeWord expects. The mic is opened when you start collecting the flow
 * and released when collection stops.
 */
object MicRecorder {
  const val SAMPLE_RATE = 16_000
  const val FRAME_SAMPLES = 1_280 // 80 ms
  private const val SILENT_FRAMES_LIMIT = 25 // 2 s
  private const val NO_AUDIO_TIMEOUT_MS = 2_000L

  /** Caller must hold the RECORD_AUDIO permission. */
  @SuppressLint("MissingPermission")
  fun frames(): Flow<ShortArray> = flow {
    val minBuffer = AudioRecord.getMinBufferSize(
      SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
    )
    val recorder = AudioRecord(
      MediaRecorder.AudioSource.VOICE_RECOGNITION, // tuned for speech, no auto gain on most devices
      SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
      max(minBuffer, FRAME_SAMPLES * 2 * 4),
    )
    check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Could not open the microphone." }
    recorder.startRecording()
    var silentFrames = 0
    try {
      while (currentCoroutineContext().isActive) {
        val frame = ShortArray(FRAME_SAMPLES)
        var filled = 0
        var lastAudioAt = System.currentTimeMillis()
        while (filled < FRAME_SAMPLES) {
          // Non-blocking read: if Android has taken the mic away, a blocking read can hang
          // forever (and burn CPU). This way we notice when no audio arrives for 2 s.
          val n = recorder.read(frame, filled, FRAME_SAMPLES - filled, AudioRecord.READ_NON_BLOCKING)
          check(n >= 0) { "Microphone read error $n" }
          if (n > 0) {
            filled += n
            lastAudioAt = System.currentTimeMillis()
          } else {
            if (System.currentTimeMillis() - lastAudioAt > NO_AUDIO_TIMEOUT_MS) throw MicUnavailableException()
            delay(20) // wait for the next bit of audio
          }
        }
        // A real mic always has a little noise. Exact zeros for 2 s means Android is giving us
        // silence instead of audio (another app has the mic, or it is muted). Give up so the
        // caller can show a message, instead of spinning on a dead recorder.
        silentFrames = if (frame.all { it == 0.toShort() }) silentFrames + 1 else 0
        if (silentFrames >= SILENT_FRAMES_LIMIT) throw MicUnavailableException()
        emit(frame)
      }
    } finally {
      recorder.stop()
      recorder.release()
    }
  }.flowOn(Dispatchers.IO)

  /** Root-mean-square loudness of a frame, in 16-bit sample units (0..32768). */
  fun rms(frame: ShortArray): Double {
    var sum = 0.0
    for (s in frame) sum += s.toDouble() * s
    return sqrt(sum / frame.size)
  }

  /** Loudness as 0..1 for the level meter (-60 dBFS = 0, 0 dBFS = 1). */
  fun level(frame: ShortArray): Float {
    val db = 20 * log10(max(rms(frame), 1.0) / 32768.0)
    return ((db + 60) / 60).toFloat().coerceIn(0f, 1f)
  }
}

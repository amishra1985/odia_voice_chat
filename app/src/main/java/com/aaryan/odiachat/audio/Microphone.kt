package com.aaryan.odiachat.audio

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The app's single, shared microphone.
 *
 * Instead of opening and closing the mic for each step (listen, record, ...), we keep ONE
 * recording open for as long as anybody "holds" it, and everyone reads the same [frames].
 * That way another app (e.g. a Home Assistant bridge) can't grab the mic in the gaps.
 *
 * Holders, by reason:
 *  - "screen":    the app is visible (MainActivity onStart/onStop)
 *  - "listening": wake word listening is on (also in the background)
 *  - "turn":      a conversation turn is recording
 */
object Microphone {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val holders = mutableSetOf<String>()
  private var captureJob: Job? = null

  private val _frames = MutableSharedFlow<ShortArray>(
    extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST,
  )
  /** 80 ms frames (1280 samples, 16 kHz mono). Only flows while someone holds the mic. */
  val frames: SharedFlow<ShortArray> = _frames

  private val _level = MutableStateFlow(0f)
  /** Live loudness 0..1 for the level meter. */
  val level: StateFlow<Float> = _level

  private val _available = MutableStateFlow(true)
  /** False while the mic gives no audio (muted, or another app has it). We keep retrying. */
  val available: StateFlow<Boolean> = _available

  @Synchronized
  fun hold(reason: String) {
    holders += reason
    if (captureJob == null) captureJob = scope.launch { captureLoop() }
  }

  @Synchronized
  fun release(reason: String) {
    holders -= reason
    if (holders.isEmpty()) {
      captureJob?.cancel()
      captureJob = null
      _level.value = 0f
      _available.value = true
    }
  }

  /** Keep recording; if the mic is lost, say so and reopen it every few seconds. */
  private suspend fun captureLoop() {
    while (true) {
      try {
        MicRecorder.frames().collect { frame ->
          _available.value = true
          _level.value = MicRecorder.level(frame)
          _frames.emit(frame)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w("Microphone", "Mic unavailable: ${e.message}")
        _available.value = false
        _level.value = 0f
        delay(RETRY_MS)
      }
    }
  }

  private const val RETRY_MS = 3_000L
}

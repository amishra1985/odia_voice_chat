package com.aaryan.odiachat.wakeword

import android.content.Context
import android.util.Log
import com.aaryan.odiachat.audio.MicRecorder
import com.aaryan.odiachat.providers.WakeWordDetector
import java.nio.ByteBuffer
import org.tensorflow.lite.Interpreter

/**
 * On-device wake word detector: the openWakeWord pipeline with three TFLite models.
 *
 *   80 ms of audio (1280 samples)
 *     -> melspectrogram.tflite  : 1760 samples (1280 new + 480 previous) -> 8 frames x 32 mel bins
 *     -> embedding_model.tflite : last 76 mel frames -> one 96-number "embedding"
 *     -> classifier             : last N embeddings (N = 16 = ~1.3 s for most models) -> score 0..1
 *
 * The first two models are openWakeWord's shared feature models (release v0.5.1); the third is
 * your own trained classifier: the built-in hey_aaryan.tflite, or a file picked in Settings
 * (see [WakeWordModels]). N is read from the classifier's input shape [1, N, 96]. Details follow openwakeword/utils.py (AudioFeatures):
 *  - audio goes into the mel model as raw int16 values converted to float (NOT scaled to -1..1),
 *  - mel output is transformed with x / 10 + 2,
 *  - the mel buffer starts filled with ones.
 * tools/wakeword_reference.py is the same algorithm in Python, used to check the scores.
 */
class OpenWakeWordDetector(context: Context) : WakeWordDetector {
  private val options = Interpreter.Options().setNumThreads(1) // one thread is plenty and saves battery
  private val melModel = Interpreter(loadAsset(context, "wakeword/melspectrogram.tflite"), options).apply {
    resizeInput(0, intArrayOf(1, MEL_INPUT_SAMPLES)) // the mel model accepts any length; fix it
    allocateTensors()
  }
  private val embeddingModel = Interpreter(loadAsset(context, "wakeword/embedding_model.tflite"), options)
  private val classifier = Interpreter(WakeWordModels.loadClassifier(context), options)
  private val classifierFrames = classifier.getInputTensor(0).shape()[1] // N

  private val previousTail = ShortArray(OVERLAP_SAMPLES) // last 480 samples of the previous frame
  private val melFrames = ArrayDeque<FloatArray>()       // newest 76 mel frames (32 values each)
  private val embeddings = ArrayDeque<FloatArray>()      // newest N embeddings (96 values each)

  // Reused input/output arrays (shapes match the models, checked with tools/wakeword_reference.py).
  private val melIn = Array(1) { FloatArray(MEL_INPUT_SAMPLES) }
  private val melOut = Array(1) { Array(1) { Array(MEL_FRAMES_PER_CHUNK) { FloatArray(MEL_BINS) } } }
  private val embIn = Array(1) { Array(MEL_WINDOW) { Array(MEL_BINS) { FloatArray(1) } } }
  private val embOut = Array(1) { Array(1) { Array(1) { FloatArray(EMBEDDING_SIZE) } } }
  private val clfIn = Array(1) { Array(classifierFrames) { FloatArray(EMBEDDING_SIZE) } }
  private val clfOut = Array(1) { FloatArray(1) }

  init {
    reset()
  }

  override fun reset() {
    previousTail.fill(0)
    melFrames.clear()
    repeat(MEL_WINDOW) { melFrames.addLast(FloatArray(MEL_BINS) { 1f }) } // as openWakeWord does
    embeddings.clear()
  }

  override fun process(frame: ShortArray): Float {
    require(frame.size == MicRecorder.FRAME_SAMPLES) { "Expected 1280-sample frames" }
    val start = System.nanoTime()
    try {
      return runModels(frame)
    } finally {
      // Every ~10 s, log how long one frame takes (must stay well under 80 ms).
      totalNanos += System.nanoTime() - start
      if (++frameCount % 125L == 0L) {
        Log.i("WakeWord", "Average ${totalNanos / frameCount / 1000} µs per 80 ms frame")
      }
    }
  }

  private var frameCount = 0L
  private var totalNanos = 0L

  private fun runModels(frame: ShortArray): Float {
    // 1) Mel spectrogram of [previous 480 samples + this frame's 1280 samples].
    val input = melIn[0]
    for (i in 0 until OVERLAP_SAMPLES) input[i] = previousTail[i].toFloat()
    for (i in frame.indices) input[OVERLAP_SAMPLES + i] = frame[i].toFloat()
    frame.copyInto(previousTail, 0, frame.size - OVERLAP_SAMPLES, frame.size)
    melModel.run(melIn, melOut)
    for (row in melOut[0][0]) {
      melFrames.addLast(FloatArray(MEL_BINS) { row[it] / 10f + 2f })
      if (melFrames.size > MEL_WINDOW) melFrames.removeFirst()
    }

    // 2) Embedding of the last 76 mel frames.
    melFrames.forEachIndexed { t, mel -> for (b in 0 until MEL_BINS) embIn[0][t][b][0] = mel[b] }
    embeddingModel.run(embIn, embOut)
    embeddings.addLast(embOut[0][0][0].copyOf())
    if (embeddings.size > classifierFrames) embeddings.removeFirst()

    // 3) Classifier on the last N embeddings. Until we have N real ones (~1.3 s after a reset)
    //    report 0, like openWakeWord's warm-up period.
    if (embeddings.size < classifierFrames) return 0f
    embeddings.forEachIndexed { t, e -> e.copyInto(clfIn[0][t]) }
    classifier.run(clfIn, clfOut)
    return clfOut[0][0]
  }

  override fun close() {
    melModel.close()
    embeddingModel.close()
    classifier.close()
  }

  private companion object {
    const val OVERLAP_SAMPLES = 480 // 3 x 160-sample hops, so mel frames line up across chunks
    const val MEL_INPUT_SAMPLES = 1280 + OVERLAP_SAMPLES
    const val MEL_FRAMES_PER_CHUNK = 8
    const val MEL_BINS = 32
    const val MEL_WINDOW = 76
    const val EMBEDDING_SIZE = 96

    /** Load a model file from assets into a direct ByteBuffer, which the Interpreter needs. */
    fun loadAsset(context: Context, path: String): ByteBuffer {
      return WakeWordModels.toDirectBuffer(context.assets.open(path).use { it.readBytes() })
    }
  }
}

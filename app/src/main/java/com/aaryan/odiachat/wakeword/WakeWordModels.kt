package com.aaryan.odiachat.wakeword

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter

/**
 * Where the wake word classifier comes from: the built-in "Hey Aaryan" model in assets, or a
 * .tflite file the user picked in Settings (copied into the app's private storage).
 *
 * Only the classifier is swappable. The two openWakeWord feature models (melspectrogram and
 * embedding) are the same for every wake word, so they always come from assets.
 */
object WakeWordModels {
  const val BUILT_IN_ASSET = "wakeword/hey_aaryan.tflite"

  private fun customFile(context: Context) = File(context.filesDir, "wakeword/custom.tflite")

  fun hasCustom(context: Context) = customFile(context).exists()

  /** The classifier to use right now, ready for the TFLite Interpreter. */
  fun loadClassifier(context: Context): ByteBuffer {
    val custom = customFile(context)
    val bytes = if (custom.exists()) custom.readBytes()
    else context.assets.open(BUILT_IN_ASSET).use { it.readBytes() }
    return toDirectBuffer(bytes)
  }

  /**
   * Copy the picked file into private storage after checking it is an openWakeWord classifier.
   * Returns the file's name (e.g. "hey_jarvis.tflite"). Throws with a readable message if the
   * file is not usable; the current model is then left unchanged. Call off the main thread.
   */
  fun import(context: Context, uri: Uri): String {
    val name = displayName(context, uri) ?: "model.tflite"
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
      ?: throw IllegalArgumentException("Couldn't read the file.")
    save(context, bytes)
    return name
  }

  /**
   * For devices without a system file picker (e.g. Meta Portal): a folder the app can read
   * without any permission. Copy a .tflite there over USB or with
   * `adb push model.tflite /sdcard/Android/data/com.aaryan.odiachat/files/wakeword/`.
   */
  fun dropFolder(context: Context): File? = context.getExternalFilesDir("wakeword")

  /** Import the newest .tflite file in [dropFolder]. Returns its name. Call off the main thread. */
  fun importFromFolder(context: Context): String {
    val folder = dropFolder(context) ?: throw IllegalArgumentException("Storage is not available.")
    val file = folder.listFiles { f -> f.isFile && f.name.endsWith(".tflite", ignoreCase = true) }
      ?.maxByOrNull { it.lastModified() }
      ?: throw IllegalArgumentException("No .tflite file found in ${folder.path}")
    if (file.length() > MAX_BYTES) throw IllegalArgumentException("That file is too big for a wake word model.")
    save(context, file.readBytes())
    return file.name
  }

  /** Check [bytes] and make them the current custom model. */
  private fun save(context: Context, bytes: ByteArray) {
    if (bytes.size > MAX_BYTES) throw IllegalArgumentException("That file is too big for a wake word model.")
    validate(bytes)
    val target = customFile(context)
    target.parentFile?.mkdirs()
    val temp = File(target.parentFile, "custom.tmp")
    temp.writeBytes(bytes)
    if (!temp.renameTo(target)) {
      target.delete()
      temp.renameTo(target)
    }
  }

  /** Go back to the built-in "Hey Aaryan" model. */
  fun useBuiltIn(context: Context) {
    customFile(context).delete()
  }

  /** Turn "hey_jarvis_v0.1.tflite" into "Hey Jarvis" (a guess the user can edit). */
  fun phraseFromFileName(name: String): String =
    name.substringBeforeLast('.')
      .replace(Regex("_v[0-9][0-9.]*$"), "")
      .split('_', '-', ' ').filter { it.isNotBlank() }
      .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
      .ifBlank { "Wake word" }

  /** An openWakeWord classifier takes [1, N, 96] embeddings and returns one score. */
  private fun validate(bytes: ByteArray) {
    val interpreter = try {
      Interpreter(toDirectBuffer(bytes))
    } catch (e: Exception) {
      throw IllegalArgumentException("This is not a TensorFlow Lite (.tflite) model.")
    }
    interpreter.use {
      val input = it.getInputTensor(0).shape()
      val output = it.getOutputTensor(0).shape()
      val ok = it.inputTensorCount == 1 && input.size == 3 && input[0] == 1 && input[1] > 0 &&
        input[2] == 96 && output.contentEquals(intArrayOf(1, 1)) &&
        it.getInputTensor(0).dataType() == DataType.FLOAT32
      if (!ok) {
        throw IllegalArgumentException(
          "This model doesn't look like an openWakeWord classifier: input ${input.contentToString()}, " +
            "output ${output.contentToString()}; expected input [1, N, 96] and output [1, 1]."
        )
      }
      // Run it once to be sure it actually works.
      try {
        it.run(Array(1) { Array(input[1]) { FloatArray(96) } }, Array(1) { FloatArray(1) })
      } catch (e: Exception) {
        throw IllegalArgumentException("The model failed to run: ${e.message}")
      }
    }
  }

  private fun displayName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
      if (it.moveToFirst()) it.getString(0) else null
    }

  fun toDirectBuffer(bytes: ByteArray): ByteBuffer =
    ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { rewind() }

  private const val MAX_BYTES = 20 * 1024 * 1024 // classifiers are usually well under 1 MB
}

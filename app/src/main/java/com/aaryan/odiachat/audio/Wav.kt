package com.aaryan.odiachat.audio

import com.aaryan.odiachat.providers.PcmAudio
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Tiny helpers for the WAV file format (16-bit mono PCM only). */
object Wav {
  /** Wrap raw PCM bytes in a 44-byte WAV header. */
  fun fromPcm(pcm: ByteArray, sampleRate: Int): ByteArray {
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
      .put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVE".toByteArray())
      .put("fmt ".toByteArray()).putInt(16)
      .putShort(1)                 // PCM
      .putShort(1)                 // mono
      .putInt(sampleRate)
      .putInt(sampleRate * 2)      // bytes per second
      .putShort(2)                 // bytes per sample frame
      .putShort(16)                // bits per sample
      .put("data".toByteArray()).putInt(pcm.size)
    return header.array() + pcm
  }

  fun isWav(bytes: ByteArray) =
    bytes.size > 12 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE"

  /** Read a WAV file's sample rate and PCM data by walking its chunks. */
  fun parse(bytes: ByteArray): PcmAudio {
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    var pos = 12
    var sampleRate = 24_000
    while (pos + 8 <= bytes.size) {
      val id = String(bytes, pos, 4)
      val size = buf.getInt(pos + 4)
      if (id == "fmt ") sampleRate = buf.getInt(pos + 12)
      if (id == "data") {
        // Some streams write size 0 / -1 for "unknown"; then take everything that's left.
        val end = if (size <= 0 || pos + 8 + size > bytes.size) bytes.size else pos + 8 + size
        return PcmAudio(bytes.copyOfRange(pos + 8, end), sampleRate)
      }
      pos += 8 + size + (size and 1) // chunks are padded to even sizes
    }
    return PcmAudio(bytes.copyOfRange(44.coerceAtMost(bytes.size), bytes.size), sampleRate)
  }

  fun shortsToBytes(samples: List<ShortArray>): ByteArray {
    val buf = ByteBuffer.allocate(samples.sumOf { it.size } * 2).order(ByteOrder.LITTLE_ENDIAN)
    samples.forEach { frame -> frame.forEach { buf.putShort(it) } }
    return buf.array()
  }
}

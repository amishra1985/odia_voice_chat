package com.aaryan.odiachat.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.aaryan.odiachat.providers.PcmAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Plays a stream of 16-bit mono PCM chunks as they arrive.
 * Suspends until playback finishes; cancel the coroutine to stop early.
 */
object AudioPlayer {
  /** [onFirstAudio] is called when the first chunk starts playing. */
  suspend fun play(chunks: Flow<PcmAudio>, onFirstAudio: () -> Unit = {}) = withContext(Dispatchers.IO) {
    var track: AudioTrack? = null
    var totalFrames = 0L
    var sampleRate = 24_000
    var leftover = ByteArray(0) // a 16-bit sample can be split across two network chunks
    try {
      chunks.collect { chunk ->
        // Create the AudioTrack when the first chunk tells us the sample rate.
        val t = track ?: createTrack(chunk.sampleRate).also {
          track = it
          sampleRate = chunk.sampleRate
          it.play()
          onFirstAudio()
        }
        val all = leftover + chunk.bytes
        val usable = all.size - all.size % 2 // whole samples only
        leftover = all.copyOfRange(usable, all.size)
        // Write in small pieces so cancelling (e.g. push-to-talk while speaking) stops quickly.
        var offset = 0
        while (offset < usable) {
          ensureActive()
          val n = t.write(all, offset, minOf(4096, usable - offset))
          if (n < 0) return@collect
          offset += n
        }
        totalFrames += usable / 2
      }
      // Wait until the last buffered samples have actually been played
      // (with a safety deadline in case the playback position never reaches the end).
      val t = track ?: return@withContext
      val deadline = System.currentTimeMillis() + totalFrames * 1000L / sampleRate + 2_000
      while (t.playbackHeadPosition < totalFrames && System.currentTimeMillis() < deadline) {
        ensureActive()
        delay(50)
      }
    } finally {
      track?.stop()
      track?.release()
    }
  }

  private fun createTrack(sampleRate: Int): AudioTrack {
    val minBuffer = AudioTrack.getMinBufferSize(
      sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
    )
    return AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ASSISTANT)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build()
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setSampleRate(sampleRate)
          .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
          .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
          .build()
      )
      // ~0.5 s of buffer smooths over gaps between network chunks.
      .setBufferSizeInBytes(maxOf(minBuffer * 4, sampleRate))
      .setTransferMode(AudioTrack.MODE_STREAM)
      .build()
  }
}

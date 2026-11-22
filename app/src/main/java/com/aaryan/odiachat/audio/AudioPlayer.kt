package com.aaryan.odiachat.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.aaryan.odiachat.providers.PcmAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Plays 16-bit mono PCM. Suspends until playback finishes; cancel the coroutine to stop early. */
object AudioPlayer {
  suspend fun play(audio: PcmAudio) = withContext(Dispatchers.IO) {
    val format = AudioFormat.Builder()
      .setSampleRate(audio.sampleRate)
      .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
      .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
      .build()
    val minBuffer = AudioTrack.getMinBufferSize(
      audio.sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
    )
    val track = AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ASSISTANT)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build()
      )
      .setAudioFormat(format)
      .setBufferSizeInBytes(minBuffer * 4)
      .setTransferMode(AudioTrack.MODE_STREAM)
      .build()
    try {
      track.play()
      // Write in small chunks so cancelling (e.g. push-to-talk while speaking) stops quickly.
      var offset = 0
      while (offset < audio.bytes.size) {
        ensureActive()
        val n = track.write(audio.bytes, offset, minOf(4096, audio.bytes.size - offset))
        if (n < 0) break
        offset += n
      }
      // Wait until the last buffered samples have actually been played.
      // (With a 2 s safety margin in case the playback position never reaches the end.)
      val totalFrames = audio.bytes.size / 2
      val deadline = System.currentTimeMillis() + totalFrames * 1000L / audio.sampleRate + 2_000
      while (track.playbackHeadPosition < totalFrames && System.currentTimeMillis() < deadline) {
        ensureActive()
        delay(50)
      }
    } finally {
      track.stop()
      track.release()
    }
  }
}

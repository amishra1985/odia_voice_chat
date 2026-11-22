package com.aaryan.odiachat.audio

import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.delay

/** A short beep so you know the wake word was heard and recording has started. */
object Beep {
  suspend fun play() {
    val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 60)
    try {
      tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
      delay(200) // let it finish before the mic opens, so the beep isn't recorded
    } finally {
      tone.release()
    }
  }
}

package com.aaryan.odiachat.skills

import android.content.Context
import android.media.AudioManager
import com.aaryan.odiachat.providers.Skill
import kotlin.math.roundToInt
import org.json.JSONObject

/** "Turn the volume down" / "Set volume to 50%". Controls the media volume (which Aaryan speaks with). */
class VolumeSkill(context: Context) : Skill {
  private val audio = context.getSystemService(AudioManager::class.java)

  override val name = "set_volume"
  override val description =
    "Change the device's media volume (also the volume of your own voice). Give 'percent' for an " +
      "exact level, or 'change' for louder/quieter (e.g. +20 or -20)."
  override val parameters = schema(
    "percent" to prop("integer", "New volume 0-100."),
    "change" to prop("integer", "Relative change in percentage points, e.g. 20 or -20."),
  )

  /** Current media volume 0-100; also put into every question so the LLM rarely needs to ask. */
  fun currentPercent(): Int {
    val stream = AudioManager.STREAM_MUSIC
    return audio.getStreamVolume(stream) * 100 / audio.getStreamMaxVolume(stream)
  }

  override suspend fun run(args: JSONObject): String {
    val stream = AudioManager.STREAM_MUSIC
    val max = audio.getStreamMaxVolume(stream)
    val current = currentPercent()
    val percent = when {
      args.has("percent") -> args.optInt("percent")
      args.has("change") -> current + args.optInt("change")
      else -> return "Current volume is $current%."
    }.coerceIn(0, 100)
    audio.setStreamVolume(stream, (percent / 100.0 * max).roundToInt(), 0)
    return "Volume changed from $current% to $percent%."
  }
}

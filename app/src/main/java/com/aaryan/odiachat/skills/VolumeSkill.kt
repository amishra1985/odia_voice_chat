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
    "Set the device's media volume (also the volume of your own voice) to a percentage 0-100. " +
      "For 'louder'/'quieter', first call with no percent to read the current level."
  override val parameters = schema(
    "percent" to prop("integer", "New volume 0-100. Leave out to just read the current volume."),
  )

  override suspend fun run(args: JSONObject): String {
    val stream = AudioManager.STREAM_MUSIC
    val max = audio.getStreamMaxVolume(stream)
    val currentPercent = audio.getStreamVolume(stream) * 100 / max
    if (!args.has("percent")) return "Current volume is $currentPercent%."
    val percent = args.optInt("percent").coerceIn(0, 100)
    audio.setStreamVolume(stream, (percent / 100.0 * max).roundToInt(), 0)
    return "Volume changed from $currentPercent% to $percent%."
  }
}

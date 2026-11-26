package com.aaryan.odiachat.skills

import com.aaryan.odiachat.providers.Skill
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

/** "What time is it?" / "What's the date today?" */
class TimeSkill : Skill {
  override val name = "get_current_time"
  override val description = "Get the current local date, day of the week and time on the user's device."
  override val parameters = schema()

  override suspend fun run(args: JSONObject): String {
    val now = ZonedDateTime.now()
    return now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, HH:mm", Locale.ENGLISH)) +
      " (time zone ${now.zone.id})"
  }
}

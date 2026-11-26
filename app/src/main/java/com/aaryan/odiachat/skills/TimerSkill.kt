package com.aaryan.odiachat.skills

import com.aaryan.odiachat.providers.Skill
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * "Set a timer for 5 minutes for the tea." When a timer ends, [onDone] is called with its
 * label (the app then beeps and announces it).
 *
 * Timers live in memory: they keep running while the app's process is alive (e.g. while
 * listening in the background), but are lost if Android closes the app.
 */
class TimerSkill(
  private val scope: CoroutineScope,
  private val onDone: (label: String) -> Unit,
) : Skill {
  private class RunningTimer(val label: String, val endsAt: Long, val job: Job)
  private val timers = mutableListOf<RunningTimer>()

  override val name = "timer"
  override val description =
    "Start, list or cancel countdown timers on the device. Use action 'start' with seconds " +
      "(and an optional label), 'list' to see running timers, or 'cancel' to stop all timers."
  override val parameters = schema(
    "action" to prop("string", "What to do", enum = listOf("start", "list", "cancel")),
    "seconds" to prop("integer", "Duration in seconds (for start)"),
    "label" to prop("string", "Short name for the timer, e.g. 'tea' (for start)"),
    required = listOf("action"),
  )

  override suspend fun run(args: JSONObject): String = synchronized(timers) {
    timers.removeAll { !it.job.isActive }
    when (args.optString("action")) {
      "start" -> {
        val seconds = args.optLong("seconds", 0)
        if (seconds <= 0) return "Error: seconds must be a positive number."
        val label = args.optString("label").ifBlank { "timer" }
        val job = scope.launch {
          delay(seconds * 1000)
          onDone(label)
        }
        timers += RunningTimer(label, System.currentTimeMillis() + seconds * 1000, job)
        "Started a $seconds second timer called '$label'."
      }
      "list" -> if (timers.isEmpty()) "No timers are running." else timers.joinToString("; ") {
        "'${it.label}' with ${(it.endsAt - System.currentTimeMillis()) / 1000} seconds left"
      }
      "cancel" -> {
        val n = timers.size
        timers.forEach { it.job.cancel() }
        timers.clear()
        "Cancelled $n timer(s)."
      }
      else -> "Error: unknown action."
    }
  }
}

package com.aaryan.odiachat.skills

import android.content.Context
import com.aaryan.odiachat.providers.Skill
import org.json.JSONArray
import org.json.JSONObject

/** "Add milk to my shopping list" / "What's on my list?" Notes are saved on the device. */
class NotesSkill(context: Context) : Skill {
  private val prefs = context.getSharedPreferences("notes", Context.MODE_PRIVATE)

  override val name = "notes"
  override val description =
    "Keep short notes or a shopping list on the device. 'add' saves text, 'list' reads all " +
      "notes back, 'remove' deletes the note at a 1-based position, 'clear' deletes all notes."
  override val parameters = schema(
    "action" to prop("string", "What to do", enum = listOf("add", "list", "remove", "clear")),
    "text" to prop("string", "The note to add (for add)"),
    "position" to prop("integer", "Which note to remove, starting at 1 (for remove)"),
    required = listOf("action"),
  )

  override suspend fun run(args: JSONObject): String {
    val notes = load()
    return when (args.optString("action")) {
      "add" -> {
        val text = args.optString("text").trim()
        if (text.isEmpty()) return "Error: nothing to add."
        save(notes + text)
        "Saved. There are now ${notes.size + 1} notes."
      }
      "list" -> if (notes.isEmpty()) "There are no notes." else
        notes.mapIndexed { i, n -> "${i + 1}. $n" }.joinToString("\n")
      "remove" -> {
        val index = args.optInt("position", 0) - 1
        if (index !in notes.indices) return "Error: there is no note number ${index + 1}."
        save(notes.filterIndexed { i, _ -> i != index })
        "Removed: ${notes[index]}"
      }
      "clear" -> {
        save(emptyList())
        "All notes deleted."
      }
      else -> "Error: unknown action."
    }
  }

  private fun load(): List<String> {
    val json = JSONArray(prefs.getString("notes", "[]"))
    return List(json.length()) { json.getString(it) }
  }

  private fun save(notes: List<String>) {
    prefs.edit().putString("notes", JSONArray(notes).toString()).apply()
  }
}

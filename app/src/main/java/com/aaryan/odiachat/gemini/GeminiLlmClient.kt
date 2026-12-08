package com.aaryan.odiachat.gemini

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.aaryan.odiachat.providers.LlmClient
import com.aaryan.odiachat.providers.LlmReply
import com.aaryan.odiachat.providers.Skill
import com.aaryan.odiachat.providers.SkillResult
import com.aaryan.odiachat.providers.UserTurn
import com.aaryan.odiachat.settings.SettingsRepository
import org.json.JSONArray
import org.json.JSONObject

/**
 * Chat with Gemini, sending the user's audio directly (no separate speech-to-text).
 *
 * Conversation history: Gemini stores each interaction on its side, so we only remember the
 * id of the last one and pass it as "previous_interaction_id". Resetting = forgetting the id.
 *
 * We ask for JSON output {"transcript", "reply"} so one call gives us both what the user
 * said (for the on-screen transcript) and the answer.
 *
 * Skills are sent as Gemini "function" tools; see the skill loop in [send].
 */
class GeminiLlmClient(private val settings: SettingsRepository) : LlmClient {
  private var lastInteractionId: String? = null

  override fun resetConversation() {
    lastInteractionId = null
  }

  override suspend fun send(
    turn: UserTurn,
    systemPrompt: String,
    skills: List<Skill>,
    onSkillCall: (name: String, args: JSONObject) -> Unit,
  ): LlmReply {
    var input = JSONArray()
    turn.text?.let { input.put(JSONObject().put("type", "text").put("text", it)) }
    turn.audioWav?.let {
      input.put(
        JSONObject()
          .put("type", "audio")
          .put("data", Base64.encodeToString(it, Base64.NO_WRAP))
          .put("mime_type", "audio/wav")
      )
    }
    turn.note?.let { input.put(JSONObject().put("type", "text").put("text", "($it)")) } // after the words
    val tools = toolsJson(skills)

    // Skill loop: if Gemini answers with "function_call" steps, run those skills and send the
    // results back as "function_result" items, until it gives its final answer.
    repeat(MAX_SKILL_ROUNDS + 1) { round ->
      val s = settings.settings.value
      // Last round: no more skills allowed, so Gemini has to answer with what it has.
      val lastRound = round == MAX_SKILL_ROUNDS
      val config = JSONObject().put("thinking_level", s.thinkingLevel)
      if (lastRound) config.put("tool_choice", "none")
      val body = JSONObject()
        .put("model", s.chatModel)
        .put("system_instruction", systemPrompt) // must be re-sent every request
        .put("response_format", RESPONSE_FORMAT)
        .put("generation_config", config)
        .put("input", input)
      if (tools.length() > 0) body.put("tools", tools) // also re-sent every request
      lastInteractionId?.let { body.put("previous_interaction_id", it) }

      val response = GeminiHttp.post(settings.apiKey(), body)
      lastInteractionId = response.optString("id").ifEmpty { null }

      val calls = GeminiHttp.steps(response, "function_call")
      if (calls.isEmpty()) return parseReply(response)
      if (lastRound) throw GeminiException("Gemini kept asking for skills; please ask again.")

      // Gemini may ask for several skills at once (e.g. two lights): run them in parallel.
      val results = coroutineScope {
        calls.map { call ->
          val name = call.optString("name")
          val args = call.optJSONObject("arguments") ?: JSONObject()
          onSkillCall(name, args)
          async { runSkill(skills.firstOrNull { it.name == name }, name, args) }
        }.awaitAll()
      }
      input = JSONArray()
      for ((call, result) in calls.zip(results)) {
        val name = call.optString("name")
        Log.i(TAG, "Round $round: skill $name ${call.optJSONObject("arguments")} -> ${result.text.take(120)}")
        val content = JSONArray().put(JSONObject().put("type", "text").put("text", result.text))
        result.imageJpeg?.let { jpeg -> // e.g. the camera: let Gemini look at the photo
          content.put(
            JSONObject()
              .put("type", "image")
              .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
              .put("mime_type", "image/jpeg")
          )
        }
        input.put(
          JSONObject()
            .put("type", "function_result")
            .put("name", name)
            .put("call_id", call.optString("id"))
            .put("result", content)
        )
      }
    }
    error("unreachable") // the last round always returns or throws above
  }

  /** Run a skill; errors become text for Gemini (it can then explain or try something else). */
  private suspend fun runSkill(skill: Skill?, name: String, args: JSONObject): SkillResult {
    if (skill == null) return SkillResult("Error: there is no skill called $name.")
    return try {
      skill.runForResult(args).let { if (it.text.isBlank()) SkillResult("Done.", it.imageJpeg) else it }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Skill $name failed: ${e.message}")
      SkillResult("Error: ${e.message}")
    }
  }

  /** Skills as Gemini "function" tools, plus Google Search if switched on in Settings. */
  private fun toolsJson(skills: List<Skill>): JSONArray {
    val tools = JSONArray()
    for (skill in skills) {
      tools.put(
        JSONObject()
          .put("type", "function")
          .put("name", skill.name)
          .put("description", skill.description)
          .put("parameters", skill.parameters)
      )
    }
    if (settings.settings.value.googleSearch) tools.put(JSONObject().put("type", "google_search"))
    return tools
  }

  private fun parseReply(response: JSONObject): LlmReply {
    val text = GeminiHttp.outputContent(response, "text").joinToString("") { it.optString("text") }
    if (text.isBlank()) throw GeminiException("Gemini returned an empty answer.")
    return try {
      val json = JSONObject(text)
      LlmReply(json.optString("transcript"), json.getString("reply"))
    } catch (e: Exception) {
      LlmReply("", text) // not JSON for some reason: just speak whatever came back
    }
  }

  private companion object {
    const val TAG = "GeminiLlmClient"
    const val MAX_SKILL_ROUNDS = 3 // each round is a full LLM round trip (~2 s)
    val RESPONSE_FORMAT: JSONObject = JSONObject(
      """
      {"type": "text", "mime_type": "application/json",
       "schema": {"type": "object",
         "properties": {
           "transcript": {"type": "string",
             "description": "Verbatim transcript of what the user just said, in its original script"},
           "reply": {"type": "string", "description": "Your spoken reply"}},
         "required": ["transcript", "reply"]}}
      """
    )
  }
}

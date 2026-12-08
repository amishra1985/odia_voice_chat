package com.aaryan.odiachat.sarvam

import android.util.Log
import com.aaryan.odiachat.providers.LlmClient
import com.aaryan.odiachat.providers.LlmReply
import com.aaryan.odiachat.providers.Skill
import com.aaryan.odiachat.providers.SkillResult
import com.aaryan.odiachat.providers.UserTurn
import com.aaryan.odiachat.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Chat with a Sarvam model (POST /v1/chat/completions, OpenAI-style "messages").
 *
 * Unlike Gemini, Sarvam's chat model takes text only, so it needs a speech-to-text step first
 * (AssistantEngine uses Sarvam STT whenever this client is chosen).
 *
 * Conversation history: kept here as the list of messages, re-sent with every request.
 * Skills are sent as OpenAI-style "function" tools, with the same loop as GeminiLlmClient.
 */
class SarvamLlmClient(private val settings: SettingsRepository) : LlmClient {
  private val history = mutableListOf<JSONObject>()

  override fun resetConversation() = history.clear()

  override suspend fun send(
    turn: UserTurn,
    systemPrompt: String,
    skills: List<Skill>,
    onSkillCall: (name: String, args: JSONObject) -> Unit,
  ): LlmReply = withContext(Dispatchers.IO) {
    val userText = turn.text ?: throw SarvamException("Sarvam chat needs text; turn on Sarvam speech recognition.")
    // Only keep the new messages if the whole turn succeeds, so a failure doesn't leave
    // half a turn (e.g. a tool call without its result) in the history.
    val content = turn.note?.let { "$userText\n\n($it)" } ?: userText // note goes after the words
    val newMessages = mutableListOf(JSONObject().put("role", "user").put("content", content))
    val tools = toolsJson(skills)

    for (round in 0..MAX_SKILL_ROUNDS) {
      val lastRound = round == MAX_SKILL_ROUNDS
      val messages = JSONArray().put(JSONObject().put("role", "system").put("content", systemPrompt))
      (history + newMessages).forEach { messages.put(it) }
      val body = JSONObject()
        .put("model", settings.settings.value.sarvamChatModel)
        .put("messages", messages)
        .put("max_tokens", 1024)
        .put("reasoning_effort", JSONObject.NULL) // no "thinking": much faster replies
      if (tools.length() > 0) {
        body.put("tools", tools)
        if (lastRound) body.put("tool_choice", "none") // last round: must answer now
      }

      val response = SarvamHttp.postJsonForJson(settings.sarvamApiKey(), "/v1/chat/completions", body)
      val message = response.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
        ?: throw SarvamException("Sarvam returned no answer.")
      val calls = message.optJSONArray("tool_calls")

      if (calls == null || calls.length() == 0) {
        val reply = message.optString("content").trim()
        if (reply.isEmpty()) throw SarvamException("Sarvam returned an empty answer.")
        newMessages += JSONObject().put("role", "assistant").put("content", reply)
        history += newMessages
        return@withContext LlmReply(userTranscript = userText, replyText = reply)
      }
      if (lastRound) throw SarvamException("Sarvam kept asking for skills; please ask again.")

      // Remember the assistant's tool request, then run each tool and add its result.
      newMessages += JSONObject().put("role", "assistant").put("content", "").put("tool_calls", calls)
      for (i in 0 until calls.length()) {
        val call = calls.getJSONObject(i)
        val fn = call.getJSONObject("function")
        val name = fn.optString("name")
        val args = runCatching { JSONObject(fn.optString("arguments", "{}")) }.getOrDefault(JSONObject())
        onSkillCall(name, args)
        val result = runSkill(skills.firstOrNull { it.name == name }, name, args)
        Log.i(TAG, "Skill $name $args -> ${result.text.take(120)}")
        var text = result.text
        if (result.imageJpeg != null) text += "\n(A photo was taken, but this model cannot see images.)"
        newMessages += JSONObject()
          .put("role", "tool")
          .put("tool_call_id", call.optString("id"))
          .put("content", text)
      }
    }
    error("unreachable") // the last round always returns or throws above
  }

  /** Run a skill; errors become text for the model (it can then explain or try something else). */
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

  private fun toolsJson(skills: List<Skill>): JSONArray {
    val tools = JSONArray()
    for (skill in skills) {
      tools.put(
        JSONObject().put("type", "function").put(
          "function",
          JSONObject()
            .put("name", skill.name)
            .put("description", skill.description)
            .put("parameters", skill.parameters),
        )
      )
    }
    return tools
  }

  private companion object {
    const val TAG = "SarvamLlmClient"
    const val MAX_SKILL_ROUNDS = 3 // each round is a full LLM round trip
  }
}

package com.aaryan.odiachat.gemini

import android.util.Base64
import com.aaryan.odiachat.providers.LlmClient
import com.aaryan.odiachat.providers.LlmReply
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
 */
class GeminiLlmClient(private val settings: SettingsRepository) : LlmClient {
  private var lastInteractionId: String? = null

  override fun resetConversation() {
    lastInteractionId = null
  }

  override suspend fun send(turn: UserTurn, systemPrompt: String): LlmReply {
    val input = JSONArray()
    turn.text?.let { input.put(JSONObject().put("type", "text").put("text", it)) }
    turn.audioWav?.let {
      input.put(
        JSONObject()
          .put("type", "audio")
          .put("data", Base64.encodeToString(it, Base64.NO_WRAP))
          .put("mime_type", "audio/wav")
      )
    }

    val s = settings.settings.value
    val body = JSONObject()
      .put("model", s.chatModel)
      .put("system_instruction", systemPrompt) // must be re-sent every turn
      .put("response_format", RESPONSE_FORMAT)
      .put("generation_config", JSONObject().put("thinking_level", s.thinkingLevel))
      .put("input", input)
    lastInteractionId?.let { body.put("previous_interaction_id", it) }

    val response = GeminiHttp.post(settings.apiKey(), body)
    lastInteractionId = response.optString("id").ifEmpty { null }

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

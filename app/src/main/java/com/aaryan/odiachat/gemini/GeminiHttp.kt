package com.aaryan.odiachat.gemini

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class GeminiException(message: String) : Exception(message)

/**
 * Minimal client for the Gemini Interactions API (POST /v1beta/interactions).
 * Uses plain HttpURLConnection + org.json (both built into Android) to keep things simple.
 * The API key goes in a header and is never logged.
 */
object GeminiHttp {
  private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
  private const val API_REVISION = "2026-05-20" // from the current Gemini docs examples

  /** Normal request: send JSON, get the whole JSON answer back. */
  suspend fun post(apiKey: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
    withRetry {
      val conn = open(apiKey, body)
      try {
        JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
      } finally {
        conn.disconnect()
      }
    }
  }

  /**
   * Streaming request (adds "stream": true). The answer arrives as Server-Sent Events:
   * lines like `data: {...json...}`. Each JSON event is emitted as it arrives.
   */
  fun postStream(apiKey: String, body: JSONObject): Flow<JSONObject> = flow {
    body.put("stream", true)
    val conn = withRetry { open(apiKey, body) }
    try {
      conn.inputStream.bufferedReader().useLines { lines ->
        for (line in lines) {
          currentCoroutineContext().ensureActive()
          if (!line.startsWith("data:")) continue
          val data = line.removePrefix("data:").trim()
          if (data == "[DONE]") break
          emit(JSONObject(data))
        }
      }
    } finally {
      conn.disconnect()
    }
  }.flowOn(Dispatchers.IO)

  /** Open the connection and send the body. Throws GeminiException for HTTP errors. */
  private fun open(apiKey: String, body: JSONObject): HttpURLConnection {
    if (apiKey.isBlank()) throw GeminiException("Set your Gemini API key in Settings.")
    val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
    conn.requestMethod = "POST"
    conn.connectTimeout = 15_000
    conn.readTimeout = 60_000
    conn.doOutput = true
    conn.setRequestProperty("Content-Type", "application/json")
    conn.setRequestProperty("x-goog-api-key", apiKey)
    conn.setRequestProperty("Api-Revision", API_REVISION)
    conn.outputStream.use { it.write(body.toString().toByteArray()) }

    val code = conn.responseCode
    if (code !in 200..299) {
      val text = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
      conn.disconnect()
      val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
        .getOrDefault(text.take(200))
      throw HttpError(code, "Gemini error $code: $msg")
    }
    return conn
  }

  private class HttpError(val code: Int, message: String) : Exception(message)

  /**
   * Gemini sometimes answers 503 "high demand" or 429 "rate limited" for a moment.
   * Retry those twice (after 0.5 s and 1.5 s); any other error fails straight away.
   */
  private suspend fun <T> withRetry(block: () -> T): T {
    val waits = listOf(500L, 1_500L)
    for (attempt in 0..waits.size) {
      try {
        return block()
      } catch (e: HttpError) {
        if ((e.code != 503 && e.code != 429) || attempt == waits.size) throw GeminiException(e.message!!)
        delay(waits[attempt])
      }
    }
    error("unreachable")
  }

  /** All top-level steps of [type], e.g. "function_call". */
  fun steps(response: JSONObject, type: String): List<JSONObject> {
    val steps = response.optJSONArray("steps") ?: JSONArray()
    return (0 until steps.length()).map { steps.getJSONObject(it) }.filter { it.optString("type") == type }
  }

  /** All content items of [type] inside the model's output steps (skips "thought" steps). */
  fun outputContent(response: JSONObject, type: String): List<JSONObject> {
    val result = mutableListOf<JSONObject>()
    val steps = response.optJSONArray("steps") ?: JSONArray()
    for (i in 0 until steps.length()) {
      val step = steps.getJSONObject(i)
      if (step.optString("type") != "model_output") continue
      val content = step.optJSONArray("content") ?: continue
      for (j in 0 until content.length()) {
        val item = content.getJSONObject(j)
        if (item.optString("type") == type) result += item
      }
    }
    return result
  }
}

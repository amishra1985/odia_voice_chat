package com.aaryan.odiachat.gemini

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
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

  suspend fun post(apiKey: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
    if (apiKey.isBlank()) throw GeminiException("Set your Gemini API key in Settings.")
    val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
    try {
      conn.requestMethod = "POST"
      conn.connectTimeout = 15_000
      conn.readTimeout = 90_000
      conn.doOutput = true
      conn.setRequestProperty("Content-Type", "application/json")
      conn.setRequestProperty("x-goog-api-key", apiKey)
      conn.setRequestProperty("Api-Revision", API_REVISION)
      conn.outputStream.use { it.write(body.toString().toByteArray()) }

      val code = conn.responseCode
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
      if (code !in 200..299) {
        val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
          .getOrDefault(text.take(200))
        throw GeminiException("Gemini error $code: $msg")
      }
      JSONObject(text)
    } finally {
      conn.disconnect()
    }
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

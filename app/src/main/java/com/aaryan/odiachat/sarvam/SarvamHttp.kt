package com.aaryan.odiachat.sarvam

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.delay
import org.json.JSONObject

class SarvamException(message: String) : Exception(message)

/**
 * Minimal Sarvam AI client (https://docs.sarvam.ai), using plain HttpURLConnection like
 * GeminiHttp. The key goes in the "api-subscription-key" header and is never logged.
 */
object SarvamHttp {
  const val BASE = "https://api.sarvam.ai"

  /** POST a JSON body; returns the open connection (read its inputStream, then disconnect). */
  suspend fun postJson(apiKey: String, path: String, body: JSONObject): HttpURLConnection =
    withRetry { open(apiKey, path, "application/json", body.toString().toByteArray()) }

  /** POST JSON and parse the JSON answer. */
  suspend fun postJsonForJson(apiKey: String, path: String, body: JSONObject): JSONObject {
    val conn = postJson(apiKey, path, body)
    try {
      return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
    } finally {
      conn.disconnect()
    }
  }

  /** POST a multipart form with text fields and one file (used for speech-to-text). */
  suspend fun postMultipart(
    apiKey: String, path: String, fields: Map<String, String>,
    fileField: String, fileName: String, fileType: String, file: ByteArray,
  ): JSONObject {
    val boundary = "----OdiaChat" + System.currentTimeMillis()
    val out = java.io.ByteArrayOutputStream()
    fun line(s: String) = out.write((s + "\r\n").toByteArray())
    for ((name, value) in fields) {
      line("--$boundary")
      line("Content-Disposition: form-data; name=\"$name\"")
      line("")
      line(value)
    }
    line("--$boundary")
    line("Content-Disposition: form-data; name=\"$fileField\"; filename=\"$fileName\"")
    line("Content-Type: $fileType")
    line("")
    out.write(file)
    line("")
    line("--$boundary--")

    val conn = withRetry {
      open(apiKey, path, "multipart/form-data; boundary=$boundary", out.toByteArray())
    }
    try {
      return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
    } finally {
      conn.disconnect()
    }
  }

  private fun open(apiKey: String, path: String, contentType: String, body: ByteArray): HttpURLConnection {
    if (apiKey.isBlank()) throw SarvamException("Set your Sarvam API key in Settings.")
    val conn = URL(BASE + path).openConnection() as HttpURLConnection
    conn.requestMethod = "POST"
    conn.connectTimeout = 15_000
    conn.readTimeout = 60_000
    conn.doOutput = true
    conn.setRequestProperty("Content-Type", contentType)
    conn.setRequestProperty("api-subscription-key", apiKey)
    conn.outputStream.use { it.write(body) }

    val code = conn.responseCode
    if (code !in 200..299) {
      val text = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
      conn.disconnect()
      val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
        .getOrDefault(text.take(200))
      throw HttpError(code, "Sarvam error $code: $msg")
    }
    return conn
  }

  private class HttpError(val code: Int, message: String) : Exception(message)

  /** Retry "busy" (429/503) twice; fail straight away on anything else. */
  private suspend fun <T> withRetry(block: () -> T): T {
    val waits = listOf(500L, 1_500L)
    for (attempt in 0..waits.size) {
      try {
        return block()
      } catch (e: HttpError) {
        if ((e.code != 503 && e.code != 429) || attempt == waits.size) throw SarvamException(e.message!!)
        delay(waits[attempt])
      }
    }
    error("unreachable")
  }

  /** Sarvam language code for the script a text is written in (used to pick the TTS language). */
  fun languageCodeFor(text: String): String {
    for (ch in text) {
      when (ch.code) {
        in 0x0B00..0x0B7F -> return "od-IN" // Odia
        in 0x0900..0x097F -> return "hi-IN" // Devanagari (Hindi, Marathi...)
        in 0x0980..0x09FF -> return "bn-IN" // Bengali
        in 0x0A00..0x0A7F -> return "pa-IN" // Gurmukhi
        in 0x0A80..0x0AFF -> return "gu-IN" // Gujarati
        in 0x0B80..0x0BFF -> return "ta-IN" // Tamil
        in 0x0C00..0x0C7F -> return "te-IN" // Telugu
        in 0x0C80..0x0CFF -> return "kn-IN" // Kannada
        in 0x0D00..0x0D7F -> return "ml-IN" // Malayalam
      }
    }
    return "en-IN"
  }
}

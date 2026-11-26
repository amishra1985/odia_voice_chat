package com.aaryan.odiachat

import android.util.Log
import com.aaryan.odiachat.settings.SettingsRepository
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Keeps another screen-timeout from kicking Aaryan off the screen.
 *
 * Some Home Assistant display apps turn the screen off after N "idle" minutes (and don't know
 * you're talking to Aaryan). If that app exposes its timeout as a Home Assistant `number`
 * entity, re-sending the SAME value restarts its countdown without changing anything else.
 * MainActivity calls [ping] every few minutes while Aaryan is on screen.
 *
 * It uses the Home Assistant URL and token of the MCP server whose URL ends in "/api/mcp".
 */
class HaKeepAwake(private val settings: SettingsRepository) {
  suspend fun ping() = withContext(Dispatchers.IO) {
    val entity = settings.settings.value.haKeepAwakeEntity.trim()
    if (!entity.startsWith("number.")) return@withContext // not configured
    val ha = settings.mcpServers.value.firstOrNull { it.url.trimEnd('/').endsWith("/api/mcp") }
    if (ha == null) {
      Log.w(TAG, "No Home Assistant MCP server configured")
      return@withContext
    }
    val base = ha.url.trimEnd('/').removeSuffix("/api/mcp")
    try {
      // 1) Read the current value, 2) set it to the same value (restarts the other app's timer).
      val state = JSONObject(http("GET", "$base/api/states/$entity", ha.token, null)).getString("state")
      // Send whole numbers as "5", not "5.0" (the other app may only accept integers).
      val number = state.toDouble()
      val value: Any = if (number % 1.0 == 0.0) number.toLong() else number
      val body = JSONObject().put("entity_id", entity).put("value", value)
      http("POST", "$base/api/services/number/set_value", ha.token, body.toString())
      Log.i(TAG, "Restarted $entity countdown ($state)")
    } catch (e: Exception) {
      Log.w(TAG, "Keep-awake failed: ${e.message}")
    }
  }

  private fun http(method: String, url: String, token: String, body: String?): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
      conn.requestMethod = method
      conn.connectTimeout = 5_000
      conn.readTimeout = 10_000
      conn.setRequestProperty("Authorization", "Bearer $token")
      if (body != null) {
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.outputStream.use { it.write(body.toByteArray()) }
      }
      if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
      return conn.inputStream.bufferedReader().use { it.readText() }
    } finally {
      conn.disconnect()
    }
  }

  private companion object {
    const val TAG = "HaKeepAwake"
  }
}

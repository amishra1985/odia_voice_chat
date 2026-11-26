package com.aaryan.odiachat.mcp

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One MCP server from Settings. [token] is optional; if set it's sent as "Authorization: Bearer <token>". */
data class McpServerConfig(val name: String, val url: String, val token: String = "")

/** A tool offered by an MCP server. [inputSchema] is a JSON Schema for its arguments. */
class McpTool(val name: String, val description: String, val inputSchema: JSONObject)

class McpException(message: String) : Exception(message)

/**
 * A minimal Model Context Protocol client using the "Streamable HTTP" transport (spec 2025-06-18):
 *   1. POST "initialize", then the "notifications/initialized" notification
 *   2. POST "tools/list" to learn the server's tools
 *   3. POST "tools/call" to run one
 * Every message is a JSON-RPC 2.0 POST. The server may answer with plain JSON or with a short
 * Server-Sent Events stream; both are handled. The app talks to the server directly, so local
 * servers on your Wi-Fi (like Home Assistant) work.
 */
class McpClient(val config: McpServerConfig) {
  private val mutex = Mutex()          // one request at a time per server
  private var sessionId: String? = null
  private var initialized = false
  private var nextId = 1

  suspend fun listTools(): List<McpTool> = mutex.withLock {
    val tools = mutableListOf<McpTool>()
    var cursor: String? = null
    do {
      val params = JSONObject().apply { cursor?.let { put("cursor", it) } }
      val result = request("tools/list", params)
      val list = result.optJSONArray("tools") ?: JSONArray()
      for (i in 0 until list.length()) {
        val t = list.getJSONObject(i)
        tools += McpTool(
          name = t.getString("name"),
          description = t.optString("description").ifBlank { t.optString("title") },
          inputSchema = t.optJSONObject("inputSchema") ?: JSONObject().put("type", "object"),
        )
      }
      cursor = result.optString("nextCursor").ifEmpty { null }
    } while (cursor != null)
    tools
  }

  /** Runs a tool and returns its text output (prefixed with "Error:" if the tool failed). */
  suspend fun callTool(name: String, args: JSONObject): String = mutex.withLock {
    val result = request("tools/call", JSONObject().put("name", name).put("arguments", args))
    val content = result.optJSONArray("content") ?: JSONArray()
    val text = (0 until content.length()).joinToString("\n") { i ->
      val item = content.getJSONObject(i)
      if (item.optString("type") == "text") item.optString("text") else "[${item.optString("type")} content]"
    }
    if (result.optBoolean("isError")) "Error: $text" else text
  }

  /** Send a request, (re)initializing the session first if needed. Returns the JSON-RPC "result". */
  private suspend fun request(method: String, params: JSONObject): JSONObject {
    if (!initialized) initialize()
    return try {
      send(method, params)!!
    } catch (e: SessionExpired) {
      initialize() // the server forgot our session: start a new one and retry once
      send(method, params)!!
    }
  }

  private suspend fun initialize() {
    sessionId = null
    initialized = false
    send(
      "initialize",
      JSONObject()
        .put("protocolVersion", PROTOCOL_VERSION)
        .put("capabilities", JSONObject())
        .put("clientInfo", JSONObject().put("name", "odia-voice-chat").put("version", "1.0")),
    )
    send("notifications/initialized", null, isNotification = true)
    initialized = true
  }

  private class SessionExpired : Exception()

  /** One HTTP POST of a JSON-RPC message. Returns the "result" (null for notifications). */
  private suspend fun send(
    method: String,
    params: JSONObject?,
    isNotification: Boolean = false,
  ): JSONObject? = withContext(Dispatchers.IO) {
    val id = nextId++
    val message = JSONObject().put("jsonrpc", "2.0").put("method", method)
    if (params != null) message.put("params", params)
    if (!isNotification) message.put("id", id)

    val conn = URL(config.url).openConnection() as HttpURLConnection
    try {
      conn.requestMethod = "POST"
      conn.connectTimeout = 5_000
      conn.readTimeout = 30_000
      conn.doOutput = true
      conn.setRequestProperty("Content-Type", "application/json")
      conn.setRequestProperty("Accept", "application/json, text/event-stream")
      if (method != "initialize") conn.setRequestProperty("MCP-Protocol-Version", PROTOCOL_VERSION)
      sessionId?.let { conn.setRequestProperty("Mcp-Session-Id", it) }
      if (config.token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer ${config.token}")
      conn.outputStream.use { it.write(message.toString().toByteArray()) }

      val code = conn.responseCode
      if (code == 404 && sessionId != null) throw SessionExpired()
      if (code == 401 || code == 403) throw McpException("${config.name}: not authorised (check the token)")
      if (code !in 200..299) throw McpException("${config.name}: HTTP $code")
      conn.getHeaderField("Mcp-Session-Id")?.let { sessionId = it }
      if (isNotification) return@withContext null // server answers 202 with no body

      val body = conn.inputStream.bufferedReader().use { it.readText() }
      val reply = if (conn.contentType?.startsWith("text/event-stream") == true) {
        // SSE: lines like "data: {json}". Pick the message that answers our request id.
        body.lineSequence()
          .filter { it.startsWith("data:") }
          .map { JSONObject(it.removePrefix("data:").trim()) }
          .firstOrNull { it.optInt("id", -1) == id }
          ?: throw McpException("${config.name}: no reply to $method")
      } else {
        JSONObject(body)
      }
      reply.optJSONObject("error")?.let { throw McpException("${config.name}: ${it.optString("message")}") }
      reply.optJSONObject("result") ?: JSONObject()
    } finally {
      conn.disconnect()
    }
  }

  private companion object {
    const val PROTOCOL_VERSION = "2025-06-18"
  }
}

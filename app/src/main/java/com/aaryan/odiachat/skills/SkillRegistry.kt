package com.aaryan.odiachat.skills

import android.content.Context
import android.util.Log
import com.aaryan.odiachat.mcp.McpClient
import com.aaryan.odiachat.mcp.McpServerConfig
import com.aaryan.odiachat.mcp.McpSkill
import com.aaryan.odiachat.providers.Skill
import com.aaryan.odiachat.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * All the skills Aaryan can use: the built-in ones below, plus every tool from the MCP servers
 * in Settings. To add your own skill: write a class implementing [Skill] and add it to [builtIns].
 */
class SkillRegistry(
  context: Context,
  private val settings: SettingsRepository,
  scope: CoroutineScope,
  onTimerDone: (label: String) -> Unit,
  onPhoto: (jpeg: ByteArray) -> Unit,
) {
  /** The camera skill, also used by the "Take test photo" button in Settings. */
  val camera = CameraSkill(context, settings, onPhoto)

  /** Also read by the engine, to tell the LLM the current volume with each question. */
  val volume = VolumeSkill(context)

  // No "current time" skill: the time is sent with every question instead (saves a round trip).
  private val builtIns: List<Skill> = listOf(
    TimerSkill(scope, onTimerDone),
    volume,
    OpenAppSkill(context),
    NotesSkill(context),
    camera,
  )

  // MCP tools are fetched once and cached. A server that fails is skipped for 2 minutes so
  // a switched-off server doesn't slow down every question.
  private val mcpCache = mutableMapOf<McpServerConfig, List<Skill>>()
  private val mcpFailedAt = mutableMapOf<McpServerConfig, Long>()
  private val lock = Mutex() // the caches are used from conversation turns and the Settings screen

  suspend fun skills(): List<Skill> = builtIns + lock.withLock { mcpSkills() }

  private suspend fun mcpSkills(): List<Skill> {
    val servers = settings.mcpServers.value
    mcpCache.keys.retainAll(servers.toSet()) // forget removed/edited servers
    return servers.flatMap { server ->
      mcpCache[server] ?: run {
        val failedAt = mcpFailedAt[server] ?: 0L
        if (System.currentTimeMillis() - failedAt < RETRY_AFTER_MS) return@run emptyList()
        try {
          load(server).also { mcpCache[server] = it }
        } catch (e: Exception) {
          Log.w(TAG, "MCP server ${server.name} unavailable: ${e.message}")
          mcpFailedAt[server] = System.currentTimeMillis()
          emptyList()
        }
      }
    }
  }

  private suspend fun load(server: McpServerConfig): List<Skill> {
    val client = McpClient(server)
    return client.listTools().map { McpSkill(client, it) }
  }

  /** For the Settings "Test" button: connect to each MCP server and report what it offers. */
  suspend fun testMcpServers(): String = lock.withLock {
    val servers = settings.mcpServers.value
    if (servers.isEmpty()) return@withLock "No MCP servers added."
    servers.map { server ->
      try {
        val skills = load(server)
        mcpCache[server] = skills
        mcpFailedAt.remove(server)
        "✓ ${server.name}: ${skills.size} tools (${skills.joinToString { it.name.substringAfter("__") }.take(300)})"
      } catch (e: Exception) {
        "✗ ${server.name}: ${e.message}"
      }
    }.joinToString("\n")
  }

  private companion object {
    const val TAG = "SkillRegistry"
    const val RETRY_AFTER_MS = 2 * 60_000L
  }
}

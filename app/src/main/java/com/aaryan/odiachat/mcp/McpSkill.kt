package com.aaryan.odiachat.mcp

import com.aaryan.odiachat.providers.Skill
import org.json.JSONObject

/**
 * Makes one MCP tool look like any other [Skill], so the LLM can call it.
 * The name is "<server>__<tool>" (e.g. "home_assistant__HassTurnOff"), cleaned up to the
 * characters function names may use, so tools from different servers can't clash.
 */
class McpSkill(private val client: McpClient, private val tool: McpTool) : Skill {
  override val name = cleanName("${client.config.name}__${tool.name}")
  override val description = tool.description.ifBlank { tool.name }
  override val parameters: JSONObject = tool.inputSchema

  override suspend fun run(args: JSONObject): String = client.callTool(tool.name, args)

  companion object {
    fun cleanName(raw: String) = raw.replace(Regex("[^A-Za-z0-9_]"), "_").take(64)
  }
}

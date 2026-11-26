package com.aaryan.odiachat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aaryan.odiachat.mcp.McpServerConfig
import com.aaryan.odiachat.mcp.McpSkill

/**
 * Settings section to add your own MCP servers. Their tools become skills Aaryan can use.
 * Servers are saved immediately (encrypted, since tokens are secrets). Tokens are never shown.
 */
@Composable
fun McpServersSection(
  servers: List<McpServerConfig>,
  testResult: String?,
  onAdd: (McpServerConfig) -> Unit,
  onRemove: (String) -> Unit,
  onTest: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text("MCP servers", style = MaterialTheme.typography.titleMedium)
    Text(
      "Tools from these servers become skills. The server must use Streamable HTTP and be " +
        "reachable from this device. Home Assistant: http://<your-ha>:8123/api/mcp with a " +
        "long-lived access token.",
      style = MaterialTheme.typography.bodySmall,
    )

    servers.forEach { server ->
      Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(server.name, style = MaterialTheme.typography.titleSmall)
            Text(server.url, style = MaterialTheme.typography.bodySmall)
            Text(if (server.token.isBlank()) "No token" else "Token saved ✓", style = MaterialTheme.typography.bodySmall)
          }
          TextButton(onClick = { onRemove(server.name) }) { Text("Remove") }
        }
      }
    }

    // --- Add a server ---
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    OutlinedTextField(name, { name = it }, label = { Text("Name, e.g. home_assistant") },
      singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(url, { url = it }, label = { Text("URL, e.g. http://192.168.0.10:8123/api/mcp") },
      singleLine = true, modifier = Modifier.fillMaxWidth(),
      isError = url.isNotBlank() && !isValidUrl(url.trim()),
      supportingText = if (url.isNotBlank() && !isValidUrl(url.trim())) {
        { Text("Not a valid URL (check the ':' before the port)") }
      } else null)
    OutlinedTextField(token, { token = it }, label = { Text("Bearer token (optional)") },
      singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(
        onClick = {
          onAdd(McpServerConfig(McpSkill.cleanName(name.trim()), url.trim(), token.trim()))
          name = ""; url = ""; token = ""
        },
        enabled = name.isNotBlank() && isValidUrl(url.trim()),
        modifier = Modifier.heightIn(min = 64.dp),
      ) { Text("Add server") }
      OutlinedButton(onClick = onTest, enabled = servers.isNotEmpty(), modifier = Modifier.heightIn(min = 64.dp)) {
        Text("Test servers")
      }
    }
    testResult?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
  }
}

/** http(s)://host[:port]/path with a real host and, if given, a numeric port. */
private fun isValidUrl(text: String): Boolean = try {
  val u = java.net.URI(text)
  (u.scheme == "http" || u.scheme == "https") && !u.host.isNullOrBlank()
} catch (e: Exception) {
  false
}

package com.aaryan.odiachat.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aaryan.odiachat.AssistantState
import com.aaryan.odiachat.ChatLine
import com.aaryan.odiachat.UiState

/**
 * Home screen. On narrow screens (phones) the status panel sits above the transcript;
 * on wide screens (tablets, unfolded foldables, Portal) they sit side by side.
 */
@Composable
fun HomeScreen(
  ui: UiState,
  wakeWord: String,
  followUp: Boolean,
  onFollowUpChange: (Boolean) -> Unit,
  onToggleListening: () -> Unit,
  onPushToTalk: () -> Unit,
  onStop: () -> Unit,
  onClear: () -> Unit,
) {
  BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp)) {
    val wide = maxWidth >= 600.dp
    if (wide) {
      Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        StatusPanel(ui, wakeWord, followUp, onFollowUpChange, onToggleListening, onPushToTalk, onStop, Modifier.weight(1f).fillMaxHeight())
        Transcript(ui.transcript, wakeWord, onClear, Modifier.weight(1.5f).fillMaxHeight())
      }
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        StatusPanel(ui, wakeWord, followUp, onFollowUpChange, onToggleListening, onPushToTalk, onStop, Modifier.fillMaxWidth())
        Transcript(ui.transcript, wakeWord, onClear, Modifier.weight(1f).fillMaxWidth())
      }
    }
  }
}

@Composable
private fun StatusPanel(
  ui: UiState,
  wakeWord: String,
  followUp: Boolean,
  onFollowUpChange: (Boolean) -> Unit,
  onToggleListening: () -> Unit,
  onPushToTalk: () -> Unit,
  onStop: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(modifier) {
    Column(
      Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(ui.state.label, style = MaterialTheme.typography.headlineMedium)
      Text("Audio level", style = MaterialTheme.typography.labelMedium)
      LinearProgressIndicator(progress = { ui.audioLevel }, modifier = Modifier.fillMaxWidth())
      if (ui.state == AssistantState.LISTENING) {
        Text("Wake word score: ${"%.2f".format(ui.wakeScore)}", style = MaterialTheme.typography.labelMedium)
      }
      ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
      Button(onClick = onToggleListening, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
        Text(if (ui.listeningEnabled) "Stop listening" else "Start listening for \"$wakeWord\"")
      }
      OutlinedButton(onClick = onPushToTalk, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
        Text("Push to talk")
      }
      OutlinedButton(
        onClick = onStop,
        enabled = ui.state != AssistantState.IDLE,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
      ) {
        Text("Stop")
      }
      // On: after each reply Aaryan listens again without the wake word.
      // Off: one question, one answer, then back to waiting for the wake word.
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("Continuous chat", style = MaterialTheme.typography.titleMedium)
          Text(
            if (followUp) "Keeps listening after each reply" else "Say \"$wakeWord\" for every question",
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Switch(followUp, onFollowUpChange)
      }
    }
  }
}

@Composable
private fun Transcript(lines: List<ChatLine>, wakeWord: String, onClear: () -> Unit, modifier: Modifier = Modifier) {
  Column(modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text("Conversation", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
      TextButton(onClick = onClear, enabled = lines.isNotEmpty()) { Text("Clear") }
    }
    if (lines.isEmpty()) {
      Text("Say \"$wakeWord\" (after Start listening) or press Push to talk.")
      return@Column
    }
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) { listState.animateScrollToItem(lines.lastIndex) } // follow newest
    LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
      items(lines) { line ->
        if (line.imageJpeg != null) {
          PhotoThumbnail(line.imageJpeg)
          return@items
        }
        if (line.isSkill) {
          // A skill call, e.g. "🔧 timer {"action":"start","seconds":300}": small and dim.
          Text(
            line.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
          )
          return@items
        }
        Card(
          colors = if (line.fromUser) CardDefaults.cardColors()
          else CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
          Text(
            (if (line.fromUser) "You: " else "Aaryan: ") + line.text,
            Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyLarge,
          )
        }
      }
    }
  }
}

@Preview(widthDp = 400, heightDp = 800)
@Preview(widthDp = 900, heightDp = 600)
@Composable
private fun HomePreview() {
  HomeScreen(
    UiState(
      state = AssistantState.LISTENING,
      audioLevel = 0.4f,
      transcript = listOf(ChatLine(true, "ଆଜି ପାଣିପାଗ କେମିତି?"), ChatLine(false, "ଆଜି ଖରା ଅଛି।")),
    ),
    wakeWord = "Hey Aaryan", followUp = true, onFollowUpChange = {},
    onToggleListening = {}, onPushToTalk = {}, onStop = {}, onClear = {},
  )
}

/** A photo taken by the camera skill, shown small in the conversation. */
@Composable
fun PhotoThumbnail(jpeg: ByteArray) {
  val bitmap = remember(jpeg) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap() }
  if (bitmap != null) {
    Image(
      bitmap = bitmap,
      contentDescription = "Photo Aaryan took",
      modifier = Modifier.padding(horizontal = 12.dp).height(160.dp),
    )
  }
}

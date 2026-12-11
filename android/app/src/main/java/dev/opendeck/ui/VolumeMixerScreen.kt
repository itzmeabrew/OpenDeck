package dev.opendeck.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.opendeck.MixerRow
import dev.opendeck.MixerState
import dev.opendeck.R

@Composable
fun VolumeMixerScreen(state: MixerState, connected: Boolean, onBack: () -> Unit,
                      onRefresh: () -> Unit, onSet: (MixerRow, Int) -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(Color(0xFF0D141D)).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ToolbarButton("Back", R.drawable.ic_back, onBack)
            Text("App mixer", color = Color.White, modifier = Modifier.weight(1f).padding(start = 16.dp))
            ToolbarButton("Refresh", R.drawable.ic_refresh, onRefresh,
                enabled = connected && state.supported && !state.loading)
        }
        val status = when {
            !connected -> "Disconnected. Reconnecting…"
            !state.supported -> "Update the Windows agent to use the mixer."
            state.error != null -> state.error
            state.loading -> "Loading…"
            state.rows.isEmpty() -> "No app audio sessions. Play audio and refresh."
            else -> null
        }
        if (status != null) Text(status, color = Color.White, modifier = Modifier.padding(12.dp))
        LazyColumn {
            items(state.rows, key = { it.id }) { row ->
                var value by remember(row.id, row.min, row.max, state.snapshot) {
                    mutableFloatStateOf((row.min + row.max) / 2f)
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(row.name, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(if (row.min != row.max) "Mixed" else "${value.toInt()}%", color = Color.White)
                    }
                    Slider(value = value, onValueChange = { value = it },
                        onValueChangeFinished = { onSet(row, value.toInt()) },
                        valueRange = 0f..100f, enabled = connected && !state.loading,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${row.name} volume" })
                }
            }
        }
    }
}

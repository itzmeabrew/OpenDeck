package dev.opendeck.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.opendeck.DeckButton
import dev.opendeck.DeckState
import dev.opendeck.Profile
import dev.opendeck.R
import dev.opendeck.defaultProfiles
import dev.opendeck.parseProfiles
import dev.opendeck.ui.theme.OpenDeckTheme

@Composable
fun DeckScreen(state: DeckState, profiles: List<Profile>, selectedIndex: Int, onSelectProfile: (Int) -> Unit,
               onExecuteButton: (DeckButton) -> Unit, onOpenMetrics: () -> Unit, onOpenSettings: () -> Unit,
               onSetMaster: (Int) -> Unit = {}, onOpenMixer: () -> Unit = {}, modifier: Modifier = Modifier) {
    val visualToggles = remember { mutableStateMapOf<String, Boolean>() }
    Column(modifier = modifier.fillMaxSize().background(Color(0xFF0D141D)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(
                painter = painterResource(R.drawable.ic_connection),
                contentDescription = state.status,
                tint = if (state.connected) Color(0xFF8DE3C1) else Color(0xFFFFC889),
                modifier = Modifier.size(24.dp).semantics { liveRegion = LiveRegionMode.Polite }
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))

            ToolbarButton("Mixer", R.drawable.ic_mixer, onOpenMixer, modifier = Modifier.padding(end = 4.dp))
            ToolbarButton("Metrics", R.drawable.ic_metrics, onOpenMetrics, modifier = Modifier.padding(end = 4.dp))
            ToolbarButton("Settings", R.drawable.ic_settings, onOpenSettings)
        }

        if (!state.connected) Text(
            text = state.status, color = Color(0xFFFFC889), fontSize = 13.sp, modifier = Modifier
                .padding(start = 8.dp, bottom = 4.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                })

        var master by remember(state.masterPercent, state.connected) { mutableStateOf((state.masterPercent ?: 0).toFloat()) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Master", color = Color.White)
            Slider(value = master, onValueChange = { master = it }, onValueChangeFinished = { onSetMaster(master.toInt()) },
                enabled = state.connected && state.masterPercent != null && !state.masterPending,
                valueRange = 0f..100f, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            Text(if (state.masterPercent == null) "—" else "${master.toInt()}%", color = Color.White)
        }
        state.masterError?.let { Text(it, color = Color(0xFFFFC889)) }
        val profile = profiles.getOrNull(selectedIndex)
        if (profile != null) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val columns = minOf(
                    profile.columns.coerceAtLeast(1), (this.maxWidth.value / 100f).toInt().coerceAtLeast(1)
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns), modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 4.dp)
                ) {
                    itemsIndexed(
                        profile.buttons, key = { index, _ -> "${selectedIndex}_$index" }) { _, button ->
                        val pending = button.actionId in state.pending
                        val actionState = state.states[button.actionId]
                        val detail = when {
                            pending -> "Sending…"
                            state.results[button.actionId] != null -> state.results[button.actionId].orEmpty()
                            !state.connected -> "Disconnected"
                            state.connected && actionState == null -> "Unavailable"
                            actionState != "ready" -> actionState.orEmpty()
                            else -> ""
                        }
                        val enabled = state.connected && actionState == "ready" && !pending

                        DeckTileButton(
                            button = button, enabled = enabled, active = visualToggles[button.actionId] == true, detail = detail, onClick = {
                                visualToggles[button.actionId] = visualToggles[button.actionId] != true
                                onExecuteButton(button)
                            })
                    }
                }
            }
        }
    }
}

@Composable
fun ToolbarButton(label: String, icon: Int, onClick: () -> Unit, modifier: Modifier = Modifier,
                  enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(4.dp),
        contentPadding = PaddingValues(horizontal = 10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF25384A),
            contentColor = Color.White,
            disabledContainerColor = Color(0xFF26313C),
            disabledContentColor = Color(0xFFD0D9E2)
        )
    ) {
        Icon(painter = painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        Text(label, maxLines = 1, fontWeight = FontWeight.Normal)
    }
}

@Composable
fun ProfileDropdown(profiles: List<Profile>, selectedIndex: Int,
                    onSelectProfile: (Int) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val currentProfileName = profiles.getOrNull(selectedIndex)?.name.orEmpty()

    Box(modifier = modifier) {
        Button(
            onClick = { expanded = true }, shape = RoundedCornerShape(4.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent, contentColor = Color.White
            ), modifier = Modifier.height(48.dp)
        ) {
            Text(
                text = currentProfileName.ifEmpty { "Profile" }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Normal
            )
            Icon(
                imageVector = Icons.Default.ArrowDropDown, contentDescription = "Select profile", modifier = Modifier.padding(start = 2.dp)
            )
        }
        DropdownMenu(
            expanded = expanded, onDismissRequest = { expanded = false }) {
            profiles.forEachIndexed { index, profile ->
                DropdownMenuItem(text = { Text(profile.name) }, onClick = {
                    expanded = false
                    onSelectProfile(index)
                })
            }
        }
    }
}

private val viewActionIds = setOf("view-1", "view-2", "view-3", "view-4", "view-5", "view-9", "view-0")

@Composable
fun DeckTileButton(button: DeckButton, enabled: Boolean, active: Boolean, detail: String,
                   onClick: () -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val text = remember(button, detail) {
        listOf(button.icon, button.label, detail).filter { it.isNotBlank() }.joinToString("\n")
    }

    Button(
        onClick = {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onClick()
        }, enabled = enabled, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(
            containerColor = if (active) Color(0xFF176149) else Color(0xFF25384A), contentColor = Color.White, disabledContainerColor = Color(0xFF26313C), disabledContentColor = Color(0xFFD0D9E2)
        ), modifier = modifier
            .fillMaxWidth()
            .padding(4.dp)
            .aspectRatio(1f)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                stateDescription = if (active) "Visual indicator on" else "Visual indicator off"
            }) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (button.icon.isBlank() && button.actionId in viewActionIds) {
                val icon = when (button.actionId) {
                    "view-5" -> R.drawable.ic_mcdu
                    "view-9", "view-0" -> R.drawable.ic_overhead
                    else -> R.drawable.ic_viewfinder
                }
                Icon(
                    painter = painterResource(icon), contentDescription = null, modifier = Modifier
                        .padding(bottom = 4.dp)
                        .size(24.dp)
                )
            }
            Text(text = text, textAlign = TextAlign.Center)
            Text(
                text = if (active) "ON" else "OFF", fontSize = 11.sp, fontWeight = FontWeight.Bold
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DeckScreenPreview() {
    val profiles = parseProfiles(defaultProfiles)
    OpenDeckTheme {
        DeckScreen(
            state = DeckState(
            status = "Connected", connected = true, states = profiles.first().buttons.associate { it.actionId to "ready" }), profiles = profiles, selectedIndex = 0, onSelectProfile = {}, onExecuteButton = {}, onOpenMetrics = {}, onOpenSettings = {})
    }
}

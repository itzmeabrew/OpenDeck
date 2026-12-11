package dev.opendeck.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.opendeck.Pairing
import dev.opendeck.ui.theme.OpenDeckTheme

@Composable
fun DeckSettingsContent(
    initialPairing: Pairing,
    initialProfileJson: String,
    onSave: (Pairing, String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var url by remember { mutableStateOf(initialPairing.url) }
    var pin by remember { mutableStateOf(initialPairing.pin) }
    var token by remember { mutableStateOf(initialPairing.token) }
    var config by remember { mutableStateOf(initialProfileJson) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("URL") },
            placeholder = { Text("wss://PC:8765/opendeck/v1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = pin,
            onValueChange = { pin = it },
            label = { Text("Certificate SHA-256 (hex)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("Pairing token") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )

        val currentErrorMessage = errorMessage
        OutlinedTextField(
            value = config,
            onValueChange = { newValue ->
                config = newValue
                errorMessage = null
            },
            label = { Text("Profiles JSON") },
            isError = currentErrorMessage != null,
            supportingText = if (currentErrorMessage != null) {
                { Text(currentErrorMessage, color = MaterialTheme.colorScheme.error) }
            } else {
                null
            },
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onCancel) {
                Text("Cancel")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    try {
                        onSave(
                            Pairing(url.trim(), pin.trim(), token.trim()),
                            config
                        )
                    } catch (e: Exception) {
                        errorMessage = e.message ?: "Invalid deck settings"
                    }
                }
            ) {
                Text("Save")
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DeckSettingsPreview() {
    OpenDeckTheme {
        DeckSettingsContent(
            initialPairing = Pairing("wss://localhost:8765/opendeck/v1", "123456", "token123"),
            initialProfileJson = "{}",
            onSave = { _, _ -> },
            onCancel = {}
        )
    }
}

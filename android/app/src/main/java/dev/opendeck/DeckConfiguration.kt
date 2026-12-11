package dev.opendeck

import okhttp3.Request
import org.json.JSONArray

// Action IDs refer to shortcuts configured on the Windows agent.
data class DeckButton(val actionId: String, val label: String, val icon: String)
data class Profile(val name: String, val columns: Int, val buttons: List<DeckButton>)

data class Pairing(val url: String, val pin: String, val token: String) {
    // The token authenticates the WebSocket upgrade after TLS validates the agent.
    fun request(): Request {
        require(url.startsWith("wss://")) { "Use a wss:// URL" }
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        require(
            request.url.encodedPath == "/opendeck/v1" && request.url.query == null && request.url.fragment == null && request.url.username.isEmpty() && request.url.password.isEmpty()
        ) { "Use /opendeck/v1 without credentials or query parameters" }
        require(pin.matches(HEX_64) && token.matches(HEX_64)) {
            "Enter a 64-character hex fingerprint and token"
        }
        return request
    }
}

private val HEX_64 = Regex("[a-fA-F0-9]{64}")
val actionIdPattern = Regex("[a-zA-Z0-9_-]{1,64}")

// Edit the default profile's columns, button order, labels, and action IDs here.
// Each action ID must also exist in the desktop agent's shortcut allowlist.
val defaultProfiles = """
[
  {
    "name": "Views",
    "columns": 4,
    "buttons": [
      {"action_id": "cut", "label": "Cut"},
      {"action_id": "copy", "label": "Copy"},
      {"action_id": "paste", "label": "Paste"},
      {"action_id": "terminal", "label": "Terminal"},
      {"action_id": "view-1", "label": "PAX 1"},
      {"action_id": "view-2", "label": "PAX 2"},
      {"action_id": "view-3", "label": "PAX 3"},
      {"action_id": "view-4", "label": "PAX 4"},
      {"action_id": "view-5", "label": "MCDU 5"},
      {"action_id": "view-9", "label": "FAP 9"},
      {"action_id": "view-0", "label": "OHP 0"},
      {"action_id": "task-manager", "label": "Task Manager"}
    ]
  }
]
""".trimIndent()

fun parseProfiles(text: String): List<Profile> {
    // Validate the complete profile before replacing the saved configuration.
    val profiles = JSONArray(text)
    require(profiles.length() in 1..20) { "Configure 1–20 profiles" }
    return List(profiles.length()) { profileIndex ->
        val profile = profiles.getJSONObject(profileIndex)
        val columns = profile.getInt("columns")
        val name = profile.getString("name")
        val buttons = profile.getJSONArray("buttons")
        require(name.isNotBlank() && columns in 1..8 && buttons.length() in 1..100) {
            "Each profile needs a name, 1–8 columns and 1–100 buttons"
        }
        Profile(name, columns, List(buttons.length()) { buttonIndex ->
            val button = buttons.getJSONObject(buttonIndex)
            val id = button.getString("action_id")
            val label = button.getString("label")
            require(id.matches(actionIdPattern) && label.isNotBlank()) { "Invalid button ID or label" }
            DeckButton(id, label, button.optString("icon"))
        })
    }
}


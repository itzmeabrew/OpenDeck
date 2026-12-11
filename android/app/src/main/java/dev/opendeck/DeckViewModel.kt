package dev.opendeck

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import java.util.UUID
import javax.net.ssl.SSLException
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

// The activity observes this state to render connection and button availability.
data class DeckState(
    val status: String = "Open Settings to pair",
    val connected: Boolean = false,
    val states: Map<String, String> = emptyMap(),
    val pending: Set<String> = emptySet(),
    val results: Map<String, String> = emptyMap(),
    val masterSupported: Boolean = false,
    val masterPercent: Int? = null,
    val masterOutput: String? = null,
    val masterPending: Boolean = false,
    val masterError: String? = null
)

data class MixerRow(val id: Int, val name: String, val min: Int, val max: Int)
data class MixerState(
    val supported: Boolean = false,
    val loading: Boolean = false,
    val snapshot: Long = 0,
    val rows: List<MixerRow> = emptyList(),
    val error: String? = null
)

data class MetricsSample(
    val receivedAt: Long,
    val cpu: Double?, val temperature: Double?, val memoryUsed: Long, val memoryTotal: Long,
    val gpu: Double?, val gpuTemperature: Double?, val gpuFan: Double?,
    val networkRx: Double?, val networkTx: Double?, val diskRead: Double?, val diskWrite: Double?
)

class DeckViewModel(application: Application) : AndroidViewModel(application) {
    // Preferences keep pairing and profiles across app restarts.
    private val preferences = application.getSharedPreferences("deck", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private var client: OkHttpClient? = null
    private var socket: WebSocket? = null
    private var retryDelay = 1_000L
    private val requests = mutableMapOf<String, String>()
    private val requestTimeouts = mutableMapOf<String, Runnable>()
    private val reconnect = Runnable { connect() }

    private fun scheduleTimeout(id: String, action: () -> Unit) {
        val timeout = Runnable {
            requestTimeouts.remove(id)
            action()
        }
        requestTimeouts[id] = timeout
        handler.postDelayed(timeout, 5_000L)
    }

    private fun cancelTimeout(id: String?) {
        if (id != null) requestTimeouts.remove(id)?.let(handler::removeCallbacks)
    }

    private fun cancelRequestTimeouts() {
        requestTimeouts.values.forEach(handler::removeCallbacks)
        requestTimeouts.clear()
    }

    val state = MutableLiveData(DeckState())
    val metrics = MutableLiveData("Waiting for metrics…")
    val metricsSample = MutableLiveData<MetricsSample?>(null)
    private var metricsRequest: String? = null
    private var masterRequest: String? = null
    val mixer = MutableLiveData(MixerState())
    private var mixerRequest: String? = null
    private val mixerRows = mutableListOf<MixerRow>()
    private var mixerOpen = false
    private var mixerNotice: String? = null

    fun openMixer(open: Boolean) {
        mixerOpen = open
        if (open) refreshMixer()
    }

    fun refreshMixer() {
        val connection = socket ?: return
        val current = mixer.value ?: return
        if (state.value?.connected != true || !current.supported) return
        cancelTimeout(mixerRequest)
        val id = UUID.randomUUID().toString()
        mixerRequest = id
        mixerRows.clear()
        mixer.value = current.copy(loading = true, error = null)
        val request = JSONObject().put("v", 1).put("type", "volume_mixer_get").put("id", id)
        if (!connection.send(request.toString())) {
            connection.cancel()
            disconnected(connection, true)
            return
        }
        scheduleTimeout(id) {
            if (socket === connection && mixerRequest == id) {
                mixerRequest = null
                mixer.value = mixer.value?.copy(loading = false, error = "Mixer request timed out")
            }
        }
    }

    fun setMixer(row: MixerRow, percent: Int) {
        val connection = socket ?: return
        val current = mixer.value ?: return
        if (!current.supported || current.loading || state.value?.connected != true) return
        val id = UUID.randomUUID().toString()
        mixerRequest = id
        mixer.value = current.copy(loading = true, error = null)
        val request = JSONObject().put("v", 1).put("type", "volume_mixer_set").put("id", id)
            .put("snapshot_id", current.snapshot).put("row_id", row.id).put("percent", percent.coerceIn(0, 100))
        if (!connection.send(request.toString())) {
            connection.cancel()
            disconnected(connection, true)
            return
        }
        scheduleTimeout(id) {
            if (socket === connection && mixerRequest == id) {
                mixerRequest = null
                refreshMixer()
            }
        }
    }

    fun requestMaster(percent: Int? = null) {
        val current = state.value ?: return
        val connection = socket ?: return
        if (!current.connected || !current.masterSupported || current.masterPending) return
        val id = UUID.randomUUID().toString()
        val message = JSONObject().put("v", 1).put("id", id)
        if (percent == null) {
            message.put("type", "volume_master_get")
        } else {
            val output = current.masterOutput ?: return
            message.put("type", "volume_master_set").put("output_id", output).put("percent", percent)
        }
        masterRequest = id
        state.value = current.copy(masterPending = true, masterError = null)
        if (!connection.send(message.toString())) {
            connection.cancel()
            disconnected(connection, true)
            return
        }
        scheduleTimeout(id) {
            if (masterRequest == id && socket === connection) {
                masterRequest = null
                state.value = state.value?.copy(masterPending = false, masterPercent = null, masterError = "Volume request timed out")
                requestMaster()
            }
        }
    }
    var pairing = Pairing(
        preferences.getString("url", "").orEmpty(),
        preferences.getString("pin", "").orEmpty(),
        preferences.getString("token", "").orEmpty()
    )
        private set
    var profileJson = preferences.getString("profiles", defaultProfiles).orEmpty().ifEmpty { defaultProfiles }
        .let { saved ->
            val oldDefault = listOf(Profile("Keyboard", 3, listOf(DeckButton("insert-a", "Insert A", "⌨"))))
            val numberedDefault = listOf(Profile("Views", 4, listOf(1, 2, 3, 4, 5, 9, 0).map {
                DeckButton("view-$it", "View $it", "")
            }))
            val previousDefault = parseProfiles(defaultProfiles).map { profile ->
                profile.copy(buttons = profile.buttons.filterNot { it.actionId in setOf("cut", "copy", "paste", "terminal", "task-manager") })
            }
            val previousWithClipboard = parseProfiles(defaultProfiles).map { profile ->
                profile.copy(buttons = profile.buttons.filterNot { it.actionId in setOf("terminal", "task-manager") })
            }
            val previousWithTerminal = parseProfiles(defaultProfiles).map { profile ->
                profile.copy(buttons = profile.buttons.filterNot { it.actionId == "task-manager" })
            }
            if (parseProfiles(saved) in listOf(oldDefault, numberedDefault, previousDefault, previousWithClipboard, previousWithTerminal)) defaultProfiles else saved
        }
        private set
    var profiles = parseProfiles(profileJson)
        private set
    var selected = preferences.getInt("selected", 0).coerceIn(profiles.indices)
        private set

    init {
        if (pairing.url.isNotEmpty()) {
            client = pinnedClient(pairing.pin)
            connect()
        }
    }

    fun save(newPairing: Pairing, json: String) {
        // Validate both inputs before saving either one.
        newPairing.request()
        val newProfiles = parseProfiles(json)
        val changed = newPairing != pairing
        pairing = newPairing
        profileJson = json
        profiles = newProfiles
        val allowedIds = profiles.flatMap { it.buttons }.map { it.actionId }.toSet()
        state.value = state.value?.copy(results = state.value?.results.orEmpty().filterKeys { it in allowedIds })
        selected = selected.coerceIn(profiles.indices)
        preferences.edit()
            .putString("url", pairing.url)
            .putString("pin", pairing.pin)
            .putString("token", pairing.token)
            .putString("profiles", json)
            .putInt("selected", selected)
            .apply()
        if (changed || socket == null) {
            stopConnection()
            retryDelay = 1_000L
            client = pinnedClient(pairing.pin)
            connect()
        }
    }

    fun select(index: Int) {
        selected = index.coerceIn(profiles.indices)
        preferences.edit().putInt("selected", selected).apply()
    }

    fun execute(button: DeckButton) {
        val connection = socket ?: return
        val current = state.value ?: return
        if (!current.connected || button.actionId in requests.values ||
            current.states[button.actionId] != "ready"
        ) return

        // The agent receives only an action ID, and echoes the request ID in its acknowledgement.
        val id = UUID.randomUUID().toString()
        val request = JSONObject().put("v", 1).put("type", "execute")
            .put("id", id).put("action_id", button.actionId)
        if (!connection.send(request.toString())) {
            connection.cancel()
            disconnected(connection, true)
            return
        }
        requests[id] = button.actionId
        state.value = current.copy(pending = requests.values.toSet(), results = current.results - button.actionId)
        // A timeout cannot tell us whether the shortcut ran, so the request is never replayed.
        scheduleTimeout(id) {
            if (requests.remove(id) != null) {
                state.value = state.value?.copy(
                    results = state.value?.results.orEmpty() + (button.actionId to "Execution unknown"),
                    pending = requests.values.toSet()
                )
            }
        }
    }

    fun requestMetrics() {
        val connection = socket
        if (connection == null || state.value?.connected != true) {
            metrics.value = "Disconnected"
            return
        }
        if (metricsRequest != null) return
        // Track the latest request so a delayed response cannot overwrite newer metrics.
        val id = UUID.randomUUID().toString()
        metricsRequest = id
        val message = JSONObject().put("v", 1).put("type", "metrics").put("id", id)
        if (!connection.send(message.toString())) {
            connection.cancel()
            disconnected(connection, true)
            return
        }
        scheduleTimeout(id) {
            if (socket === connection && metricsRequest == id) {
                metricsRequest = null
                metricsSample.value = null
                metrics.value = "Metrics request timed out"
            }
        }
    }

    fun stopMetrics() {
        cancelTimeout(metricsRequest)
        metricsRequest = null
        metrics.value = "Waiting for metrics…"
        metricsSample.value = null
    }

    private fun connect() {
        val transport = client ?: return
        state.value = (state.value ?: DeckState()).copy(status = "Connecting…", connected = false, states = emptyMap())
        // OkHttp callbacks arrive off the main thread; update observable state on the main thread.
        val request = pairing.request().newBuilder()
            .header("X-OpenDeck-Heartbeat", "10")
            .build()
        socket = transport.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                handler.post {
                    // Ignore callbacks from a connection replaced by updated settings.
                    if (socket === webSocket) {
                        retryDelay = 1_000L
                        state.value = (state.value ?: DeckState()).copy(status = "Connected", connected = true)
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handler.post {
                    if (socket === webSocket) receive(text)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                handler.post { disconnected(webSocket, true) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val status = when {
                    response?.code == 401 -> "Pairing token rejected"
                    response?.code == 404 -> "Agent protocol path rejected"
                    t is SSLException -> "TLS verification failed. Check address and certificate."
                    else -> null
                }
                handler.post { disconnected(webSocket, true, status) }
            }
        })
    }

    private fun receive(text: String) {
        // Route acknowledgements, action readiness and metrics by protocol message type.
        val message = runCatching { JSONObject(text) }.getOrNull() ?: return
        val current = state.value ?: return
        if (message.optInt("v") != 1 || !current.connected) return
        when (message.optString("type")) {
            "capabilities" -> {
                if (message.optBoolean("audio_mixer_v1")) {
                    mixer.value = MixerState(supported = true)
                    if (mixerOpen) refreshMixer()
                }
                if (message.optBoolean("master_volume_v1")) {
                    state.value = current.copy(masterSupported = true)
                    requestMaster()
                }
            }
            "volume_mixer_row" -> {
                if (message.optString("id") != mixerRequest) return
                mixerRows.add(MixerRow(message.optInt("row_id"), message.optString("name"),
                    message.optInt("min"), message.optInt("max")))
            }
            "volume_mixer_end" -> {
                if (message.optString("id") != mixerRequest) return
                cancelTimeout(mixerRequest)
                mixerRequest = null
                mixer.value = if (message.has("error")) MixerState(supported = true, error = "Mixer unavailable")
                    else MixerState(supported = true, snapshot = message.optLong("snapshot_id"), rows = mixerRows.toList(), error = mixerNotice)
                mixerNotice = null
            }
            "volume_mixer_ack" -> {
                if (message.optString("id") != mixerRequest) return
                cancelTimeout(mixerRequest)
                mixerRequest = null
                if (message.has("error")) mixerNotice = "Volume change failed. Showing refreshed levels."
                refreshMixer()
            }
            "volume_master" -> {
                if (message.optString("id") != masterRequest) return
                cancelTimeout(masterRequest)
                masterRequest = null
                if (message.has("error")) {
                    state.value = current.copy(masterPending = false, masterPercent = null, masterError = "Volume unavailable")
                } else {
                    state.value = current.copy(masterPending = false, masterPercent = message.optInt("percent").coerceIn(0, 100),
                        masterOutput = message.optString("output_id"), masterError = null)
                }
            }
            "ack" -> {
                val id = message.optString("id")
                val actionId = requests.remove(id) ?: return
                cancelTimeout(id)
                val status = if (message.optBoolean("ok")) null else when (message.optString("error")) {
                    "unknown_action" -> "Action is missing from the agent allowlist"
                    "unsupported_version" -> "Agent rejected the protocol version"
                    else -> "Windows shortcut failed"
                }
                val results = if (status == null) current.results - actionId else current.results + (actionId to status)
                state.value = current.copy(results = results, pending = requests.values.toSet())
            }
            "state" -> {
                val id = message.optString("action_id")
                val value = message.optString("state")
                if (id.matches(actionIdPattern) && value.length in 1..40) {
                    state.value = current.copy(states = current.states + (id to value))
                }
            }
            "metrics" -> {
                if (message.optString("id") != metricsRequest) return
                cancelTimeout(metricsRequest)
                metricsRequest = null
                if (message.has("error")) {
                    metricsSample.value = null
                    metrics.value = "Metrics unavailable"
                } else {
                    fun reading(key: String): Double? = message.optDouble(key, Double.NaN).takeIf { it.isFinite() && it >= 0 }
                    metricsSample.value = MetricsSample(
                        android.os.SystemClock.elapsedRealtime(),
                        reading("cpu_percent"), reading("cpu_temperature_c"),
                        message.optLong("memory_used_bytes"), message.optLong("memory_total_bytes"),
                        reading("gpu_percent"), reading("gpu_temperature_c"), reading("gpu_fan_percent"),
                        reading("network_rx_bytes_per_second"), reading("network_tx_bytes_per_second"),
                        reading("disk_read_bytes_per_second"), reading("disk_write_bytes_per_second")
                    )
                    val cpu = if (message.isNull("cpu_percent")) "Sampling…" else
                        String.format(java.util.Locale.getDefault(), "%.1f%%", message.optDouble("cpu_percent"))
                    val temperature = message.optDouble("cpu_temperature_c", Double.NaN)
                    val cpuDisplay = if (temperature.isFinite())
                        String.format(java.util.Locale.getDefault(), "%s · Sensor %.1f°C", cpu, temperature)
                    else cpu
                    val used = message.optLong("memory_used_bytes")
                    val total = message.optLong("memory_total_bytes")
                    metrics.value = String.format(java.util.Locale.getDefault(),
                        "CPU %s\nRAM %.1f / %.1f GiB\n%s\n%s\n%s", cpuDisplay,
                        used / 1073741824.0, total / 1073741824.0,
                        if (message.isNull("network_rx_bytes_per_second") || message.isNull("network_tx_bytes_per_second"))
                            "Network Measuring…" else String.format(java.util.Locale.getDefault(), "Network ↓ %.1f  ↑ %.1f KiB/s",
                                message.optDouble("network_rx_bytes_per_second") / 1024.0, message.optDouble("network_tx_bytes_per_second") / 1024.0),
                        if (message.isNull("disk_read_bytes_per_second") || message.isNull("disk_write_bytes_per_second"))
                            "Disk Measuring…" else String.format(java.util.Locale.getDefault(), "Disk Read %.1f  Write %.1f KiB/s",
                                message.optDouble("disk_read_bytes_per_second") / 1024.0, message.optDouble("disk_write_bytes_per_second") / 1024.0),
                        listOf(
                            if (message.isNull("gpu_percent")) null else "Load ${message.optInt("gpu_percent")}%",
                            if (message.isNull("gpu_temperature_c")) null else "${message.optInt("gpu_temperature_c")}°C",
                            if (message.isNull("gpu_fan_percent")) null else "Fan target ${message.optInt("gpu_fan_percent")}%"
                        ).filterNotNull().joinToString(" · ").ifEmpty { "Unavailable" })
                }
            }
        }
    }

    private fun disconnected(connection: WebSocket, retry: Boolean, reason: String? = null) {
        if (socket !== connection) return
        cancelRequestTimeouts()
        socket = null
        val status = reason ?: "Disconnected. Reconnecting…"
        val results = state.value?.results.orEmpty() + requests.values.associateWith { "Execution unknown" }
        requests.clear()
        metricsRequest = null
        masterRequest = null
        mixerRequest = null
        mixerNotice = null
        mixer.value = MixerState()
        metrics.value = "Disconnected"
        metricsSample.value = null
        state.value = DeckState(status, results = results)
        // Retry transient failures with exponential backoff, capped at 30 seconds.
        if (retry) {
            handler.postDelayed(reconnect, retryDelay)
            retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
        }
    }

    private fun stopConnection() {
        // Cancel scheduled work and release the old client when pairing changes or the model ends.
        handler.removeCallbacksAndMessages(null)
        requestTimeouts.clear()
        val old = socket
        socket = null
        old?.cancel()
        state.value = state.value?.copy(
            pending = emptySet(),
            results = requests.values.associateWith { "Execution unknown" }
        )
        requests.clear()
        metricsRequest = null
        masterRequest = null
        mixerRequest = null
        mixerNotice = null
        mixer.value = MixerState()
        client?.connectionPool?.evictAll()
        client?.dispatcher?.executorService?.shutdown()
        client = null
    }

    override fun onCleared() {
        stopConnection()
    }
}





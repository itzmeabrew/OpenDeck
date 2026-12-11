package dev.opendeck

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModelProvider
import dev.opendeck.ui.MetricsScreen
import dev.opendeck.ui.DeckScreen
import dev.opendeck.ui.DeckSettingsContent
import dev.opendeck.ui.VolumeMixerScreen
import dev.opendeck.ui.theme.OpenDeckTheme

class DeckActivity : ComponentActivity() {
    private lateinit var model: DeckViewModel
    private val metricsHandler = Handler(Looper.getMainLooper())
    private var metricsOpen by mutableStateOf(false)
    private var wasConnected = false

    private var profilesState by mutableStateOf<List<Profile>>(emptyList())
    private var selectedIndexState by mutableIntStateOf(0)
    private var settingsOpen by mutableStateOf(false)
    private var mixerOpen by mutableStateOf(false)

    private val refreshMetrics: Runnable = Runnable {
        model.requestMetrics()
        metricsHandler.postDelayed(refreshMetrics, 3_000L)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[DeckViewModel::class.java]
        metricsOpen = savedInstanceState?.getBoolean("metricsOpen") ?: false
        model.state.observe(this) { state ->
            if (metricsOpen && state.connected && !wasConnected) {
                metricsHandler.removeCallbacks(refreshMetrics)
                refreshMetrics.run()
            }
            wasConnected = state.connected
        }
        profilesState = model.profiles
        selectedIndexState = model.selected

        setContent {
            OpenDeckTheme {
                val state by model.state.observeAsState(DeckState())
                val mixer by model.mixer.observeAsState(MixerState())
                val metrics by model.metrics.observeAsState("Waiting for metrics…")
                val metricsSample by model.metricsSample.observeAsState()
                if (metricsOpen) {
                    MetricsScreen(metrics, metricsSample, state.connected) {
                        metricsHandler.removeCallbacks(refreshMetrics)
                        model.stopMetrics()
                        metricsOpen = false
                    }
                } else if (mixerOpen) {
                    VolumeMixerScreen(
                        state = mixer,
                        connected = state.connected,
                        onBack = { mixerOpen = false; model.openMixer(false) },
                        onRefresh = { model.refreshMixer() },
                        onSet = { row, percent -> model.setMixer(row, percent) }
                    )
                } else {
                    DeckScreen(
                        state = state,
                        profiles = profilesState,
                        selectedIndex = selectedIndexState,
                        onSelectProfile = { index ->
                            model.select(index)
                            selectedIndexState = model.selected
                        },
                        onExecuteButton = { button -> model.execute(button) },
                        onSetMaster = { percent -> model.requestMaster(percent) },
                        onOpenMixer = { mixerOpen = true; model.openMixer(true) },
                        onOpenMetrics = { metricsOpen = true; refreshMetrics.run() },
                        onOpenSettings = { settingsOpen = true }
                    )
                }
                if (settingsOpen) {
                    Dialog(onDismissRequest = { settingsOpen = false }) {
                        androidx.compose.material3.Surface {
                            DeckSettingsContent(
                                initialPairing = model.pairing,
                                initialProfileJson = model.profileJson,
                                onSave = { pairing, json ->
                                    model.save(pairing, json)
                                    profilesState = model.profiles
                                    selectedIndexState = model.selected
                                    settingsOpen = false
                                },
                                onCancel = { settingsOpen = false }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        metricsHandler.removeCallbacks(refreshMetrics)
        model.stopMetrics()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("metricsOpen", metricsOpen)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        if (metricsOpen) {
            metricsHandler.removeCallbacks(refreshMetrics)
            refreshMetrics.run()
        }
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN
        }
    }
}

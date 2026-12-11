package dev.opendeck

import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModelProvider
import dev.opendeck.ui.DeckScreen
import dev.opendeck.ui.DeckSettingsContent
import dev.opendeck.ui.VolumeMixerScreen
import dev.opendeck.ui.theme.OpenDeckTheme

class DeckActivity : ComponentActivity() {
    private lateinit var model: DeckViewModel
    private val metricsHandler = Handler(Looper.getMainLooper())
    private var metricsDialog: AlertDialog? = null

    private var profilesState by mutableStateOf<List<Profile>>(emptyList())
    private var selectedIndexState by mutableIntStateOf(0)
    private var settingsOpen by mutableStateOf(false)
    private var mixerOpen by mutableStateOf(false)

    // Request metrics only while the dialog is open.
    private val refreshMetrics = object : Runnable {
        override fun run() {
            model.requestMetrics()
            metricsHandler.postDelayed(this, 3_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[DeckViewModel::class.java]
        refreshProfilesState()

        setContent {
            OpenDeckTheme {
                val state by model.state.observeAsState(DeckState())
                val mixer by model.mixer.observeAsState(MixerState())
                if (mixerOpen) {
                    VolumeMixerScreen(state = mixer, connected = state.connected,
                        onBack = { mixerOpen = false; model.openMixer(false) },
                        onRefresh = model::refreshMixer, onSet = model::setMixer)
                } else DeckScreen(
                    state = state,
                    profiles = profilesState,
                    selectedIndex = selectedIndexState,
                    onSelectProfile = { index ->
                        model.select(index)
                        selectedIndexState = model.selected
                    },
                    onExecuteButton = model::execute,
                    onSetMaster = { model.requestMaster(it) },
                    onOpenMixer = { mixerOpen = true; model.openMixer(true) },
                    onOpenMetrics = { showMetrics() },
                    onOpenSettings = { settingsOpen = true }
                )
                if (settingsOpen) {
                    Dialog(onDismissRequest = { settingsOpen = false }) {
                        androidx.compose.material3.Surface {
                            DeckSettingsContent(
                                initialPairing = model.pairing,
                                initialProfileJson = model.profileJson,
                                onSave = { pairing, json ->
                                    model.save(pairing, json)
                                    refreshProfilesState()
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

    private fun refreshProfilesState() {
        profilesState = model.profiles
        selectedIndexState = model.selected
    }

    private fun showMetrics() {
        val text = TextView(this).apply {
            setPadding(32, 24, 32, 24)
            textSize = 22f
        }
        val observer = androidx.lifecycle.Observer<String> { text.text = it }
        val dialog = AlertDialog.Builder(this).setTitle("System metrics")
            .setView(text).setPositiveButton("Close", null).create()
        metricsDialog = dialog
        model.metrics.observe(this, observer)
        dialog.setOnDismissListener {
            metricsHandler.removeCallbacks(refreshMetrics)
            model.metrics.removeObserver(observer)
            model.stopMetrics()
            metricsDialog = null
        }
        dialog.show()
        refreshMetrics.run()
    }

    override fun onStop() {
        metricsDialog?.dismiss()
        super.onStop()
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

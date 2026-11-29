package it.remake.station

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.remake.station.ui.BiometricGate
import it.remake.station.ui.StationApp
import it.remake.station.ui.StationTheme
import it.remake.station.ui.StationViewModel

class MainActivity : FragmentActivity() {

    private val viewModel: StationViewModel by viewModels()

    private companion object {
        // In fase di test il gate biometrico resta spento; si riattiva prima della consegna.
        const val BIOMETRIC_ENABLED = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            StationTheme(state.settings.theme) {
                if (BIOMETRIC_ENABLED) {
                    BiometricGate(this) { StationApp(viewModel) }
                } else {
                    StationApp(viewModel)
                }
            }
        }
    }
}







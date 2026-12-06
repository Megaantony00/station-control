package it.remake.station

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.remake.station.data.AppLocale
import it.remake.station.ui.AppStrings
import it.remake.station.ui.BiometricGate
import it.remake.station.ui.LocalStrings
import it.remake.station.ui.StationApp
import it.remake.station.ui.StationTheme
import it.remake.station.ui.StationViewModel

class MainActivity : FragmentActivity() {

    private val viewModel: StationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            AppLocale.mode = state.settings.language
            CompositionLocalProvider(
                LocalStrings provides AppStrings(state.settings.language),
            ) {
                StationTheme(state.settings.theme) {
                    // Il blocco è una preferenza dell'app: vale sia in debug sia in release
                    // e si può disattivare dalle Impostazioni (vedi BUGFIXES BIO-01).
                    // StationApp resta sempre nello stesso punto dell'albero: così
                    // disattivando il blocco non si perde la scheda aperta.
                    BiometricGate(
                        activity = this,
                        enabled = state.settings.biometricEnabled,
                    ) {
                        StationApp(viewModel)
                    }
                }
            }
        }
    }
}

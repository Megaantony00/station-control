package it.remake.station.ui

import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import it.remake.station.data.AppLocale

/**
 * Blocco con impronta: schermata di sblocco + prompt biometrico.
 *
 * [enabled] è una preferenza dell'app. Il contenuto resta sempre nello stesso
 * punto dell'albero e viene coperto da uno strato opaco quando serve: così
 * disattivando il blocco non si perde la scheda aperta (BUGFIXES BIO-01).
 */
@Composable
fun BiometricGate(
    activity: FragmentActivity,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var unlocked by remember { mutableStateOf(false) }
    var promptShown by remember { mutableStateOf(false) }

    val available = remember {
        val status = BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        android.util.Log.d("StationBio", "canAuthenticate = $status")
        status == BiometricManager.BIOMETRIC_SUCCESS
    }

    val locked = enabled && available && !unlocked

    LaunchedEffect(enabled) {
        if (!enabled) {
            unlocked = false
            promptShown = false
        }
    }

    fun prompt() {
        val executor = ContextCompat.getMainExecutor(context)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlocked = true
            }
        }
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Station Control")
            .setSubtitle(AppLocale.t("Sblocca con l'impronta", "Unlock with fingerprint"))
            .setNegativeButtonText(AppLocale.t("Annulla", "Cancel"))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
    }

    LaunchedEffect(locked) {
        if (locked && !promptShown) {
            promptShown = true
            prompt()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (locked) Modifier.clearAndSetSemantics { } else Modifier),
        ) {
            content()
        }

        if (locked) {
            BackHandler { activity.finish() }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                    .padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Station Control",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    tr("Serve l'impronta per aprire l'app.", "Fingerprint required to open the app."),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { prompt() },
                    modifier = Modifier.size(width = 220.dp, height = 48.dp),
                ) {
                    Text(tr("Sblocca", "Unlock"))
                }
            }
        }
    }
}

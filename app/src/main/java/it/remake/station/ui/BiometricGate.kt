package it.remake.station.ui

import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Blocco con impronta: schermata di sblocco + prompt biometrico. */
@Composable
fun BiometricGate(activity: FragmentActivity, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var unlocked by remember { mutableStateOf(false) }
    var promptShown by remember { mutableStateOf(false) }

    val available = remember {
        val status = BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        android.util.Log.d("StationBio", "canAuthenticate = $status")
        status == BiometricManager.BIOMETRIC_SUCCESS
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
            .setSubtitle("Sblocca con l'impronta")
            .setNegativeButtonText("Annulla")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
    }

    if (!available) {
        // Nessuna impronta registrata: l'app resta accessibile.
        content()
        return
    }

    LaunchedEffect(Unit) {
        if (!unlocked && !promptShown) {
            promptShown = true
            prompt()
        }
    }

    if (unlocked) {
        content()
        return
    }

    BackHandler { activity.finish() }

    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Station Control", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Serve l'impronta per aprire l'app.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { prompt() }, modifier = Modifier.size(width = 220.dp, height = 48.dp)) {
            Text("Sblocca")
        }
    }
}


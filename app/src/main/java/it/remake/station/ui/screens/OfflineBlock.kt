package it.remake.station.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import it.remake.station.ui.SectionCard
import it.remake.station.ui.VpnLauncher

/**
 * Schermata unica per quando la Station non risponde: niente dati vecchi a schermo,
 * solo il motivo e i due pulsanti utili.
 */
@Composable
fun OfflineBlock(
    error: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    showRemoteHint: Boolean = false,
) {
    val context = LocalContext.current
    val vpnPackage = remember { VpnLauncher.installedPackage(context) }

    Column(modifier.fillMaxWidth()) {
        SectionCard(
            "Station non raggiungibile",
            "Controlla di essere collegato al Wi-Fi di casa, oppure attiva la VPN se sei fuori casa.",
        ) {
            if (!error.isNullOrBlank()) {
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vpnPackage != null) {
                    Button(
                        onClick = { VpnLauncher.open(context) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Apri VPN") }
                }
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.weight(1f),
                ) { Text("Riprova") }
            }
            if (showRemoteHint) {
                Text(
                    "Sei fuori casa? Attiva Tailscale e metti in Impostazioni → URL da fuori casa " +
                        "l'indirizzo della Station, per esempio http://192.168.1.1",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                "Se hai appena riavviato la Station, aspetta un minuto.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


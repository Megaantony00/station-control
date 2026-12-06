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
import it.remake.station.ui.tr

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
            tr("Station non raggiungibile", "Station unreachable"),
            tr(
                "Controlla di essere collegato al Wi-Fi di casa, oppure attiva la VPN se sei fuori casa.",
                "Check that you are connected to the home Wi-Fi, or turn on the VPN if you are away.",
            ),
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
                    ) { Text(tr("Apri VPN", "Open VPN")) }
                }
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.weight(1f),
                ) { Text(tr("Riprova", "Retry")) }
            }
            if (showRemoteHint) {
                Text(
                    tr(
                        "Sei fuori casa? Attiva Tailscale e metti in Impostazioni → URL da fuori casa " +
                            "l'indirizzo della Station, per esempio http://192.168.1.1",
                        "Are you away? Turn on Tailscale and set the Station address in Settings → " +
                            "Remote URL, for example http://192.168.1.1",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                tr(
                    "Se hai appena riavviato la Station, aspetta un minuto.",
                    "If you just restarted the Station, wait a minute.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


package it.remake.station.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.remake.station.data.WifiAdvancedSettings
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState

// ------------------------------------------------------------------ WPS

@Composable
fun WpsCard(state: UiState, viewModel: StationViewModel) {
    val wps = state.wps
    var enabled by remember(wps) { mutableStateOf(wps?.enabled ?: false) }
    var appliedTo by remember(wps) { mutableStateOf(wps?.appliedTo ?: "main") }

    SectionCard(
        "WPS",
        when {
            wps == null -> "Lettura in corso"
            wps.superWifiActive -> "Non disponibile con Super Wi-Fi"
            wps.enabled -> "Attivo"
            else -> "Disattivato"
        },
    ) {
        if (wps == null) {
            Text(
                "Lettura in corso.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (!wps.supported) {
                Text(
                    "WPS non è supportato con la protezione Wi-Fi attuale.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (wps.superWifiActive) {
                Text(
                    "Super Wi-Fi è attivo e gestisce la configurazione: WPS non è modificabile da qui.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (wps.wifiDisabled) {
                Text(
                    "Il Wi-Fi è disattivato: le modifiche avranno effetto quando lo riaccendi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AdvToggle(
                label = "Connessione semplificata (WPS)",
                checked = enabled,
                enabled = wps.supported && !wps.superWifiActive,
                onChange = { enabled = it },
            )
            if (enabled) {
                ChoiceField(
                    label = "WPS applicato a",
                    value = appliedTo,
                    options = listOf("main" to "Wi-Fi principale", "guest" to "Wi-Fi ospiti"),
                    onSelect = { appliedTo = it },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = { viewModel.setWps(enabled, appliedTo) },
                    enabled = !state.wpsLoading && wps.supported && !wps.superWifiActive,
                ) {
                    Text(if (state.wpsLoading) "Salvataggio..." else "Salva")
                }
                OutlinedButton(
                    onClick = {
                        if (state.wpsPairing) viewModel.stopWpsPair() else viewModel.startWpsPair()
                    },
                    enabled = wps.enabled && wps.supported && !wps.superWifiActive,
                ) {
                    Text(if (state.wpsPairing) "Annulla" else "Pair")
                }
            }
            if (state.wpsPairing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    "Premi il pulsante WPS sul dispositivo da collegare. Hai circa 2 minuti.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "WPS è comodo ma meno sicuro: tienilo spento quando non ti serve.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ------------------------------------------------------------------ canale e banda

@Composable
fun WifiChannelCard(state: UiState, viewModel: StationViewModel) {
    val advanced = state.wifiAdvanced
    var channel24 by remember(advanced) { mutableStateOf(advanced?.channel24 ?: "auto") }
    var bandwidth24 by remember(advanced) { mutableStateOf(advanced?.bandwidth24 ?: "20MHz_40MHz") }
    var channel5 by remember(advanced) { mutableStateOf(advanced?.channel5 ?: "auto") }
    var bandwidth5 by remember(advanced) { mutableStateOf(advanced?.bandwidth5 ?: "20MHz_40MHz_80MHz_auto") }
    var confirmBand by remember { mutableStateOf<String?>(null) }

    SectionCard("Wi-Fi avanzato", "Canale e banda") {
        if (advanced == null) {
            Text(
                "Lettura in corso.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val current24 = advanced.currentChannel24.ifBlank {
                state.network?.wifi24?.channel.orEmpty()
            }
            val current5 = advanced.currentChannel5.ifBlank {
                state.network?.wifi5?.channel.orEmpty()
            }
            Text(
                "2.4 GHz attuale: canale ${current24.ifBlank { "-" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "5 GHz attuale: canale ${current5.ifBlank { "-" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "2.4 GHz",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
            )
            ChoiceField(
                "Canale",
                channel24,
                channelOptions(WifiAdvancedSettings.CHANNELS_24, channel24),
                { channel24 = it },
            )
            ChoiceField(
                "Banda",
                bandwidth24,
                listOf("20MHz" to "20 MHz", "20MHz_40MHz" to "20/40 MHz"),
                { bandwidth24 = it },
            )
            Text(
                "5 GHz",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
            )
            ChoiceField(
                "Canale",
                channel5,
                channelOptions(WifiAdvancedSettings.CHANNELS_5, channel5),
                { channel5 = it },
            )
            ChoiceField(
                "Banda",
                bandwidth5,
                listOf(
                    "20MHz" to "20 MHz",
                    "20MHz_40MHz_auto" to "20/40 MHz",
                    "20MHz_40MHz_80MHz_auto" to "20/40/80 MHz",
                ),
                { bandwidth5 = it },
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = { confirmBand = "24" },
                    modifier = Modifier.weight(1f),
                    enabled = !state.wifiAdvancedLoading,
                ) {
                    Text("Applica 2.4")
                }
                Button(
                    onClick = { confirmBand = "5" },
                    modifier = Modifier.weight(1f),
                    enabled = !state.wifiAdvancedLoading,
                ) {
                    Text("Applica 5")
                }
            }
            Text(
                "Ogni pulsante cambia solo la banda indicata: l'altra resta com'è. La potenza di trasmissione non è regolabile da questo firmware. Chi è collegato alla banda modificata si disconnette per qualche secondo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    confirmBand?.let { band ->
        val is5 = band == "5"
        AlertDialog(
            onDismissRequest = { confirmBand = null },
            title = {
                Text(if (is5) "Cambiare canale/banda 5 GHz?" else "Cambiare canale/banda 2.4 GHz?")
            },
            text = {
                Text(
                    if (is5) {
                        "I dispositivi collegati a 5 GHz si disconnettono per qualche secondo. " +
                            "La banda 2.4 GHz non viene toccata."
                    } else {
                        "I dispositivi collegati a 2.4 GHz si disconnettono per qualche secondo. " +
                            "La banda 5 GHz non viene toccata."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmBand = null
                        if (is5) {
                            viewModel.saveWifiChannel5(channel5, bandwidth5)
                        } else {
                            viewModel.saveWifiChannel24(channel24, bandwidth24)
                        }
                    },
                ) { Text("Applica") }
            },
            dismissButton = {
                TextButton(onClick = { confirmBand = null }) { Text("Annulla") }
            },
        )
    }
}

private fun channelOptions(channels: List<String>, current: String): List<Pair<String, String>> {
    val all = (channels + current).distinct()
    return all.map { value ->
        value to if (value == "auto") "Automatico" else "Canale $value"
    }
}


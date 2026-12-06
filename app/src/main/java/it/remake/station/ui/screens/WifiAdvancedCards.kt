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
import it.remake.station.data.AppLocale
import it.remake.station.data.WifiAdvancedSettings
import it.remake.station.ui.ExpandableSectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState
import it.remake.station.ui.tr

// ------------------------------------------------------------------ WPS

@Composable
fun WpsCard(state: UiState, viewModel: StationViewModel) {
    val wps = state.wps
    var enabled by remember(wps) { mutableStateOf(wps?.enabled ?: false) }
    var appliedTo by remember(wps) { mutableStateOf(wps?.appliedTo ?: "main") }

    ExpandableSectionCard(
        "WPS",
        when {
            wps == null -> tr("Lettura in corso", "Loading")
            wps.superWifiActive -> tr("Non disponibile con Super Wi-Fi", "Unavailable with Super Wi-Fi")
            wps.enabled -> tr("Attivo", "On")
            else -> tr("Disattivato", "Off")
        },
    ) {
        if (wps == null) {
            Text(
                tr("Lettura in corso.", "Loading."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (!wps.supported) {
                Text(
                    tr(
                        "WPS non è supportato con la protezione Wi-Fi attuale.",
                        "WPS is not supported with the current Wi-Fi security.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (wps.superWifiActive) {
                Text(
                    tr(
                        "Super Wi-Fi è attivo e gestisce la configurazione: WPS non è modificabile da qui.",
                        "Super Wi-Fi is active and manages the configuration: WPS cannot be changed here.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (wps.wifiDisabled) {
                Text(
                    tr(
                        "Il Wi-Fi è disattivato: le modifiche avranno effetto quando lo riaccendi.",
                        "Wi-Fi is off: changes will apply when you turn it back on.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AdvToggle(
                label = tr("Connessione semplificata (WPS)", "Simple connection (WPS)"),
                checked = enabled,
                enabled = wps.supported && !wps.superWifiActive,
                onChange = { enabled = it },
            )
            if (enabled) {
                ChoiceField(
                    label = tr("WPS applicato a", "WPS applied to"),
                    value = appliedTo,
                    options = listOf(
                        "main" to tr("Wi-Fi principale", "Main Wi-Fi"),
                        "guest" to tr("Wi-Fi ospiti", "Guest Wi-Fi"),
                    ),
                    onSelect = { appliedTo = it },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = { viewModel.setWps(enabled, appliedTo) },
                    enabled = !state.wpsLoading && wps.supported && !wps.superWifiActive,
                ) {
                    Text(
                        if (state.wpsLoading) {
                            tr("Salvataggio...", "Saving...")
                        } else {
                            tr("Salva", "Save")
                        },
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (state.wpsPairing) viewModel.stopWpsPair() else viewModel.startWpsPair()
                    },
                    enabled = wps.enabled && wps.supported && !wps.superWifiActive,
                ) {
                    Text(if (state.wpsPairing) tr("Annulla", "Cancel") else "Pair")
                }
            }
            if (state.wpsPairing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    tr(
                        "Premi il pulsante WPS sul dispositivo da collegare. Hai circa 2 minuti.",
                        "Press the WPS button on the device to connect. You have about 2 minutes.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                tr(
                    "WPS è comodo ma meno sicuro: tienilo spento quando non ti serve.",
                    "WPS is convenient but less secure: keep it off when not needed.",
                ),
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

    ExpandableSectionCard(
        tr("Wi-Fi avanzato", "Advanced Wi-Fi"),
        tr("Canale e banda", "Channel and width"),
    ) {
        if (advanced == null) {
            Text(
                tr("Lettura in corso.", "Loading."),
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
                tr(
                    "2.4 GHz attuale: canale ${current24.ifBlank { "-" }}",
                    "2.4 GHz current: channel ${current24.ifBlank { "-" }}",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                tr(
                    "5 GHz attuale: canale ${current5.ifBlank { "-" }}",
                    "5 GHz current: channel ${current5.ifBlank { "-" }}",
                ),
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
                tr("Canale", "Channel"),
                channel24,
                channelOptions(WifiAdvancedSettings.CHANNELS_24, channel24),
                { channel24 = it },
            )
            ChoiceField(
                tr("Banda", "Bandwidth"),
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
                tr("Canale", "Channel"),
                channel5,
                channelOptions(WifiAdvancedSettings.CHANNELS_5, channel5),
                { channel5 = it },
            )
            ChoiceField(
                tr("Banda", "Bandwidth"),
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
                    Text(tr("Applica 2.4", "Apply 2.4"))
                }
                Button(
                    onClick = { confirmBand = "5" },
                    modifier = Modifier.weight(1f),
                    enabled = !state.wifiAdvancedLoading,
                ) {
                    Text(tr("Applica 5", "Apply 5"))
                }
            }
            Text(
                tr(
                    "Ogni pulsante cambia solo la banda indicata: l'altra resta com'è. La potenza di trasmissione non è regolabile da questo firmware. Chi è collegato alla banda modificata si disconnette per qualche secondo.",
                    "Each button changes only the selected band: the other one stays as it is. Transmit power cannot be changed by this firmware. Clients on the changed band disconnect for a few seconds.",
                ),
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
                Text(
                    if (is5) {
                        tr("Cambiare canale/banda 5 GHz?", "Change 5 GHz channel/bandwidth?")
                    } else {
                        tr("Cambiare canale/banda 2.4 GHz?", "Change 2.4 GHz channel/bandwidth?")
                    },
                )
            },
            text = {
                Text(
                    if (is5) {
                        tr(
                            "I dispositivi collegati a 5 GHz si disconnettono per qualche secondo. " +
                                "La banda 2.4 GHz non viene toccata.",
                            "Devices on 5 GHz disconnect for a few seconds. " +
                                "The 2.4 GHz band is not touched.",
                        )
                    } else {
                        tr(
                            "I dispositivi collegati a 2.4 GHz si disconnettono per qualche secondo. " +
                                "La banda 5 GHz non viene toccata.",
                            "Devices on 2.4 GHz disconnect for a few seconds. " +
                                "The 5 GHz band is not touched.",
                        )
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
                ) { Text(tr("Applica", "Apply")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBand = null }) { Text(tr("Annulla", "Cancel")) }
            },
        )
    }
}

private fun channelOptions(channels: List<String>, current: String): List<Pair<String, String>> {
    val all = (channels + current).distinct()
    return all.map { value ->
        value to if (value == "auto") {
            AppLocale.t("Automatico", "Automatic")
        } else {
            AppLocale.t("Canale $value", "Channel $value")
        }
    }
}


package it.remake.station.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.remake.station.data.LanPort
import it.remake.station.data.NetworkStatus
import it.remake.station.data.RadioStatus
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen(state: UiState, viewModel: StationViewModel, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { viewModel.loadNetwork() }
    val net = state.network
    var askRestart by remember { mutableStateOf(false) }
    var addPort by remember { mutableStateOf(false) }

    PullToRefreshBox(
        isRefreshing = state.networkLoading,
        onRefresh = { viewModel.loadNetwork() },
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.networkError != null) {
                OfflineBlock(
                    error = state.networkError,
                    onRetry = { viewModel.loadNetwork() },
                    showRemoteHint = state.settings.remoteHost.isBlank(),
                )
                return@Column
            }

            if (net == null) {
                SectionCard("Rete", "Lettura dello stato in corso.") {
                    Text(
                        state.message ?: "Se resta cosi', la Station non ha risposto.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = viewModel::loadNetwork, modifier = Modifier.fillMaxWidth()) {
                        Text("Ricarica")
                    }
                }
                return@Column
            }

            SectionCard("Internet", if (net.wanIp != null) "Connesso" else "Senza IP") {
                KeyValue("IP pubblico", net.wanIp)
                KeyValue("Gateway", net.gateway)
                KeyValue("DNS 1", net.dns1)
                KeyValue("DNS 2", net.dns2)
            }

            SectionCard("Rete locale") {
                KeyValue("Rete", net.lanNetwork)
                KeyValue("MAC", net.lanMac)
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    net.ports.forEach { port -> PortBox(port, Modifier.weight(1f)) }
                }
            }

            DhcpCard(state, viewModel)
            LedCard(state, viewModel)

            SectionCard("Wi-Fi") {
                RadioRow("2.4 GHz", net.wifi24)
                RadioRow("5 GHz", net.wifi5)
                RadioRow("Ospiti", net.guest)
            }

            SectionCard("Sistema") {
                KeyValue("Firmware", net.firmware)
                KeyValue("Bootloader", net.bootloader)
                KeyValue("Uptime", net.uptime)
                KeyValue("CPU", net.cpu)
                KeyValue("Memoria", net.memory)
                KeyValue("Data e ora", net.systemTime)
                KeyValue("Seriale", net.serial)
            }

            SectionCard("Sicurezza", "Firewall e UPnP") {
                val security = state.security
                if (security == null) {
                    Text("Lettura in corso.", style = MaterialTheme.typography.bodySmall)
                } else {
                    ToggleRow("Firewall", security.firewallEnabled) { viewModel.setFirewall(it) }
                    ToggleRow("Consenti ping", security.allowPing) { viewModel.setAllowPing(it) }
                    ToggleRow("UPnP", security.upnpEnabled) { viewModel.setUpnp(it) }
                    Text(
                        "UPnP apre le porte da solo alle app che lo chiedono: tienilo spento se non serve.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            DosCard(state, viewModel)
            DnsCard(state, viewModel)
            DynDnsCard(state, viewModel)
            WolCard(state, viewModel)
            DmzCard(state, viewModel)
            AccessControlCard(state, viewModel)
            PortTriggerCard(state, viewModel)

            SectionCard("Port forwarding", "Associazione porte") {
                val rules = state.portForward
                if (rules == null) {
                    Text("Lettura in corso.", style = MaterialTheme.typography.bodySmall)
                } else {
                    if (rules.isEmpty()) {
                        Text(
                            "Nessuna regola.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    rules.forEachIndexed { index, rule ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${rule.protocolLabel} ${rule.publicPort} · ${rule.deviceIp}:${rule.localPort}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    if (rule.enabled) "attiva" else "disattivata",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = { viewModel.removePortRule(index) },
                                enabled = !state.portLoading,
                            ) { Text("Elimina") }
                        }
                    }
                    OutlinedButton(
                        onClick = { addPort = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.portLoading,
                    ) { Text("Aggiungi regola") }
                    Text(
                        "Apri solo le porte che servono: sono raggiungibili da internet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            EventLogCard(state, viewModel)

            SectionCard("Manutenzione") {
                OutlinedButton(
                    onClick = { askRestart = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Riavvia la Station") }
                Text(
                    "Il riavvio chiude la connessione per circa un minuto. WPS ora è nella scheda Wi-Fi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (addPort) {
        PortForwardDialog(
            onDismiss = { addPort = false },
            onAdd = { rule ->
                viewModel.addPortRule(rule)
                addPort = false
            },
        )
    }

    if (askRestart) {
        AlertDialog(
            onDismissRequest = { askRestart = false },
            title = { Text("Riavviare la Station?") },
            text = { Text("La connessione cade per circa un minuto. I dispositivi si riconnettono da soli.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        askRestart = false
                        viewModel.restartStation()
                    },
                ) { Text("Riavvia") }
            },
            dismissButton = {
                TextButton(onClick = { askRestart = false }) { Text("Annulla") }
            },
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun KeyValue(label: String, value: String?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value ?: "-", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun RadioRow(label: String, radio: RadioStatus) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(
            buildString {
                append(if (radio.active) "attivo" else "spento")
                radio.channel?.let { append(" · canale ").append(it) }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PortBox(port: LanPort, modifier: Modifier = Modifier) {
    val color = if (port.connected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    Box(
        modifier
            .background(color, RoundedCornerShape(10.dp))
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("LAN ${port.index}", style = MaterialTheme.typography.labelSmall)
            Text(
                when {
                    !port.connected -> "libera"
                    port.speedMbps != null -> "${port.speedMbps} Mbps"
                    else -> "collegata"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}








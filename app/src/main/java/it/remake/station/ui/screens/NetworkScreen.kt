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
import it.remake.station.ui.ExpandableSectionCard
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState
import it.remake.station.ui.tr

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
                SectionCard(tr("Rete", "Network"), tr("Lettura dello stato in corso.", "Loading status.")) {
                    Text(
                        state.message ?: tr(
                            "Se resta cosi', la Station non ha risposto.",
                            "If this persists, the Station did not respond.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = viewModel::loadNetwork, modifier = Modifier.fillMaxWidth()) {
                        Text(tr("Ricarica", "Reload"))
                    }
                }
                return@Column
            }

            SectionCard(
                tr("Internet", "Internet"),
                if (net.wanIp != null) tr("Connesso", "Connected") else tr("Senza IP", "No IP"),
            ) {
                KeyValue(tr("IP pubblico", "Public IP"), net.wanIp)
                KeyValue("Gateway", net.gateway)
                KeyValue("DNS 1", net.dns1)
                KeyValue("DNS 2", net.dns2)
            }

            SectionCard(tr("Rete locale", "Local network")) {
                KeyValue(tr("Rete", "Network"), net.lanNetwork)
                KeyValue("MAC", net.lanMac)
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    net.ports.forEach { port -> PortBox(port, Modifier.weight(1f)) }
                }
            }

            SectionCard("Wi-Fi") {
                RadioRow("2.4 GHz", net.wifi24)
                RadioRow("5 GHz", net.wifi5)
                RadioRow(tr("Ospiti", "Guest"), net.guest)
            }

            SectionCard(tr("Sistema", "System")) {
                KeyValue("Firmware", net.firmware)
                KeyValue("Bootloader", net.bootloader)
                KeyValue("Uptime", net.uptime)
                KeyValue("CPU", net.cpu)
                KeyValue(tr("Memoria", "Memory"), net.memory)
                KeyValue(tr("Data e ora", "Date and time"), net.systemTime)
                KeyValue(tr("Seriale", "Serial"), net.serial)
            }

            // DHCP e LED sono impostazioni di sistema: stanno sotto la card Sistema.
            DhcpCard(state, viewModel)
            LedCard(state, viewModel)

            ExpandableSectionCard(
                tr("Sicurezza", "Security"),
                tr("Firewall e UPnP", "Firewall and UPnP"),
            ) {
                val security = state.security
                if (security == null) {
                    Text(tr("Lettura in corso.", "Loading."), style = MaterialTheme.typography.bodySmall)
                } else {
                    ToggleRow("Firewall", security.firewallEnabled) { viewModel.setFirewall(it) }
                    ToggleRow(tr("Consenti ping", "Allow ping"), security.allowPing) {
                        viewModel.setAllowPing(it)
                    }
                    ToggleRow("UPnP", security.upnpEnabled) { viewModel.setUpnp(it) }
                    Text(
                        tr(
                            "UPnP apre le porte da solo alle app che lo chiedono: tienilo spento se non serve.",
                            "UPnP opens ports for apps that request them: keep it off when not needed.",
                        ),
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

            ExpandableSectionCard(
                "Port forwarding",
                tr("Associazione porte", "Port mapping"),
            ) {
                val rules = state.portForward
                if (rules == null) {
                    Text(tr("Lettura in corso.", "Loading."), style = MaterialTheme.typography.bodySmall)
                } else {
                    if (rules.isEmpty()) {
                        Text(
                            tr("Nessuna regola.", "No rules."),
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
                                    if (rule.enabled) tr("attiva", "enabled") else tr("disattivata", "disabled"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = { viewModel.removePortRule(index) },
                                enabled = !state.portLoading,
                            ) { Text(tr("Elimina", "Delete")) }
                        }
                    }
                    OutlinedButton(
                        onClick = { addPort = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.portLoading,
                    ) { Text(tr("Aggiungi regola", "Add rule")) }
                    Text(
                        tr(
                            "Apri solo le porte che servono: sono raggiungibili da internet.",
                            "Open only the ports you need: they are reachable from the internet.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            EventLogCard(state, viewModel)

            ExpandableSectionCard(tr("Manutenzione", "Maintenance")) {
                OutlinedButton(
                    onClick = { askRestart = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr("Riavvia la Station", "Restart the Station")) }
                Text(
                    tr(
                        "Il riavvio chiude la connessione per circa un minuto. WPS ora è nella scheda Wi-Fi.",
                        "Restarting closes the connection for about a minute. WPS is now in the Wi-Fi tab.",
                    ),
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
            title = { Text(tr("Riavviare la Station?", "Restart the Station?")) },
            text = {
                Text(
                    tr(
                        "La connessione cade per circa un minuto. I dispositivi si riconnettono da soli.",
                        "The connection drops for about a minute. Devices reconnect by themselves.",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        askRestart = false
                        viewModel.restartStation()
                    },
                ) { Text(tr("Riavvia", "Restart")) }
            },
            dismissButton = {
                TextButton(onClick = { askRestart = false }) { Text(tr("Annulla", "Cancel")) }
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
                append(if (radio.active) tr("attivo", "on") else tr("spento", "off"))
                radio.channel?.let {
                    append(tr(" · canale ", " · channel ")).append(it)
                }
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
                    !port.connected -> tr("libera", "free")
                    port.speedMbps != null -> "${port.speedMbps} Mbps"
                    else -> tr("collegata", "connected")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}








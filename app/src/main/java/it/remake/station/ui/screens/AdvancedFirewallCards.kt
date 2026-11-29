package it.remake.station.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.remake.station.data.AccessControlRule
import it.remake.station.data.EventLogEntry
import it.remake.station.data.PortTriggerRule
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState

// ------------------------------------------------------------------ controllo accessi

@Composable
fun AccessControlCard(state: UiState, viewModel: StationViewModel) {
    val info = state.accessControl
    var add by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<AccessControlRule?>(null) }
    var confirmDelete by remember { mutableStateOf<AccessControlRule?>(null) }

    SectionCard(
        "Controllo accessi",
        when {
            info == null -> "Lettura in corso"
            info.max == 0 -> "Non supportato"
            else -> "${info.rules.size}/${info.max} regole"
        },
    ) {
        if (info == null) {
            Text(
                "Lettura in corso.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (info.max == 0) {
                Text(
                    "Questo firmware non espone il controllo accessi: la pagina della Station restituisce una lista vuota.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (info.max > 0 && info.rules.isEmpty()) {
                Text(
                    "Nessuna regola. Il traffico segue le regole normali del firewall.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            info.rules.forEachIndexed { index, rule ->
                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Column {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                rule.name.ifBlank { "Regola ${index + 1}" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                rule.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = rule.enable,
                            onCheckedChange = { checked ->
                                viewModel.saveAccessControl(
                                    info.rules.mapIndexed { i, current ->
                                        if (i == index) current.copy(enable = checked) else current
                                    },
                                )
                            },
                            enabled = !state.accessControlLoading,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { edit = rule },
                            enabled = !state.accessControlLoading,
                        ) { Text("Modifica") }
                        TextButton(
                            onClick = { confirmDelete = rule },
                            enabled = !state.accessControlLoading,
                        ) { Text("Elimina") }
                    }
                }
            }
            if (info.max > 0) {
                OutlinedButton(
                    onClick = { add = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = info.rules.size < info.max && !state.accessControlLoading,
                ) {
                    Text("Aggiungi regola")
                }
                Text(
                    "Le regole vengono applicate in ordine. Una regola di blocco può isolare un dispositivo: controlla sempre IP e direzione.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (add) {
        AccessControlDialog(
            initial = null,
            onDismiss = { add = false },
            onSave = { rule ->
                add = false
                val rules = (info?.rules ?: emptyList()) + rule
                viewModel.saveAccessControl(rules)
            },
        )
    }
    edit?.let { rule ->
        AccessControlDialog(
            initial = rule,
            onDismiss = { edit = null },
            onSave = { updated ->
                edit = null
                val rules = info?.rules.orEmpty().map { if (it === rule) updated else it }
                viewModel.saveAccessControl(rules)
            },
        )
    }
    confirmDelete?.let { rule ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Eliminare la regola?") },
            text = { Text(rule.name.ifBlank { "Regola senza nome" }) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = null
                        viewModel.saveAccessControl(info?.rules.orEmpty().filter { it !== rule })
                    },
                ) { Text("Elimina") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Annulla") }
            },
        )
    }
}

@Composable
private fun AccessControlDialog(
    initial: AccessControlRule?,
    onDismiss: () -> Unit,
    onSave: (AccessControlRule) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var order by remember { mutableStateOf(initial?.order.orEmpty().ifBlank { "1" }) }
    var policy by remember { mutableStateOf(initial?.policy ?: "accept") }
    var interfaceName by remember { mutableStateOf(initial?.interfaceName ?: "lan") }
    var protocol by remember { mutableStateOf(initial?.protocol ?: "ipv4") }
    var direction by remember { mutableStateOf(initial?.dataDirection ?: "input") }
    var ipProtocol by remember { mutableStateOf(initial?.ipProtocol ?: "tcp") }
    var sourceIp by remember { mutableStateOf(initial?.sourceIp.orEmpty()) }
    var sourceMask by remember { mutableStateOf(initial?.sourceMask.orEmpty()) }
    var sourcePorts by remember { mutableStateOf(initial?.sourcePortRange.orEmpty().ifBlank { "0-0" }) }
    var destinationIp by remember { mutableStateOf(initial?.destinationIp.orEmpty()) }
    var destinationMask by remember { mutableStateOf(initial?.destinationMask.orEmpty()) }
    var destinationPorts by remember { mutableStateOf(initial?.destinationPortRange.orEmpty().ifBlank { "0-0" }) }
    var tos by remember { mutableStateOf(initial?.tosRange.orEmpty().ifBlank { "0-0" }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nuova regola" else "Modifica regola") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AdvField("Nome", name, { name = it })
                AdvField("Ordine", order, { order = it }, numeric = true)
                ChoiceField(
                    "Azione",
                    policy,
                    listOf("accept" to "Consenti", "deny" to "Blocca"),
                    { policy = it },
                )
                ChoiceField(
                    "Interfaccia",
                    interfaceName,
                    listOf("lan" to "LAN", "wan1" to "WAN 1", "wan2" to "WAN 2"),
                    { interfaceName = it },
                )
                ChoiceField(
                    "Protocollo IP",
                    protocol,
                    listOf("ipv4" to "IPv4", "ipv6" to "IPv6"),
                    { protocol = it },
                )
                ChoiceField(
                    "Direzione",
                    direction,
                    listOf("input" to "Ingresso", "output" to "Uscita"),
                    { direction = it },
                )
                ChoiceField(
                    "Protocollo trasporto",
                    ipProtocol,
                    listOf("tcp" to "TCP", "udp" to "UDP", "tcp_udp" to "TCP + UDP"),
                    { ipProtocol = it },
                )
                AdvField("IP sorgente (vuoto = qualsiasi)", sourceIp, { sourceIp = it })
                AdvField("Maschera sorgente", sourceMask, { sourceMask = it })
                AdvField("Porte sorgente (es. 80-80)", sourcePorts, { sourcePorts = it })
                AdvField("IP destinazione (vuoto = qualsiasi)", destinationIp, { destinationIp = it })
                AdvField("Maschera destinazione", destinationMask, { destinationMask = it })
                AdvField("Porte destinazione (es. 80-80)", destinationPorts, { destinationPorts = it })
                AdvField("TOS (es. 0-0)", tos, { tos = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        AccessControlRule(
                            enable = initial?.enable ?: true,
                            name = name,
                            order = order,
                            policy = policy,
                            interfaceName = interfaceName,
                            protocol = protocol,
                            dataDirection = direction,
                            ipProtocol = ipProtocol,
                            sourceIp = sourceIp,
                            sourceMask = sourceMask,
                            sourcePortRange = sourcePorts,
                            destinationIp = destinationIp,
                            destinationMask = destinationMask,
                            destinationPortRange = destinationPorts,
                            tosRange = tos,
                            raw = initial?.raw ?: emptyMap(),
                        ),
                    )
                },
            ) { Text("Salva") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        },
    )
}

// ------------------------------------------------------------------ port triggering

@Composable
fun PortTriggerCard(state: UiState, viewModel: StationViewModel) {
    val triggers = state.portTriggers
    var add by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<PortTriggerRule?>(null) }

    SectionCard("Port triggering", if (triggers == null) "Lettura in corso" else "${triggers.size} regole") {
        if (triggers == null) {
            Text(
                "Lettura in corso.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (triggers.isEmpty()) {
                Text(
                    "Nessuna regola.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            triggers.forEach { rule ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        rule.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { delete = rule },
                        enabled = !state.triggerLoading,
                    ) { Text("Elimina") }
                }
            }
            OutlinedButton(
                onClick = { add = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.triggerLoading,
            ) {
                Text("Aggiungi regola")
            }
            Text(
                "Port triggering apre le porte in ingresso solo dopo una connessione in uscita dalla rete.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (add) {
        PortTriggerDialog(
            onDismiss = { add = false },
            onSave = { rule ->
                add = false
                viewModel.savePortTriggers((triggers ?: emptyList()) + rule)
            },
        )
    }
    delete?.let { rule ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text("Eliminare la regola?") },
            text = { Text(rule.summary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        delete = null
                        viewModel.savePortTriggers(triggers.orEmpty().filter { it !== rule })
                    },
                ) { Text("Elimina") }
            },
            dismissButton = {
                TextButton(onClick = { delete = null }) { Text("Annulla") }
            },
        )
    }
}

@Composable
private fun PortTriggerDialog(
    onDismiss: () -> Unit,
    onSave: (PortTriggerRule) -> Unit,
) {
    var triggerProtocol by remember { mutableStateOf("tcp") }
    var triggerPort by remember { mutableStateOf("") }
    var openProtocol by remember { mutableStateOf("tcp") }
    var openPort by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nuova regola di triggering") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ChoiceField(
                    "Protocollo in uscita",
                    triggerProtocol,
                    listOf("tcp" to "TCP", "udp" to "UDP", "tcpudp" to "TCP + UDP"),
                    { triggerProtocol = it },
                )
                AdvField("Porta/e in uscita (es. 6881 o 6881-6889)", triggerPort, { triggerPort = it })
                ChoiceField(
                    "Protocollo in ingresso",
                    openProtocol,
                    listOf("tcp" to "TCP", "udp" to "UDP", "tcpudp" to "TCP + UDP"),
                    { openProtocol = it },
                )
                AdvField("Porta/e in ingresso (es. 6881 o 6881-6889)", openPort, { openPort = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        PortTriggerRule(
                            triggerPort = triggerPort,
                            triggerProtocol = triggerProtocol,
                            openPort = openPort,
                            openProtocol = openProtocol,
                        ),
                    )
                },
                enabled = triggerPort.isNotBlank() && openPort.isNotBlank(),
            ) { Text("Salva") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        },
    )
}

// ------------------------------------------------------------------ log eventi

@Composable
fun EventLogCard(state: UiState, viewModel: StationViewModel) {
    var open by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val entries = state.eventLog

    SectionCard(
        "Log eventi",
        if (entries == null) "Lettura in corso" else "${entries.size} voci",
    ) {
        if (entries == null) {
            Text(
                "Lettura in corso.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (entries.isEmpty()) {
            Text(
                "Nessun evento registrato.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            entries.take(4).forEach { entry ->
                EventLogRow(entry)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { open = true },
                enabled = entries != null && entries.isNotEmpty(),
            ) { Text("Apri log") }
            OutlinedButton(
                onClick = { viewModel.loadEventLog() },
                enabled = !state.eventLogLoading,
            ) { Text(if (state.eventLogLoading) "Aggiornamento..." else "Aggiorna") }
            TextButton(
                onClick = { confirmDelete = true },
                enabled = entries != null && entries.isNotEmpty() && !state.eventLogLoading,
            ) { Text("Elimina") }
        }
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Log eventi") },
            text = {
                LazyColumn(Modifier.heightIn(max = 440.dp)) {
                    items(entries.orEmpty()) { entry ->
                        EventLogRow(entry)
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text("Chiudi") }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Cancellare tutto il log?") },
            text = { Text("L'operazione non si può annullare.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.deleteEventLog()
                    },
                ) { Text("Cancella") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Annulla") }
            },
        )
    }
}

@Composable
private fun EventLogRow(entry: EventLogEntry) {
    Column(Modifier.padding(vertical = 3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "${entry.dateLabel} ${entry.time}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                entry.categoryLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (entry.error) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        Text(
            entry.details,
            style = MaterialTheme.typography.bodySmall,
            color = if (entry.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}


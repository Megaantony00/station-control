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
import it.remake.station.ui.ExpandableSectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState
import it.remake.station.ui.tr

// ------------------------------------------------------------------ controllo accessi

@Composable
fun AccessControlCard(state: UiState, viewModel: StationViewModel) {
    val info = state.accessControl
    var add by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<AccessControlRule?>(null) }
    var confirmDelete by remember { mutableStateOf<AccessControlRule?>(null) }

    ExpandableSectionCard(
        tr("Controllo accessi", "Access control"),
        when {
            info == null -> tr("Lettura in corso", "Loading")
            info.max == 0 -> tr("Non supportato", "Not supported")
            else -> tr(
                "${info.rules.size}/${info.max} regole",
                "${info.rules.size}/${info.max} rules",
            )
        },
    ) {
        if (info == null) {
            Text(
                tr("Lettura in corso.", "Loading."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (info.max == 0) {
                Text(
                    tr(
                        "Questo firmware non espone il controllo accessi: la pagina della Station restituisce una lista vuota.",
                        "This firmware does not expose access control: the Station returns an empty list.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (info.max > 0 && info.rules.isEmpty()) {
                Text(
                    tr(
                        "Nessuna regola. Il traffico segue le regole normali del firewall.",
                        "No rules. Traffic follows the normal firewall rules.",
                    ),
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
                                rule.name.ifBlank { tr("Regola ${index + 1}", "Rule ${index + 1}") },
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
                        ) { Text(tr("Modifica", "Edit")) }
                        TextButton(
                            onClick = { confirmDelete = rule },
                            enabled = !state.accessControlLoading,
                        ) { Text(tr("Elimina", "Delete")) }
                    }
                }
            }
            if (info.max > 0) {
                OutlinedButton(
                    onClick = { add = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = info.rules.size < info.max && !state.accessControlLoading,
                ) {
                    Text(tr("Aggiungi regola", "Add rule"))
                }
                Text(
                    tr(
                        "Le regole vengono applicate in ordine. Una regola di blocco può isolare un dispositivo: controlla sempre IP e direzione.",
                        "Rules are applied in order. A block rule can isolate a device: always check IP and direction.",
                    ),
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
            title = { Text(tr("Eliminare la regola?", "Delete the rule?")) },
            text = { Text(rule.name.ifBlank { tr("Regola senza nome", "Unnamed rule") }) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = null
                        viewModel.saveAccessControl(info?.rules.orEmpty().filter { it !== rule })
                    },
                ) { Text(tr("Elimina", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text(tr("Annulla", "Cancel")) }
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
        title = {
            Text(
                if (initial == null) {
                    tr("Nuova regola", "New rule")
                } else {
                    tr("Modifica regola", "Edit rule")
                },
            )
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AdvField(tr("Nome", "Name"), name, { name = it })
                AdvField(tr("Ordine", "Order"), order, { order = it }, numeric = true)
                ChoiceField(
                    tr("Azione", "Action"),
                    policy,
                    listOf(
                        "accept" to tr("Consenti", "Allow"),
                        "deny" to tr("Blocca", "Block"),
                    ),
                    { policy = it },
                )
                ChoiceField(
                    tr("Interfaccia", "Interface"),
                    interfaceName,
                    listOf("lan" to "LAN", "wan1" to "WAN 1", "wan2" to "WAN 2"),
                    { interfaceName = it },
                )
                ChoiceField(
                    tr("Protocollo IP", "IP protocol"),
                    protocol,
                    listOf("ipv4" to "IPv4", "ipv6" to "IPv6"),
                    { protocol = it },
                )
                ChoiceField(
                    tr("Direzione", "Direction"),
                    direction,
                    listOf(
                        "input" to tr("Ingresso", "Inbound"),
                        "output" to tr("Uscita", "Outbound"),
                    ),
                    { direction = it },
                )
                ChoiceField(
                    tr("Protocollo trasporto", "Transport protocol"),
                    ipProtocol,
                    listOf("tcp" to "TCP", "udp" to "UDP", "tcp_udp" to "TCP + UDP"),
                    { ipProtocol = it },
                )
                AdvField(
                    tr("IP sorgente (vuoto = qualsiasi)", "Source IP (empty = any)"),
                    sourceIp,
                    { sourceIp = it },
                )
                AdvField(tr("Maschera sorgente", "Source mask"), sourceMask, { sourceMask = it })
                AdvField(
                    tr("Porte sorgente (es. 80-80)", "Source ports (e.g. 80-80)"),
                    sourcePorts,
                    { sourcePorts = it },
                )
                AdvField(
                    tr("IP destinazione (vuoto = qualsiasi)", "Destination IP (empty = any)"),
                    destinationIp,
                    { destinationIp = it },
                )
                AdvField(
                    tr("Maschera destinazione", "Destination mask"),
                    destinationMask,
                    { destinationMask = it },
                )
                AdvField(
                    tr("Porte destinazione (es. 80-80)", "Destination ports (e.g. 80-80)"),
                    destinationPorts,
                    { destinationPorts = it },
                )
                AdvField(tr("TOS (es. 0-0)", "TOS (e.g. 0-0)"), tos, { tos = it })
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
            ) { Text(tr("Salva", "Save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Annulla", "Cancel")) }
        },
    )
}

// ------------------------------------------------------------------ port triggering

@Composable
fun PortTriggerCard(state: UiState, viewModel: StationViewModel) {
    val triggers = state.portTriggers
    var add by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<PortTriggerRule?>(null) }

    ExpandableSectionCard(
        "Port triggering",
        if (triggers == null) {
            tr("Lettura in corso", "Loading")
        } else {
            tr("${triggers.size} regole", "${triggers.size} rules")
        },
    ) {
        if (triggers == null) {
            Text(
                tr("Lettura in corso.", "Loading."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (triggers.isEmpty()) {
                Text(
                    tr("Nessuna regola.", "No rules."),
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
                    ) { Text(tr("Elimina", "Delete")) }
                }
            }
            OutlinedButton(
                onClick = { add = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.triggerLoading,
            ) {
                Text(tr("Aggiungi regola", "Add rule"))
            }
            Text(
                tr(
                    "Port triggering apre le porte in ingresso solo dopo una connessione in uscita dalla rete.",
                    "Port triggering opens inbound ports only after an outbound connection from the network.",
                ),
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
            title = { Text(tr("Eliminare la regola?", "Delete the rule?")) },
            text = { Text(rule.summary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        delete = null
                        viewModel.savePortTriggers(triggers.orEmpty().filter { it !== rule })
                    },
                ) { Text(tr("Elimina", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { delete = null }) { Text(tr("Annulla", "Cancel")) }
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
        title = { Text(tr("Nuova regola di triggering", "New triggering rule")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ChoiceField(
                    tr("Protocollo in uscita", "Outbound protocol"),
                    triggerProtocol,
                    listOf("tcp" to "TCP", "udp" to "UDP", "tcpudp" to "TCP + UDP"),
                    { triggerProtocol = it },
                )
                AdvField(
                    tr("Porta/e in uscita (es. 6881 o 6881-6889)", "Outbound port(s) (e.g. 6881 or 6881-6889)"),
                    triggerPort,
                    { triggerPort = it },
                )
                ChoiceField(
                    tr("Protocollo in ingresso", "Inbound protocol"),
                    openProtocol,
                    listOf("tcp" to "TCP", "udp" to "UDP", "tcpudp" to "TCP + UDP"),
                    { openProtocol = it },
                )
                AdvField(
                    tr("Porta/e in ingresso (es. 6881 o 6881-6889)", "Inbound port(s) (e.g. 6881 or 6881-6889)"),
                    openPort,
                    { openPort = it },
                )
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
            ) { Text(tr("Salva", "Save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Annulla", "Cancel")) }
        },
    )
}

// ------------------------------------------------------------------ log eventi

@Composable
fun EventLogCard(state: UiState, viewModel: StationViewModel) {
    var open by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val entries = state.eventLog

    ExpandableSectionCard(
        tr("Log eventi", "Event log"),
        if (entries == null) {
            tr("Lettura in corso", "Loading")
        } else {
            tr("${entries.size} voci", "${entries.size} entries")
        },
    ) {
        if (entries == null) {
            Text(
                tr("Lettura in corso.", "Loading."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (entries.isEmpty()) {
            Text(
                tr("Nessun evento registrato.", "No events recorded."),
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
            ) { Text(tr("Apri log", "Open log")) }
            OutlinedButton(
                onClick = { viewModel.loadEventLog() },
                enabled = !state.eventLogLoading,
            ) {
                Text(
                    if (state.eventLogLoading) {
                        tr("Aggiornamento...", "Refreshing...")
                    } else {
                        tr("Aggiorna", "Refresh")
                    },
                )
            }
            TextButton(
                onClick = { confirmDelete = true },
                enabled = entries != null && entries.isNotEmpty() && !state.eventLogLoading,
            ) { Text(tr("Elimina", "Delete")) }
        }
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(tr("Log eventi", "Event log")) },
            text = {
                LazyColumn(Modifier.heightIn(max = 440.dp)) {
                    items(entries.orEmpty()) { entry ->
                        EventLogRow(entry)
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text(tr("Chiudi", "Close")) }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Cancellare tutto il log?", "Delete the entire log?")) },
            text = { Text(tr("L'operazione non si può annullare.", "This cannot be undone.")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.deleteEventLog()
                    },
                ) { Text(tr("Cancella", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(tr("Annulla", "Cancel")) }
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


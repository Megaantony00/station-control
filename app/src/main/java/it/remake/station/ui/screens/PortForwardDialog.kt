package it.remake.station.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.remake.station.data.PortForwardRule
import it.remake.station.ui.tr

/** Dialog per aggiungere una regola di port forwarding. */
@Composable
fun PortForwardDialog(
    onDismiss: () -> Unit,
    onAdd: (PortForwardRule) -> Unit,
) {
    var protocol by remember { mutableStateOf("tcp") }
    var ip by remember { mutableStateOf("") }
    var publicPort by remember { mutableStateOf("") }
    var localPort by remember { mutableStateOf("") }
    var localEdited by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }

    val valid = PortForwardRule.validIp(ip) &&
        PortForwardRule.validPort(publicPort) &&
        PortForwardRule.validPort(localPort)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Nuova regola", "New rule")) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(tr("Protocollo", "Protocol"), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = protocol == "tcp",
                        onClick = { protocol = "tcp" },
                        label = { Text("TCP") },
                    )
                    FilterChip(
                        selected = protocol == "udp",
                        onClick = { protocol = "udp" },
                        label = { Text("UDP") },
                    )
                }

                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text(tr("IP locale (es. 192.168.1.20)", "Local IP (e.g. 192.168.1.20)")) },
                    singleLine = true,
                    isError = ip.isNotBlank() && !PortForwardRule.validIp(ip),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = publicPort,
                        onValueChange = {
                            publicPort = it
                            if (!localEdited) localPort = it
                        },
                        label = { Text(tr("Porta pubblica", "Public port")) },
                        singleLine = true,
                        isError = publicPort.isNotBlank() && !PortForwardRule.validPort(publicPort),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = localPort,
                        onValueChange = {
                            localPort = it
                            localEdited = true
                        },
                        label = { Text(tr("Porta locale", "Local port")) },
                        singleLine = true,
                        isError = localPort.isNotBlank() && !PortForwardRule.validPort(localPort),
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("Nome (facoltativo)", "Name (optional)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    tr(
                        "Puoi indicare una porta singola (8080) o un intervallo (3000-3010).",
                        "You can enter a single port (8080) or a range (3000-3010).",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!valid) {
                    Text(
                        tr(
                            "Controlla IP e porte prima di salvare.",
                            "Check IP and ports before saving.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onAdd(
                        PortForwardRule(
                            name = name.trim(),
                            protocol = protocol,
                            publicPort = publicPort.trim(),
                            localPort = localPort.trim(),
                            deviceIp = ip.trim(),
                        ),
                    )
                    onDismiss()
                },
            ) { Text(tr("Aggiungi", "Add")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Annulla", "Cancel")) }
        },
    )
}


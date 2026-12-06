package it.remake.station.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import it.remake.station.data.WifiScheduleRule
import it.remake.station.ui.tr

private val TIME_REGEX = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

/** Dialog per aggiungere una fascia oraria alla programmazione Wi-Fi. */
@Composable
fun ScheduleDialog(
    initial: WifiScheduleRule? = null,
    onDismiss: () -> Unit,
    onSave: (WifiScheduleRule) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var days by remember { mutableStateOf(initial?.days?.toSet() ?: emptySet()) }
    var from by remember { mutableStateOf(initial?.from ?: "08:00") }
    var to by remember { mutableStateOf(initial?.to ?: "18:00") }
    var ruleEnabled by remember { mutableStateOf(initial?.enabled ?: true) }

    val valid = days.isNotEmpty() && TIME_REGEX.matches(from) && TIME_REGEX.matches(to)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initial == null) {
                    tr("Nuova fascia", "New time slot")
                } else {
                    tr("Modifica fascia", "Edit time slot")
                },
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("Nome (facoltativo)", "Name (optional)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(tr("Giorni", "Days"), style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WifiScheduleRule.DAY_CODES.forEach { code ->
                        val label = WifiScheduleRule.dayName(code) ?: code
                        FilterChip(
                            selected = code in days,
                            onClick = {
                                days = if (code in days) days - code else days + code
                            },
                            label = { Text(label) },
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = from,
                        onValueChange = { from = it },
                        label = { Text(tr("Dalle", "From")) },
                        singleLine = true,
                        isError = !TIME_REGEX.matches(from),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = to,
                        onValueChange = { to = it },
                        label = { Text(tr("Alle", "To")) },
                        singleLine = true,
                        isError = !TIME_REGEX.matches(to),
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("Fascia attiva", "Slot enabled"), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = ruleEnabled, onCheckedChange = { ruleEnabled = it })
                }

                if (!valid) {
                    Text(
                        tr(
                            "Scegli almeno un giorno e orari nel formato HH:MM.",
                            "Choose at least one day and times in HH:MM format.",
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
                    onSave(
                        WifiScheduleRule(
                            name = name.trim(),
                            days = days.sortedBy { WifiScheduleRule.DAY_CODES.indexOf(it) },
                            from = from,
                            to = to,
                            enabled = ruleEnabled,
                        ),
                    )
                    onDismiss()
                },
            ) {
                Text(
                    if (initial == null) tr("Aggiungi", "Add") else tr("Salva", "Save"),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Annulla", "Cancel")) }
        },
    )
}



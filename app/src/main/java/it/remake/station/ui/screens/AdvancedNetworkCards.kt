package it.remake.station.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import it.remake.station.data.DmzSettings
import it.remake.station.data.DnsSettings
import it.remake.station.data.DosRule
import it.remake.station.data.DosSettings
import it.remake.station.data.DynDnsSettings
import it.remake.station.data.WolSettings
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState

// ------------------------------------------------------------------ componenti comuni

@Composable
internal fun ChoiceField(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    options.firstOrNull { it.first == value }?.second ?: value.ifBlank { "-" },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (optionValue, optionLabel) ->
                    DropdownMenuItem(
                        text = { Text(optionLabel) },
                        onClick = {
                            expanded = false
                            onSelect(optionValue)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun AdvToggle(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
internal fun AdvField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    password: Boolean = false,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
        keyboardOptions = if (numeric) {
            KeyboardOptions(keyboardType = KeyboardType.Number)
        } else {
            KeyboardOptions.Default
        },
        visualTransformation = if (password && !visible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        trailingIcon = if (password) {
            {
                TextButton(onClick = { visible = !visible }) {
                    Text(if (visible) "Nascondi" else "Mostra")
                }
            }
        } else {
            null
        },
    )
}

// ------------------------------------------------------------------ DHCP

@Composable
fun DhcpCard(state: UiState, viewModel: StationViewModel) {
    val lan = state.lan
    SectionCard(
        "Server DHCP",
        when {
            lan == null -> "Lettura in corso"
            lan.dhcpEnabled -> "Attivo"
            else -> "Disattivato"
        },
    ) {
        if (lan == null) {
            Text(
                "Impostazioni LAN non leggibili: il server DHCP non è modificabile da qui.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle(
                label = "Server DHCP principale",
                checked = lan.dhcpEnabled,
                enabled = !state.lanLoading,
                onChange = { checked -> viewModel.setDhcp(checked, lan.guestDhcpEnabled) },
            )
            if (lan.raw.containsKey("LanDHCP_guest")) {
                AdvToggle(
                    label = "Server DHCP ospiti",
                    checked = lan.guestDhcpEnabled,
                    enabled = !state.lanLoading,
                    onChange = { checked -> viewModel.setDhcp(lan.dhcpEnabled, checked) },
                )
            }
            Text(
                "Sulla seconda Station il DHCP va spento; sulla prima lascialo attivo. Se il firmware non applica la modifica, l'app lo segnala.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ------------------------------------------------------------------ LED

@Composable
fun LedCard(state: UiState, viewModel: StationViewModel) {
    val energy = state.energy
    SectionCard(
        "LED",
        when {
            energy == null -> "Lettura in corso"
            energy.ledSavingEnabled -> "Risparmio energetico LED"
            else -> "LED normali"
        },
    ) {
        if (energy == null) {
            Text(
                "Impostazioni energia non leggibili.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle(
                label = "Risparmio energetico LED",
                checked = energy.ledSavingEnabled,
                enabled = !state.energyLoading,
                onChange = { checked -> viewModel.setLedSaving(checked) },
            )
            Text(
                "Attivo: spegne i LED fissi; restano accesi Power e i LED lampeggianti (es. Internet rosso). Non è un interruttore generale: per il LED Internet lampeggiante serve il pulsante LED fisico o coprirlo. Il risparmio energetico della CPU è un'altra impostazione.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ------------------------------------------------------------------ DNS

@Composable
fun DnsCard(state: UiState, viewModel: StationViewModel) {
    val dns = state.dns
    var auto by remember(dns) { mutableStateOf(dns?.auto ?: true) }
    var configureAll by remember(dns) { mutableStateOf(dns?.configureAll ?: false) }
    var ip4Primary by remember(dns) { mutableStateOf(dns?.ip4Primary.orEmpty()) }
    var ip4Secondary by remember(dns) { mutableStateOf(dns?.ip4Secondary.orEmpty()) }
    var ip6Primary by remember(dns) { mutableStateOf(dns?.ip6Primary.orEmpty()) }
    var ip6Secondary by remember(dns) { mutableStateOf(dns?.ip6Secondary.orEmpty()) }

    SectionCard(
        "DNS",
        when {
            dns == null -> "Lettura in corso"
            auto -> "Automatico"
            else -> "Manuale"
        },
    ) {
        if (dns == null) {
            Text(
                "La Station non ha restituito i DNS manuali. Puoi comunque vedere i DNS in uso nella card Internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle("Configurazione automatica (dal provider)", auto) { auto = it }
            if (!auto) {
                AdvToggle("Applica a tutti i dispositivi", configureAll) { configureAll = it }
                if (configureAll) {
                    AdvField("DNS IPv4 primario", ip4Primary, { ip4Primary = it })
                    AdvField("DNS IPv4 secondario (opzionale)", ip4Secondary, { ip4Secondary = it })
                    AdvField("DNS IPv6 primario (opzionale)", ip6Primary, { ip6Primary = it })
                    AdvField("DNS IPv6 secondario (opzionale)", ip6Secondary, { ip6Secondary = it })
                }
            }
            Button(
                onClick = {
                    viewModel.saveDns(auto, configureAll, ip4Primary, ip4Secondary, ip6Primary, ip6Secondary)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.dnsLoading,
            ) {
                Text(if (state.dnsLoading) "Salvataggio..." else "Salva DNS")
            }
            Text(
                "Un DNS sbagliato fa perdere internet a tutti i dispositivi. Se non sei sicuro, lascia automatico.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

// ------------------------------------------------------------------ DynDNS

@Composable
fun DynDnsCard(state: UiState, viewModel: StationViewModel) {
    val ddns = state.dyndns
    var enabled by remember(ddns) { mutableStateOf(ddns?.enabled ?: false) }
    var provider by remember(ddns) { mutableStateOf(ddns?.provider ?: DynDnsSettings.PROVIDERS.first()) }
    var domain by remember(ddns) { mutableStateOf(ddns?.domain.orEmpty()) }
    var account by remember(ddns) { mutableStateOf(ddns?.account.orEmpty()) }
    var password by remember(ddns) { mutableStateOf(ddns?.password.orEmpty()) }

    SectionCard("DynDNS", if (ddns?.enabled == true) "Attivo" else "Disattivato") {
        if (ddns == null) {
            Text(
                "Impostazioni non leggibili. Ricarica la scheda Rete per riprovare.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle("DynDNS attivo", enabled) { enabled = it }
            ChoiceField(
                label = "Provider",
                value = provider,
                options = DynDnsSettings.PROVIDERS.map { it to it },
                onSelect = { provider = it },
            )
            AdvField("Dominio", domain, { domain = it })
            AdvField("Account", account, { account = it })
            AdvField("Password", password, { password = it }, password = true)
            if (ddns.status.isNotBlank()) {
                Text(
                    "Stato: ${ddns.status}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = { viewModel.saveDynDns(enabled, provider, domain, account, password) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.dyndnsLoading,
            ) {
                Text(if (state.dyndnsLoading) "Salvataggio..." else "Salva DynDNS")
            }
            Text(
                "Le credenziali del provider restano nella Station. Servono solo se hai un dominio dinamico.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ------------------------------------------------------------------ Wake-on-LAN

@Composable
fun WolCard(state: UiState, viewModel: StationViewModel) {
    val wol = state.wol ?: WolSettings(false, "9", "9")
    var enabled by remember(wol) { mutableStateOf(wol.enabled) }
    var publicPort by remember(wol) { mutableStateOf(wol.publicPort) }
    var lanPort by remember(wol) { mutableStateOf(wol.lanPort) }

    SectionCard("Wake-on-LAN", if (enabled) "Attivo" else "Disattivato") {
        AdvToggle("Abilita Wake-on-LAN", enabled) { enabled = it }
        if (enabled) {
            AdvField("Porta pubblica", publicPort, { publicPort = it }, numeric = true)
            AdvField("Porta LAN", lanPort, { lanPort = it }, numeric = true)
        }
        Button(
            onClick = { viewModel.saveWol(enabled, publicPort, lanPort) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.wolLoading,
        ) {
            Text(if (state.wolLoading) "Salvataggio..." else "Salva Wake-on-LAN")
        }
        Text(
            "Il dispositivo da accendere deve supportare il Wake-on-LAN e restare collegato via cavo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ------------------------------------------------------------------ DMZ

@Composable
fun DmzCard(state: UiState, viewModel: StationViewModel) {
    val dmz = state.dmz ?: DmzSettings(false, "", "", "")
    var enabled by remember(dmz) { mutableStateOf(dmz.enabled) }
    var ip by remember(dmz) { mutableStateOf(dmz.ip) }

    SectionCard("DMZ (host esposto)", if (enabled) "Attiva" else "Disattivata") {
        if (dmz.publicIp.isNotBlank()) {
            Text(
                "IP pubblico: ${dmz.publicIp}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AdvToggle("Esponi un dispositivo in DMZ", enabled) { enabled = it }
        AdvField("IP locale del dispositivo", ip, { ip = it })
        Button(
            onClick = { viewModel.saveDmz(enabled, ip) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.dmzLoading,
        ) {
            Text(if (state.dmzLoading) "Salvataggio..." else "Salva DMZ")
        }
        Text(
            "La DMZ apre tutte le porte verso un solo dispositivo: usala solo se il dispositivo ha un IP fisso e sai cosa stai facendo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

// ------------------------------------------------------------------ DoS

@Composable
fun DosCard(state: UiState, viewModel: StationViewModel) {
    val original = state.security?.dos
    var dos by remember(original) { mutableStateOf(original) }
    var showDetails by remember { mutableStateOf(false) }
    val current = dos

    SectionCard("Protezione DoS", if (current?.enabled == true) "Attiva" else "Disattivata") {
        if (current == null) {
            Text(
                "Lettura in corso.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle("Protezione DoS", current.enabled) { checked ->
                dos = current.copy(enabled = checked)
            }
            if (current.enabled) {
                TextButton(onClick = { showDetails = !showDetails }) {
                    Text(
                        if (showDetails) {
                            "Nascondi le ${current.rules.size} protezioni"
                        } else {
                            "Mostra le ${current.rules.size} protezioni"
                        },
                    )
                }
                if (showDetails) {
                    current.rules.forEachIndexed { index, rule ->
                        if (index > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        DosRuleRow(
                            rule = rule,
                            onToggle = { checked ->
                                dos = current.copy(
                                    rules = current.rules.map {
                                        if (it.key == rule.key) it.copy(enabled = checked) else it
                                    },
                                )
                            },
                            onThreshold = { value ->
                                dos = current.copy(
                                    rules = current.rules.map {
                                        if (it.key == rule.key) it.copy(threshold = value) else it
                                    },
                                )
                            },
                        )
                    }
                }
            }
            Button(
                onClick = { dos?.let(viewModel::saveDos) },
                modifier = Modifier.fillMaxWidth(),
                enabled = dos != null,
            ) {
                Text("Salva protezione DoS")
            }
            Text(
                "Le soglie sono il numero di pacchetti al secondo oltre il quale scatta la protezione.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DosRuleRow(
    rule: DosRule,
    onToggle: (Boolean) -> Unit,
    onThreshold: (String) -> Unit,
) {
    Column {
        AdvToggle(rule.label, rule.enabled, onChange = onToggle)
        if (rule.enabled && rule.thresholdKey != null) {
            OutlinedTextField(
                value = rule.threshold,
                onValueChange = onThreshold,
                label = { Text("Soglia (pps)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}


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
import it.remake.station.ui.ExpandableSectionCard
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState
import it.remake.station.ui.tr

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
                    Text(if (visible) tr("Nascondi", "Hide") else tr("Mostra", "Show"))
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
        tr("Server DHCP", "DHCP server"),
        when {
            lan == null -> tr("Lettura in corso", "Loading")
            lan.dhcpEnabled -> tr("Attivo", "On")
            else -> tr("Disattivato", "Off")
        },
    ) {
        if (lan == null) {
            Text(
                tr(
                    "Impostazioni LAN non leggibili: il server DHCP non è modificabile da qui.",
                    "LAN settings unavailable: the DHCP server cannot be changed here.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle(
                label = tr("Server DHCP principale", "Main DHCP server"),
                checked = lan.dhcpEnabled,
                enabled = !state.lanLoading,
                onChange = { checked -> viewModel.setDhcp(checked, lan.guestDhcpEnabled) },
            )
            if (lan.raw.containsKey("LanDHCP_guest")) {
                AdvToggle(
                    label = tr("Server DHCP ospiti", "Guest DHCP server"),
                    checked = lan.guestDhcpEnabled,
                    enabled = !state.lanLoading,
                    onChange = { checked -> viewModel.setDhcp(lan.dhcpEnabled, checked) },
                )
            }
            Text(
                tr(
                    "Sulla seconda Station il DHCP va spento; sulla prima lascialo attivo. Se il firmware non applica la modifica, l'app lo segnala.",
                    "Turn DHCP off on the second Station; leave it on for the first. If the firmware ignores the change, the app reports it.",
                ),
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
    ExpandableSectionCard(
        "LED",
        when {
            energy == null -> tr("Lettura in corso", "Loading")
            energy.ledSavingEnabled -> tr("Risparmio energetico LED", "LED power saving")
            else -> tr("LED normali", "Normal LEDs")
        },
    ) {
        if (energy == null) {
            Text(
                tr("Impostazioni energia non leggibili.", "Power settings unavailable."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle(
                label = tr("Risparmio energetico LED", "LED power saving"),
                checked = energy.ledSavingEnabled,
                enabled = !state.energyLoading,
                onChange = { checked -> viewModel.setLedSaving(checked) },
            )
            Text(
                tr(
                    "Attivo: spegne i LED fissi; restano accesi Power e i LED lampeggianti.",
                    "On: turns off steady LEDs; Power and blinking LEDs stay on.",
                ),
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

    ExpandableSectionCard(
        "DNS",
        when {
            dns == null -> tr("Lettura in corso", "Loading")
            auto -> tr("Automatico", "Automatic")
            else -> tr("Manuale", "Manual")
        },
    ) {
        if (dns == null) {
            Text(
                tr(
                    "La Station non ha restituito i DNS manuali. Puoi comunque vedere i DNS in uso nella card Internet.",
                    "The Station did not return manual DNS. You can still see the DNS in use in the Internet card.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle(
                tr("Configurazione automatica (dal provider)", "Automatic configuration (from provider)"),
                auto,
            ) { auto = it }
            if (!auto) {
                AdvToggle(tr("Applica a tutti i dispositivi", "Apply to all devices"), configureAll) {
                    configureAll = it
                }
                if (configureAll) {
                    AdvField(tr("DNS IPv4 primario", "Primary IPv4 DNS"), ip4Primary, { ip4Primary = it })
                    AdvField(
                        tr("DNS IPv4 secondario (opzionale)", "Secondary IPv4 DNS (optional)"),
                        ip4Secondary,
                        { ip4Secondary = it },
                    )
                    AdvField(tr("DNS IPv6 primario (opzionale)", "Primary IPv6 DNS (optional)"), ip6Primary, {
                        ip6Primary = it
                    })
                    AdvField(
                        tr("DNS IPv6 secondario (opzionale)", "Secondary IPv6 DNS (optional)"),
                        ip6Secondary,
                        { ip6Secondary = it },
                    )
                }
            }
            Button(
                onClick = {
                    viewModel.saveDns(auto, configureAll, ip4Primary, ip4Secondary, ip6Primary, ip6Secondary)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.dnsLoading,
            ) {
                Text(
                    if (state.dnsLoading) {
                        tr("Salvataggio...", "Saving...")
                    } else {
                        tr("Salva DNS", "Save DNS")
                    },
                )
            }
            Text(
                tr(
                    "Un DNS sbagliato fa perdere internet a tutti i dispositivi. Se non sei sicuro, lascia automatico.",
                    "Wrong DNS makes every device lose internet. If unsure, leave it automatic.",
                ),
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

    ExpandableSectionCard(
        "DynDNS",
        if (ddns?.enabled == true) tr("Attivo", "On") else tr("Disattivato", "Off"),
    ) {
        if (ddns == null) {
            Text(
                tr(
                    "Impostazioni non leggibili. Ricarica la scheda Rete per riprovare.",
                    "Settings unavailable. Reload the Network tab to try again.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle(tr("DynDNS attivo", "DynDNS on"), enabled) { enabled = it }
            ChoiceField(
                label = "Provider",
                value = provider,
                options = DynDnsSettings.PROVIDERS.map { it to it },
                onSelect = { provider = it },
            )
            AdvField(tr("Dominio", "Domain"), domain, { domain = it })
            AdvField("Account", account, { account = it })
            AdvField("Password", password, { password = it }, password = true)
            if (ddns.status.isNotBlank()) {
                Text(
                    tr("Stato: ${ddns.status}", "Status: ${ddns.status}"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = { viewModel.saveDynDns(enabled, provider, domain, account, password) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.dyndnsLoading,
            ) {
                Text(
                    if (state.dyndnsLoading) {
                        tr("Salvataggio...", "Saving...")
                    } else {
                        tr("Salva DynDNS", "Save DynDNS")
                    },
                )
            }
            Text(
                tr(
                    "Le credenziali del provider restano nella Station. Servono solo se hai un dominio dinamico.",
                    "Provider credentials stay in the Station. They are only needed for a dynamic domain.",
                ),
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

    ExpandableSectionCard(
        "Wake-on-LAN",
        if (enabled) tr("Attivo", "On") else tr("Disattivato", "Off"),
    ) {
        AdvToggle(tr("Abilita Wake-on-LAN", "Enable Wake-on-LAN"), enabled) { enabled = it }
        if (enabled) {
            AdvField(tr("Porta pubblica", "Public port"), publicPort, { publicPort = it }, numeric = true)
            AdvField(tr("Porta LAN", "LAN port"), lanPort, { lanPort = it }, numeric = true)
        }
        Button(
            onClick = { viewModel.saveWol(enabled, publicPort, lanPort) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.wolLoading,
        ) {
            Text(
                if (state.wolLoading) {
                    tr("Salvataggio...", "Saving...")
                } else {
                    tr("Salva Wake-on-LAN", "Save Wake-on-LAN")
                },
            )
        }
        Text(
            tr(
                "Il dispositivo da accendere deve supportare il Wake-on-LAN e restare collegato via cavo.",
                "The device to wake must support Wake-on-LAN and stay connected by cable.",
            ),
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

    ExpandableSectionCard(
        tr("DMZ (host esposto)", "DMZ (exposed host)"),
        if (enabled) tr("Attiva", "On") else tr("Disattivata", "Off"),
    ) {
        if (dmz.publicIp.isNotBlank()) {
            Text(
                tr("IP pubblico: ${dmz.publicIp}", "Public IP: ${dmz.publicIp}"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AdvToggle(tr("Esponi un dispositivo in DMZ", "Expose a device in DMZ"), enabled) { enabled = it }
        AdvField(tr("IP locale del dispositivo", "Device local IP"), ip, { ip = it })
        Button(
            onClick = { viewModel.saveDmz(enabled, ip) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.dmzLoading,
        ) {
            Text(
                if (state.dmzLoading) {
                    tr("Salvataggio...", "Saving...")
                } else {
                    tr("Salva DMZ", "Save DMZ")
                },
            )
        }
        Text(
            tr(
                "La DMZ apre tutte le porte verso un solo dispositivo: usala solo se il dispositivo ha un IP fisso e sai cosa stai facendo.",
                "DMZ opens every port to a single device: use it only if that device has a fixed IP and you know what you are doing.",
            ),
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

    ExpandableSectionCard(
        tr("Protezione DoS", "DoS protection"),
        if (current?.enabled == true) tr("Attiva", "On") else tr("Disattivata", "Off"),
    ) {
        if (current == null) {
            Text(
                tr("Lettura in corso.", "Loading."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AdvToggle(tr("Protezione DoS", "DoS protection"), current.enabled) { checked ->
                dos = current.copy(enabled = checked)
            }
            if (current.enabled) {
                TextButton(onClick = { showDetails = !showDetails }) {
                    Text(
                        if (showDetails) {
                            tr(
                                "Nascondi le ${current.rules.size} protezioni",
                                "Hide the ${current.rules.size} protections",
                            )
                        } else {
                            tr(
                                "Mostra le ${current.rules.size} protezioni",
                                "Show the ${current.rules.size} protections",
                            )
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
                Text(tr("Salva protezione DoS", "Save DoS protection"))
            }
            Text(
                tr(
                    "Le soglie sono il numero di pacchetti al secondo oltre il quale scatta la protezione.",
                    "Thresholds are the packets per second that trigger the protection.",
                ),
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
                label = { Text(tr("Soglia (pps)", "Threshold (pps)")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}


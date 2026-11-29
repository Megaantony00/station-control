package it.remake.station.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import it.remake.station.WebUIActivity
import it.remake.station.data.HomeDevice
import it.remake.station.data.WifiBand
import it.remake.station.data.WifiScheduleRule
import it.remake.station.data.WifiGeneral
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiScreen(state: UiState, viewModel: StationViewModel, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { viewModel.loadWifi() }
    val wifi = state.wifi
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var band5 by remember { mutableStateOf(false) }
    var pickDevice by remember { mutableStateOf(false) }
    var addSchedule by remember { mutableStateOf(false) }
    var editSchedule by remember { mutableStateOf<Pair<Int, WifiScheduleRule>?>(null) }

    PullToRefreshBox(
        isRefreshing = state.wifiLoading,
        onRefresh = { viewModel.loadWifi() },
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .pointerInput(Unit) {
                    detectTapGestures {
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }
                }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        if (state.wifiError != null) {
            OfflineBlock(
                error = state.wifiError,
                onRetry = { viewModel.loadWifi() },
                showRemoteHint = state.settings.remoteHost.isBlank(),
            )
            return@Column
        }

        if (wifi == null) {
            SectionCard("Wi-Fi", "Lettura delle impostazioni in corso…") {
                Text(
                    state.message ?: "Se resta così, la Station non ha risposto.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(onClick = viewModel::loadWifi, modifier = Modifier.fillMaxWidth()) {
                    Text("Ricarica")
                }
            }
            return@Column
        }

        SectionCard(
            title = "",
            titleContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Wi-Fi principale · ",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (band5) "5 GHz" else "2.4 GHz",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { band5 = !band5 },
                    )
                }
            },
            subtitle = (if (band5) wifi.b5 else wifi.b24).protection.ifBlank { null }?.uppercase(),
        ) {
            BandEditor(
                band = if (band5) wifi.b5 else wifi.b24,
                reloadKey = state.wifiVersion,
                onSave = { ssid, pass, on, broadcast ->
                    if (band5) {
                        viewModel.saveWifi(wifi.withMain5(ssid, pass, on, broadcast))
                    } else {
                        viewModel.saveWifi(wifi.withMain(ssid, pass, on, broadcast))
                    }
                },
            )
        }

        SectionCard("Wi-Fi ospiti") {
            BandEditor(
                band = wifi.guest,
                reloadKey = state.wifiVersion,
                onSave = { ssid, pass, on, _ ->
                    viewModel.saveWifi(wifi.withGuest(ssid, pass, on))
                },
            )
        }

        WpsCard(state, viewModel)
        WifiChannelCard(state, viewModel)

        SectionCard("Band steering", "Stesso nome per 2.4 e 5 GHz") {
            val band = state.band
            if (band == null) {
                Text("Lettura in corso.", style = MaterialTheme.typography.bodySmall)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (band.enabled) "Attivo" else "Spento",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = band.enabled,
                        onCheckedChange = { viewModel.setBandSteering(it) },
                        enabled = !state.bandLoading,
                    )
                }
                Text(
                    "La Station sceglie da sola la banda migliore per ogni dispositivo. " +
                        "Ha effetto solo se 2.4 e 5 GHz hanno lo stesso nome.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (wifi.b24.ssid.isNotBlank() && wifi.b5.ssid.isNotBlank() &&
                    wifi.b24.ssid != wifi.b5.ssid
                ) {
                    Text(
                        "I due nomi sono diversi: il band steering non ha effetto finche' non li allinei.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                HorizontalDivider(Modifier.padding(vertical = 6.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "Escludi dispositivi dal band steering",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = band.macEnabled,
                        onCheckedChange = { viewModel.setBandExclusions(it) },
                        enabled = !state.bandLoading && band.enabled,
                    )
                }
                if (band.macEnabled) {
                    if (band.devices.isEmpty()) {
                        Text(
                            "Nessun dispositivo escluso.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    band.devices.forEach { device ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(device.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    device.mac,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { viewModel.removeBandDevice(device.mac) }) {
                                Text("Rimuovi")
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { pickDevice = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.bandLoading,
                    ) { Text("Aggiungi dispositivo") }
                }
            }
        }

        SectionCard("Programmazione Wi-Fi", "Orari di accensione") {
            val schedule = state.schedule
            if (schedule == null) {
                Text("Lettura in corso.", style = MaterialTheme.typography.bodySmall)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (schedule.enabled) "Attiva" else "Spenta",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = schedule.enabled,
                        onCheckedChange = { viewModel.setScheduleEnabled(it) },
                        enabled = !state.scheduleLoading,
                    )
                }
                if (schedule.rules.isEmpty()) {
                    Text(
                        "Nessuna fascia: aggiungine una per spegnere il Wi-Fi a orari fissi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                schedule.rules.forEachIndexed { index, rule ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                (rule.name.ifBlank { "Fascia" }) + " · " + rule.dayLabel,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                "${rule.from} - ${rule.to}" +
                                    if (!rule.enabled) " · disattivata" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { editSchedule = index to rule },
                            enabled = !state.scheduleLoading,
                        ) { Text("Modifica") }
                        TextButton(
                            onClick = { viewModel.removeScheduleRule(index) },
                            enabled = !state.scheduleLoading,
                        ) { Text("Elimina") }
                    }
                }
                OutlinedButton(
                    onClick = { addSchedule = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.scheduleLoading,
                ) { Text("Aggiungi fascia") }
            }
        }
        SectionCard("Nota") {
            Text(
                "Il salvataggio riavvia la rete Wi-Fi: i dispositivi si riconnettono da soli in pochi secondi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        }
    }

    if (pickDevice) {
        val connected = state.snapshot?.overview?.devices.orEmpty()
            .filter { device ->
                device.mac != null &&
                    state.band?.devices?.none { it.mac.equals(device.mac, ignoreCase = true) } == true
            }
        AlertDialog(
            onDismissRequest = { pickDevice = false },
            title = { Text("Dispositivi connessi") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (connected.isEmpty()) {
                        Text(
                            "Nessun dispositivo disponibile. Apri la Home per aggiornare l'elenco.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    connected.forEach { device ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val mac = device.mac
                                    if (mac != null) {
                                        viewModel.addBandDevice(device.name ?: mac, mac)
                                    }
                                    pickDevice = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(device.name ?: "Dispositivo", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    device.mac ?: "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickDevice = false }) { Text("Chiudi") }
            },
        )
    }

    if (addSchedule) {
        ScheduleDialog(
            onDismiss = { addSchedule = false },
            onSave = { rule ->
                viewModel.addScheduleRule(rule)
                addSchedule = false
            },
        )
    }

    editSchedule?.let { (index, rule) ->
        ScheduleDialog(
            initial = rule,
            onDismiss = { editSchedule = null },
            onSave = { updated ->
                viewModel.updateScheduleRule(index, updated)
                editSchedule = null
            },
        )
    }
}

@Composable
private fun BandEditor(
    band: WifiBand,
    reloadKey: Int,
    onSave: (ssid: String, password: String, enabled: Boolean, broadcast: Boolean) -> Unit,
) {
    var ssid by remember(band.ssid, reloadKey) { mutableStateOf(band.ssid) }
    var password by remember(band.password, reloadKey) { mutableStateOf(band.password) }
    var enabled by remember(band.enabled, reloadKey) { mutableStateOf(band.enabled) }
    var broadcast by remember(band.broadcast, reloadKey) { mutableStateOf(band.broadcast) }
    var visible by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = ssid,
        onValueChange = { ssid = it },
        label = { Text("Nome rete (SSID)") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text("Password") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        trailingIcon = {
            TextButton(onClick = { visible = !visible }) {
                Text(if (visible) "Nascondi" else "Mostra")
            }
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Rete attiva", style = MaterialTheme.typography.bodyMedium)
        Switch(checked = enabled, onCheckedChange = { enabled = it })
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Nome visibile", style = MaterialTheme.typography.bodyMedium)
        Switch(checked = broadcast, onCheckedChange = { broadcast = it })
    }
    Button(
        onClick = { onSave(ssid.trim(), password, enabled, broadcast) },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Salva") }
}








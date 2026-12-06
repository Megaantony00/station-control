package it.remake.station.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import it.remake.station.ui.ExpandableSectionCard
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState
import it.remake.station.ui.tr
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiScreen(state: UiState, viewModel: StationViewModel, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { viewModel.loadWifi() }
    val wifi = state.wifi
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    var band5 by rememberSaveable { mutableStateOf(false) }
    val cardFlip = remember { Animatable(0f) }
    var pickDevice by remember { mutableStateOf(false) }
    var addSchedule by remember { mutableStateOf(false) }
    var editSchedule by remember { mutableStateOf<Pair<Int, WifiScheduleRule>?>(null) }

    fun switchBand() {
        if (cardFlip.isRunning) return
        scope.launch {
            // Mezzo giro in uscita, cambio contenuto, mezzo giro in entrata:
            // il testo resta leggibile e non appare mai specchiato.
            cardFlip.animateTo(90f, tween(220, easing = FastOutSlowInEasing))
            band5 = !band5
            cardFlip.snapTo(-90f)
            cardFlip.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
        }
    }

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
            SectionCard("Wi-Fi", tr("Lettura delle impostazioni in corso…", "Loading settings…")) {
                Text(
                    state.message ?: tr(
                        "Se resta così, la Station non ha risposto.",
                        "If this persists, the Station did not respond.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(onClick = viewModel::loadWifi, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("Ricarica", "Reload"))
                }
            }
            return@Column
        }

        SectionCard(
            title = "",
            titleContent = {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !cardFlip.isRunning) { switchBand() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            tr("Wi-Fi principale", "Main Wi-Fi"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (band5) "5 GHz" else "2.4 GHz",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        tr("⇄  Cambia", "⇄  Switch"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            subtitle = (if (band5) wifi.b5 else wifi.b24).protection.ifBlank { null }?.uppercase(),
            modifier = Modifier.graphicsLayer {
                rotationY = cardFlip.value
                cameraDistance = 20f * density
                transformOrigin = TransformOrigin.Center
            },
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

        SectionCard(tr("Wi-Fi ospiti", "Guest Wi-Fi")) {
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

        ExpandableSectionCard(
            tr("Band steering", "Band steering"),
            tr("Stesso nome per 2.4 e 5 GHz", "Same name for 2.4 and 5 GHz"),
        ) {
            val band = state.band
            if (band == null) {
                Text(tr("Lettura in corso.", "Loading."), style = MaterialTheme.typography.bodySmall)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (band.enabled) tr("Attivo", "On") else tr("Spento", "Off"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = band.enabled,
                        onCheckedChange = { viewModel.setBandSteering(it) },
                        enabled = !state.bandLoading,
                    )
                }
                Text(
                    tr(
                        "La Station sceglie da sola la banda migliore per ogni dispositivo. " +
                            "Ha effetto solo se 2.4 e 5 GHz hanno lo stesso nome.",
                        "The Station picks the best band for each device. " +
                            "It only works when 2.4 and 5 GHz share the same name.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (wifi.b24.ssid.isNotBlank() && wifi.b5.ssid.isNotBlank() &&
                    wifi.b24.ssid != wifi.b5.ssid
                ) {
                    Text(
                        tr(
                            "I due nomi sono diversi: il band steering non ha effetto finche' non li allinei.",
                            "The two names differ: band steering has no effect until you align them.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                HorizontalDivider(Modifier.padding(vertical = 6.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        tr("Escludi dispositivi dal band steering", "Exclude devices from band steering"),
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
                            tr("Nessun dispositivo escluso.", "No excluded devices."),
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
                                Text(tr("Rimuovi", "Remove"))
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { pickDevice = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.bandLoading,
                    ) { Text(tr("Aggiungi dispositivo", "Add device")) }
                }
            }
        }

        ExpandableSectionCard(
            tr("Programmazione Wi-Fi", "Wi-Fi schedule"),
            tr("Orari di accensione", "On/off times"),
        ) {
            val schedule = state.schedule
            if (schedule == null) {
                Text(tr("Lettura in corso.", "Loading."), style = MaterialTheme.typography.bodySmall)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (schedule.enabled) tr("Attiva", "On") else tr("Spenta", "Off"),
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
                        tr(
                            "Nessuna fascia: aggiungine una per spegnere il Wi-Fi a orari fissi.",
                            "No time slots: add one to turn Wi-Fi off at fixed times.",
                        ),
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
                                (rule.name.ifBlank { tr("Fascia", "Slot") }) + " · " + rule.dayLabel,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                "${rule.from} - ${rule.to}" +
                                    if (!rule.enabled) tr(" · disattivata", " · disabled") else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { editSchedule = index to rule },
                            enabled = !state.scheduleLoading,
                        ) { Text(tr("Modifica", "Edit")) }
                        TextButton(
                            onClick = { viewModel.removeScheduleRule(index) },
                            enabled = !state.scheduleLoading,
                        ) { Text(tr("Elimina", "Delete")) }
                    }
                }
                OutlinedButton(
                    onClick = { addSchedule = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.scheduleLoading,
                ) { Text(tr("Aggiungi fascia", "Add slot")) }
            }
        }
        SectionCard(tr("Nota", "Note")) {
            Text(
                tr(
                    "Il salvataggio riavvia la rete Wi-Fi: i dispositivi si riconnettono da soli in pochi secondi.",
                    "Saving restarts the Wi-Fi network: devices reconnect by themselves within seconds.",
                ),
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
            title = { Text(tr("Dispositivi connessi", "Connected devices")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (connected.isEmpty()) {
                        Text(
                            tr(
                                "Nessun dispositivo disponibile. Apri la Home per aggiornare l'elenco.",
                                "No devices available. Open Home to refresh the list.",
                            ),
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
                                Text(
                                    device.name ?: tr("Dispositivo", "Device"),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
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
                TextButton(onClick = { pickDevice = false }) { Text(tr("Chiudi", "Close")) }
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
        label = { Text(tr("Nome rete (SSID)", "Network name (SSID)")) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text(tr("Password", "Password")) },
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
                Text(if (visible) tr("Nascondi", "Hide") else tr("Mostra", "Show"))
            }
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(tr("Rete attiva", "Network on"), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = enabled, onCheckedChange = { enabled = it })
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(tr("Nome visibile", "Visible name"), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = broadcast, onCheckedChange = { broadcast = it })
    }
    Button(
        onClick = { onSave(ssid.trim(), password, enabled, broadcast) },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(tr("Salva", "Save")) }
}








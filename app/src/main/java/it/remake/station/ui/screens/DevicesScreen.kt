package it.remake.station.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import it.remake.station.data.AppLocale
import it.remake.station.data.DEVICE_TYPES
import it.remake.station.data.HomeDevice
import it.remake.station.data.StationDevice
import it.remake.station.data.connectionLabel
import it.remake.station.data.normalizeKind
import it.remake.station.data.typeEmoji
import it.remake.station.data.typeLabel
import it.remake.station.ui.StatusDot
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState
import it.remake.station.ui.tr
import kotlinx.coroutines.delay

/** Chiave stabile del dispositivo: MAC se c'è, altrimenti IP. */
private fun keyOf(device: HomeDevice): String? =
    (device.mac ?: device.ip)?.uppercase()?.takeIf { it.isNotBlank() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    state: UiState,
    viewModel: StationViewModel,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
) {
    val overview = state.snapshot?.overview
    if (overview == null) {
        OfflineBlock(
            error = state.snapshot?.error,
            onRetry = { viewModel.refresh(manual = true) },
            modifier = Modifier.padding(16.dp),
            showRemoteHint = state.settings.remoteHost.isBlank(),
        )
        return
    }
    var query by remember { mutableStateOf("") }
    var lanView by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var selected by remember { mutableStateOf<StationDevice?>(null) }

    fun displayName(device: HomeDevice): String =
        keyOf(device)?.let { state.aliases[it] } ?: device.name
            ?: AppLocale.t("Dispositivo sconosciuto", "Unknown device")

    fun displayKind(device: HomeDevice): String? =
        keyOf(device)?.let { state.kinds[it] } ?: device.kind

    val stationDevices = if (lanView) {
        state.lanDevices
    } else {
        overview.devices.map { StationDevice(state.activeProfile?.name ?: "", it) }
    }
    val entries = stationDevices
        .filter { entry ->
            val device = entry.device
            query.isBlank() ||
                displayName(device).contains(query, true) ||
                device.ip?.contains(query) == true ||
                device.mac?.contains(query, true) == true ||
                (lanView && entry.station.contains(query, true))
        }
        .sortedWith(
            compareByDescending<StationDevice> { it.device.online }
                .thenBy { displayName(it.device).lowercase() },
        )

    // Polling lento (60 s) solo con "Tutta la LAN" visibile e app in primo piano.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lanView, isVisible, lifecycleOwner) {
        if (!lanView || !isVisible) return@LaunchedEffect
        while (true) {
            delay(60_000)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                viewModel.refreshOtherStations()
            }
        }
    }

    LaunchedEffect(Unit) { viewModel.refreshMacFilter() }

    PullToRefreshBox(
        isRefreshing = state.showProgress,
        onRefresh = {
            viewModel.refresh(manual = true)
            if (lanView) viewModel.refreshOtherStations(force = true)
        },
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures {
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }
                },
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(tr("Cerca per nome, IP o MAC", "Search by name, IP or MAC")) },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                singleLine = true,
            )
            if (state.multiStation && state.profiles.size > 1) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = !lanView,
                        onClick = { lanView = false },
                        label = { Text(tr("Questa Station", "This Station")) },
                    )
                    FilterChip(
                        selected = lanView,
                        onClick = {
                            lanView = true
                            viewModel.refreshOtherStations(force = true)
                        },
                        label = { Text(tr("Tutta la LAN", "Whole LAN")) },
                    )
                }
            }
            Text(
                tr(
                    "${entries.count { it.device.online }} online su ${entries.size}",
                    "${entries.count { it.device.online }} online of ${entries.size}",
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            if (lanView && state.lanDevices.isEmpty()) {
                Text(
                    tr(
                        "Nessun dato dalle altre Station: riprova tra poco",
                        "No data from the other Stations: try again shortly",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            LazyColumn {
                items(
                    entries,
                    key = { entry ->
                        keyOf(entry.device) ?: entry.device.name ?: entry.station
                    },
                ) { entry ->
                    val device = entry.device
                    DeviceRow(
                        name = displayName(device),
                        kind = displayKind(device),
                        device = device,
                        station = entry.station.takeIf { lanView },
                        blocked = state.blockedMacs.contains(device.mac?.uppercase()),
                        onClick = { selected = entry },
                        onLongClick = { selected = entry },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    selected?.let { entry ->
        val device = entry.device
        DeviceSheet(
            device = device,
            name = displayName(device),
            alias = keyOf(device)?.let { state.aliases[it] },
            kind = displayKind(device),
            blocked = state.blockedMacs.contains(device.mac?.uppercase()),
            onRename = { newName -> keyOf(device)?.let { viewModel.renameDevice(it, newName) } },
            onKind = { newKind -> keyOf(device)?.let { viewModel.setDeviceKind(it, newKind) } },
            onBlock = {
                device.mac?.let { viewModel.setBlocked(it, displayName(device), true) }
                selected = null
            },
            onUnblock = {
                device.mac?.let { viewModel.setBlocked(it, displayName(device), false) }
                selected = null
            },
            onClose = { selected = null },
        )
    }
}

@Composable
private fun DeviceSheet(
    device: HomeDevice,
    name: String,
    alias: String?,
    kind: String?,
    blocked: Boolean,
    onRename: (String) -> Unit,
    onKind: (String) -> Unit,
    onBlock: () -> Unit,
    onUnblock: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var draft by remember(device.mac, device.ip) { mutableStateOf(alias.orEmpty()) }
    var currentKind by remember(device.mac, device.ip, kind) { mutableStateOf(normalizeKind(kind)) }
    var copied by remember { mutableStateOf<String?>(null) }

    fun copy(label: String, value: String?) {
        if (value.isNullOrBlank()) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        copied = label
    }

    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        typeEmoji(currentKind),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                    Text(
                        name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                val connection = connectionLabel(device.band, device.connection)
                val connectionTitle = tr("Connessione", "Connection")
                val typeLabelText = tr("Tipo", "Type")
                CopyLine("IP", device.ip) { copy("IP", device.ip) }
                CopyLine("MAC", device.mac) { copy("MAC", device.mac) }
                CopyLine("IPv6", device.ipv6) { copy("IPv6", device.ipv6) }
                CopyLine(connectionTitle, connection) { copy(connectionTitle, connection) }
                CopyLine(typeLabelText, typeLabel(currentKind)) {
                    copy(typeLabelText, typeLabel(currentKind))
                }

                Text(
                    if (device.online) "online" else "offline",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (blocked) {
                    Text(
                        tr("Bloccato dal filtro MAC", "Blocked by MAC filter"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                copied?.let {
                    Text(
                        tr("$it copiato", "$it copied"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                HorizontalDivider(Modifier.padding(vertical = 2.dp))

                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(tr("Nome personalizzato", "Custom name")) },
                    placeholder = { Text(device.name ?: tr("nome della Station", "Station name")) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                )
                TextButton(
                    onClick = { draft = "" },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.height(28.dp),
                ) { Text(tr("Ripristina nome della Station", "Restore Station name"), fontSize = 12.sp) }

                Text(
                    tr("Tipo di dispositivo", "Device type"),
                    style = MaterialTheme.typography.labelSmall,
                )
                Box {
                    var kindMenu by remember { mutableStateOf(false) }
                    OutlinedButton(
                        onClick = { kindMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "${typeEmoji(currentKind)}  ${
                                typeLabel(currentKind) ?: tr("non specificato", "not specified")
                            }",
                        )
                    }
                    DropdownMenu(
                        expanded = kindMenu,
                        onDismissRequest = { kindMenu = false },
                    ) {
                        DEVICE_TYPES.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("${option.emoji}  ${typeLabel(option.id) ?: option.label}") },
                                onClick = {
                                    currentKind = option.id
                                    onKind(option.id)
                                    kindMenu = false
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.padding(2.dp))

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = if (blocked) onUnblock else onBlock,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = androidx.compose.ui.graphics.Color(0xFFC62828),
                            contentColor = androidx.compose.ui.graphics.Color.White,
                        ),
                    ) {
                        Text(if (blocked) tr("Sblocca", "Unblock") else tr("Blocca", "Block"))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            onRename(draft)
                            onClose()
                        },
                    ) { Text(tr("Salva", "Save")) }
                }
            }
        }
    }
}

@Composable
private fun CopyLine(label: String, value: String?, onCopy: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(46.dp),
        )
        Text(value ?: "-", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        if (!value.isNullOrBlank()) {
            TextButton(
                onClick = onCopy,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.height(28.dp),
            ) { Text(tr("Copia", "Copy"), fontSize = 12.sp) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeviceRow(
    name: String,
    kind: String?,
    device: HomeDevice,
    station: String? = null,
    blocked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            typeEmoji(kind),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.clearAndSetSemantics {},
        )
        StatusDot(device.online && !blocked)
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                listOfNotNull(
                    device.ip,
                    connectionLabel(device.band, device.connection),
                    typeLabel(kind),
                    device.mac?.takeIf { device.name.isNullOrBlank() },
                    station?.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (blocked) {
            Text(
                tr("bloccato", "blocked"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (!device.online) {
            Text(
                "offline",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}





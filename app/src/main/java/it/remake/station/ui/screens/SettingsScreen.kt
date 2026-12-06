package it.remake.station.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import it.remake.station.data.AppLocale
import it.remake.station.data.LanguageMode
import it.remake.station.data.RouterSettings
import it.remake.station.data.StationProfile
import it.remake.station.data.ThemeMode
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState
import it.remake.station.ui.tr

@Composable
fun SettingsScreen(state: UiState, viewModel: StationViewModel, modifier: Modifier = Modifier) {
    var host by remember(state.settings.host) { mutableStateOf(state.settings.host) }
    var remoteHost by remember(state.settings.remoteHost) { mutableStateOf(state.settings.remoteHost) }
    var username by remember(state.settings.username) { mutableStateOf(state.settings.username) }
    var password by remember(state.settings.password) { mutableStateOf(state.settings.password) }
    var visible by remember { mutableStateOf(false) }
    var updateUrl by remember(state.settings.updateUrl) { mutableStateOf(state.settings.updateUrl) }
    var editProfile by remember { mutableStateOf<StationProfile?>(null) }
    var editIsNew by remember { mutableStateOf(false) }
    var deleteProfile by remember { mutableStateOf<StationProfile?>(null) }
    var addHostDialog by remember { mutableStateOf(false) }
    var exportFullPasswordDialog by remember { mutableStateOf(false) }
    var pendingFullExportPassword by remember { mutableStateOf<String?>(null) }
    var importFullPasswordDialog by remember { mutableStateOf(false) }
    var pendingImportText by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val installedVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
    }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val exportBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(viewModel.exportBackup().toByteArray(Charsets.UTF_8))
                }
            }.onFailure {
                viewModel.postMessage(
                    AppLocale.t("Esportazione non riuscita: ${it.message}", "Export failed: ${it.message}"),
                )
            }
        }
    }
    val importBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: ""
            }.getOrDefault("")
            viewModel.importBackup(text)
        }
    }

    val exportFullBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val pwd = pendingFullExportPassword
        pendingFullExportPassword = null
        if (uri != null && pwd != null) {
            viewModel.exportFullBackup(pwd)
                .onSuccess { text ->
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            output.write(text.toByteArray(Charsets.UTF_8))
                        }
                    }.onFailure {
                        viewModel.postMessage(
                            AppLocale.t(
                                "Esportazione non riuscita: ${it.message}",
                                "Export failed: ${it.message}",
                            ),
                        )
                    }
                }
                .onFailure {
                    viewModel.postMessage(
                        it.message ?: AppLocale.t("Esportazione non riuscita", "Export failed"),
                    )
                }
        }
    }
    val importFullBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: ""
            }.getOrDefault("")
            if (text.isBlank()) {
                viewModel.postMessage(
                    AppLocale.t("Il file selezionato è vuoto", "The selected file is empty"),
                )
            } else {
                pendingImportText = text
                importFullPasswordDialog = true
            }
        }
    }

    // Installer di sistema: appare la conferma di Android, l'utente decide.
    LaunchedEffect(state.updateFile) {
        val file = state.updateFile ?: return@LaunchedEffect
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        viewModel.clearUpdateFile()
    }

    Column(
        modifier = modifier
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
        SectionCard(
            "Router",
            if (state.multiStation) {
                tr(
                    "Stazione attiva: ${state.activeProfile?.name ?: state.settings.host}",
                    "Active station: ${state.activeProfile?.name ?: state.settings.host}",
                )
            } else {
                tr("Indirizzo della Station sulla rete locale", "Station address on the local network")
            },
        ) {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text("URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            HostChips(
                currentHost = host,
                customHosts = state.customHosts,
                onSelect = { host = it },
                onAdd = { addHostDialog = true },
            )
            OutlinedTextField(
                value = remoteHost,
                onValueChange = { remoteHost = it },
                label = { Text(tr("URL da fuori casa (opzionale)", "Remote URL (optional)")) },
                placeholder = { Text("http://100.x.y.z  or  https://name.ddns.net") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }

        SectionCard(
            tr("Accesso", "Access"),
            if (state.multiStation) {
                tr("Credenziali della stazione attiva", "Active station credentials")
            } else {
                tr(
                    "Le stesse credenziali della pagina web del modem",
                    "Same credentials as the modem web page",
                )
            },
        ) {
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text(tr("Utente", "Username")) },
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
                        Text(if (visible) tr("Nascondi", "Hide") else tr("Mostra", "Show"))
                    }
                },
            )
            Button(
                onClick = {
                    viewModel.saveSettings(
                        RouterSettings(
                            host = host.trim().ifBlank { RouterSettings.DEFAULT_HOST },
                            remoteHost = remoteHost.trim(),
                            username = username.trim().ifBlank { RouterSettings.DEFAULT_USER },
                            password = password,
                            demo = false,
                            mode = state.settings.mode,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Salva e verifica", "Save and verify")) }
        }

        SectionCard(
            tr("Più Station", "Multiple Stations"),
            if (state.multiStation) {
                if (state.profiles.size == 1) {
                    tr("1 profilo", "1 profile")
                } else {
                    tr("${state.profiles.size} profili", "${state.profiles.size} profiles")
                }
            } else {
                tr("Opzionale", "Optional")
            },
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        tr("Gestisci più Station", "Manage multiple Stations"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        tr(
                            "Disattivato di default: serve solo se hai due Station collegate in serie.",
                            "Off by default: only needed if you have two Stations chained together.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.multiStation,
                    onCheckedChange = viewModel::setMultiStation,
                )
            }

            if (state.multiStation) {
                state.profiles.forEach { profile ->
                    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    profile.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    profile.host.removePrefix("http://"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (profile.id == state.activeProfileId) {
                                Text(
                                    tr("In uso", "In use"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (profile.id != state.activeProfileId) {
                                TextButton(onClick = { viewModel.activateProfile(profile.id) }) {
                                    Text(tr("Usa", "Use"))
                                }
                            }
                            TextButton(
                                onClick = {
                                    editIsNew = false
                                    editProfile = profile
                                },
                            ) { Text(tr("Modifica", "Edit")) }
                            if (state.profiles.size > 1) {
                                TextButton(onClick = { deleteProfile = profile }) {
                                    Text(tr("Elimina", "Delete"))
                                }
                            }
                        }
                        androidx.compose.material3.HorizontalDivider()
                    }
                }
                OutlinedButton(
                    onClick = {
                        editIsNew = true
                        editProfile = StationProfile(
                            id = java.util.UUID.randomUUID().toString(),
                            name = "Station ${state.profiles.size + 1}",
                            host = "http://192.168.1.2",
                            username = RouterSettings.DEFAULT_USER,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr("Aggiungi Station", "Add Station")) }
                Text(
                    tr(
                        "Il cambio Station aggiorna host, utente e password usati dall'app. " +
                            "Le credenziali restano cifrate sul dispositivo.",
                        "Switching Station updates the host, username and password used by the app. " +
                            "Credentials stay encrypted on the device.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionCard(tr("Sicurezza app", "App security"), tr("Blocco con impronta", "Fingerprint lock")) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        tr("Chiedi l'impronta all'avvio", "Ask for fingerprint at startup"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        tr(
                            "Vale anche per la versione di release.",
                            "Also available in the release build.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.settings.biometricEnabled,
                    onCheckedChange = viewModel::setBiometricEnabled,
                )
            }
            Text(
                tr(
                    "Se il dispositivo non ha un'impronta registrata, l'app resta accessibile.",
                    "If the device has no fingerprint enrolled, the app remains accessible.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard(tr("Lingua", "Language"), tr("Predefinita: lingua di sistema", "Default: system language")) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LanguageMode.values().forEach { mode ->
                    FilterChip(
                        selected = state.settings.language == mode,
                        onClick = { viewModel.setLanguage(mode) },
                        label = {
                            Text(
                                when (mode) {
                                    LanguageMode.SYSTEM -> tr("Sistema", "System")
                                    LanguageMode.ITALIAN -> "Italiano"
                                    LanguageMode.ENGLISH -> "English"
                                },
                            )
                        },
                    )
                }
            }
            Text(
                tr(
                    "All'avvio l'app usa la lingua del sistema; se non è italiano usa l'inglese.",
                    "At startup the app uses the system language; if it is not Italian, it uses English.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard(tr("Aspetto", "Appearance"), tr("Tema dell'app", "App theme")) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeMode.values().forEach { mode ->
                    FilterChip(
                        selected = state.settings.theme == mode,
                        onClick = { viewModel.setTheme(mode) },
                        label = {
                            Text(
                                when (mode) {
                                    ThemeMode.SYSTEM -> tr("Sistema", "System")
                                    ThemeMode.LIGHT -> tr("Chiaro", "Light")
                                    ThemeMode.DARK -> tr("Scuro", "Dark")
                                },
                            )
                        },
                    )
                }
            }
        }

        SectionCard(
            tr("Aggiornamenti", "Updates"),
            tr("Versione installata: $installedVersion", "Installed version: $installedVersion"),
        ) {
            OutlinedTextField(
                value = updateUrl,
                onValueChange = { updateUrl = it },
                label = { Text(tr("URL del manifest aggiornamenti", "Update manifest URL")) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Button(
                onClick = {
                    viewModel.setUpdateUrl(updateUrl)
                    viewModel.checkUpdates()
                },
                enabled = !state.updateChecking && !state.updateDownloading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (state.updateChecking) {
                        tr("Controllo...", "Checking...")
                    } else {
                        tr("Controlla aggiornamenti", "Check for updates")
                    },
                )
            }
            state.updateError?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.updateInfo?.let { info ->
                Text(
                    tr("Disponibile: ${info.versionName}", "Available: ${info.versionName}"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (info.notes.isNotBlank()) {
                    Text(
                        tr("Novità dalla tua versione", "What's new since your version"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(info.notes, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = viewModel::downloadUpdate,
                    enabled = !state.updateDownloading,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (state.updateDownloading) {
                            "Download..."
                        } else {
                            tr("Scarica e installa", "Download and install")
                        },
                    )
                }
            }
            Text(
                tr(
                    "Manifest JSON: versionCode, versionName, apk, sha256 e releases[] con le note. " +
                        "L'app verifica lo SHA-256 prima di installare e mostra le note cumulative.",
                    "JSON manifest: versionCode, versionName, apk, sha256 and releases[] with notes. " +
                        "The app verifies SHA-256 before installing and shows cumulative notes.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard(
            tr("Backup impostazioni app", "App settings backup"),
            tr("Nomi, tipi e lista bloccata", "Names, types and blocked list"),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { exportBackup.launch("station-control-backup.json") },
                    modifier = Modifier.weight(1f),
                ) { Text(tr("Esporta", "Export")) }
                OutlinedButton(
                    onClick = { importBackup.launch(arrayOf("application/json", "text/plain")) },
                    modifier = Modifier.weight(1f),
                ) { Text(tr("Importa", "Import")) }
            }
            Text(
                tr(
                    "Il file contiene solo le impostazioni dell'app (nomi, tipi, lista bloccata), " +
                        "non le credenziali.",
                    "The file only contains app settings (names, types, blocked list), " +
                        "not credentials.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard(
            tr("Backup completo", "Full backup"),
            tr("Configurazione + credenziali, cifrato", "Configuration + credentials, encrypted"),
        ) {
            Text(
                tr(
                    "Include la Station attiva, i profili multipli, gli URL personalizzati, tema, " +
                        "nomi, tipi e lista bloccata. Il file è protetto da una password scelta da te.",
                    "Includes the active Station, multiple profiles, custom URLs, theme, " +
                        "names, types and blocked list. The file is protected by a password you choose.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { exportFullPasswordDialog = true },
                    modifier = Modifier.weight(1f),
                ) { Text(tr("Esporta tutto", "Export all")) }
                OutlinedButton(
                    onClick = {
                        importFullBackup.launch(arrayOf("application/json", "text/plain"))
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(tr("Importa tutto", "Import all")) }
            }
            Text(
                tr(
                    "Serve per migrare da debug a release senza reinserire host e password. " +
                        "Scegli una password robusta: senza quella il file non è leggibile.",
                    "Use it to migrate from debug to release without re-entering host and password. " +
                        "Choose a strong password: without it the file cannot be read.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard(
            tr("Impostazioni avanzate", "Advanced settings"),
            tr("Wi-Fi, canali, WPS, programmazione, riavvio", "Wi-Fi, channels, WPS, schedule, restart"),
        ) {
            val context = LocalContext.current
            Text(
                tr(
                    "Apre la pagina della Station dentro l'app, con le stesse credenziali. Serve per le " +
                        "impostazioni che il firmware accetta solo dal suo pannello web.",
                    "Opens the Station page inside the app with the same credentials. Use it for " +
                        "settings the firmware only accepts from its web panel.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    context.startActivity(
                        android.content.Intent(context, it.remake.station.WebUIActivity::class.java),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Apri pagina Station", "Open Station page")) }
        }

        SectionCard(
            tr("Come funziona", "How it works"),
            tr("Ricostruito dalla UI web della Station", "Rebuilt from the Station web UI"),
        ) {
            Text(
                tr(
                    "Login su /data/login.json con doppio HMAC-SHA256, poi lettura di /data/overview.json. " +
                        "Nessun dato lascia la rete locale e non serve il pairing con certificato.",
                    "Login on /data/login.json with double HMAC-SHA256, then reads /data/overview.json. " +
                        "No data leaves the local network and certificate pairing is not needed.",
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.snapshot?.error != null) {
                Text(
                    tr(
                        "Ultimo errore: ${state.snapshot.error}",
                        "Last error: ${state.snapshot.error}",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        SectionCard(tr("Note", "Notes")) {
            Text(
                tr(
                    "Project personale: l'app ufficiale Vodafone Station è stata dismessa. " +
                        "Nessun server intermedio, nessuna telemetria.",
                    "Personal project: the official Vodafone Station app was discontinued. " +
                        "No middleman server, no telemetry.",
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (exportFullPasswordDialog) {
        BackupPasswordDialog(
            title = tr("Password del backup", "Backup password"),
            confirmLabel = tr("Esporta", "Export"),
            requireConfirm = true,
            onDismiss = { exportFullPasswordDialog = false },
            onConfirm = { pwd ->
                exportFullPasswordDialog = false
                pendingFullExportPassword = pwd
                exportFullBackup.launch("station-control-config.json")
            },
        )
    }

    if (importFullPasswordDialog) {
        BackupPasswordDialog(
            title = tr("Password del backup", "Backup password"),
            confirmLabel = tr("Importa", "Import"),
            requireConfirm = false,
            onDismiss = {
                importFullPasswordDialog = false
                pendingImportText = null
            },
            onConfirm = { pwd ->
                val text = pendingImportText
                importFullPasswordDialog = false
                pendingImportText = null
                if (text != null) viewModel.importFullBackup(text, pwd)
            },
        )
    }

    if (addHostDialog) {
        AddHostDialog(
            onDismiss = { addHostDialog = false },
            onSave = { raw ->
                viewModel.addCustomHost(raw)?.let { host = it }
            },
        )
    }

    editProfile?.let { profile ->
        StationProfileDialog(
            initial = profile,
            isNew = editIsNew,
            customHosts = state.customHosts,
            onAddCustomHost = { viewModel.addCustomHost(it) },
            onDismiss = { editProfile = null },
            onSave = { updated ->
                viewModel.saveProfile(updated)
                editProfile = null
            },
        )
    }

    deleteProfile?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteProfile = null },
            title = { Text(tr("Eliminare la Station?", "Delete the Station?")) },
            text = { Text(profile.name) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteProfile = null
                        viewModel.deleteProfile(profile.id)
                    },
                ) { Text(tr("Elimina", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { deleteProfile = null }) { Text(tr("Annulla", "Cancel")) }
            },
        )
    }
}

@Composable
private fun StationProfileDialog(
    initial: StationProfile,
    isNew: Boolean,
    customHosts: List<String>,
    onAddCustomHost: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (StationProfile) -> Unit,
) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var host by remember(initial.id) { mutableStateOf(initial.host) }
    var remoteHost by remember(initial.id) { mutableStateOf(initial.remoteHost) }
    var username by remember(initial.id) { mutableStateOf(initial.username) }
    var password by remember(initial.id) { mutableStateOf(initial.password) }
    var showAddHost by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isNew) {
                    tr("Nuova Station", "New Station")
                } else {
                    tr("Modifica Station", "Edit Station")
                },
            )
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AdvField(tr("Nome", "Name"), name, { name = it })
                AdvField("URL", host, { host = it })
                HostChips(
                    currentHost = host,
                    customHosts = customHosts,
                    onSelect = { host = it },
                    onAdd = { showAddHost = true },
                )
                AdvField(tr("URL da fuori casa (opzionale)", "Remote URL (optional)"), remoteHost, {
                    remoteHost = it
                })
                AdvField(tr("Utente", "Username"), username, { username = it })
                AdvField("Password", password, { password = it }, password = true)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim().ifBlank { "Station" },
                            host = host.trim().ifBlank { RouterSettings.DEFAULT_HOST },
                            remoteHost = remoteHost.trim(),
                            username = username.trim().ifBlank { RouterSettings.DEFAULT_USER },
                            password = password,
                        ),
                    )
                },
                enabled = host.isNotBlank(),
            ) { Text(tr("Salva", "Save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Annulla", "Cancel")) }
        },
    )

    if (showAddHost) {
        AddHostDialog(
            onDismiss = { showAddHost = false },
            onSave = { raw ->
                onAddCustomHost(raw)
                host = RouterSettings.normalizeHost(raw)
            },
        )
    }
}

@Composable
private fun BackupPasswordDialog(
    title: String,
    confirmLabel: String,
    requireConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val valid = password.length >= 8 && (!requireConfirm || password == confirm)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                if (requireConfirm) {
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text(tr("Conferma password", "Confirm password")) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                }
                Text(
                    if (requireConfirm) {
                        tr(
                            "Minimo 8 caratteri. La password non viene salvata: serve solo per questo file.",
                            "At least 8 characters. The password is not saved: it only unlocks this file.",
                        )
                    } else {
                        tr(
                            "Inserisci la password scelta quando hai esportato il backup.",
                            "Enter the password you chose when exporting the backup.",
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password) },
                enabled = valid,
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Annulla", "Cancel")) }
        },
    )
}

@Composable
private fun HostChips(
    currentHost: String,
    customHosts: List<String>,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val all = (RouterSettings.KNOWN_HOSTS + customHosts)
        .map { RouterSettings.normalizeHost(it) }
        .filter { it.isNotBlank() }
        .distinct()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        all.forEach { candidate ->
            AssistChip(
                onClick = { onSelect(candidate) },
                label = {
                    Text(
                        candidate.removePrefix("https://").removePrefix("http://"),
                        color = if (candidate == currentHost) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                },
            )
        }
        DashedAddChip(onClick = onAdd)
    }
}

@Composable
private fun DashedAddChip(onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .height(30.dp)
            .width(96.dp)
            .drawBehind {
                val stroke = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(6.dp.toPx(), 4.dp.toPx()),
                    ),
                )
                drawRoundRect(
                    color = outline,
                    style = stroke,
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                )
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "+",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun AddHostDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var value by remember { mutableStateOf("http://") }
    val normalized = RouterSettings.normalizeHost(value)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Aggiungi URL", "Add URL")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(tr("URL della Station", "Station URL")) },
                    placeholder = { Text("http://192.168.1.2") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Text(
                    tr(
                        "Verrà aggiunto come scorciatoia accanto agli URL predefiniti.",
                        "It will be added as a shortcut next to the preset URLs.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (normalized.isNotBlank()) {
                        onSave(normalized)
                        onDismiss()
                    }
                },
                enabled = normalized.isNotBlank(),
            ) { Text(tr("Aggiungi", "Add")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Annulla", "Cancel")) }
        },
    )
}









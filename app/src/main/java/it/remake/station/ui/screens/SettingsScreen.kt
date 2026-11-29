package it.remake.station.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Modifier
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
import it.remake.station.data.RouterSettings
import it.remake.station.data.ThemeMode
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState

@Composable
fun SettingsScreen(state: UiState, viewModel: StationViewModel, modifier: Modifier = Modifier) {
    var host by remember(state.settings.host) { mutableStateOf(state.settings.host) }
    var remoteHost by remember(state.settings.remoteHost) { mutableStateOf(state.settings.remoteHost) }
    var username by remember(state.settings.username) { mutableStateOf(state.settings.username) }
    var password by remember(state.settings.password) { mutableStateOf(state.settings.password) }
    var visible by remember { mutableStateOf(false) }
    var updateUrl by remember(state.settings.updateUrl) { mutableStateOf(state.settings.updateUrl) }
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
            }.onFailure { viewModel.postMessage("Esportazione non riuscita: ${it.message}") }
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
        SectionCard("Router", "Indirizzo della Station sulla rete locale") {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text("URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RouterSettings.KNOWN_HOSTS.forEach { candidate ->
                    AssistChip(
                        onClick = { host = candidate },
                        label = { Text(candidate.removePrefix("http://")) },
                    )
                }
            }
            OutlinedTextField(
                value = remoteHost,
                onValueChange = { remoteHost = it },
                label = { Text("URL da fuori casa (opzionale)") },
                placeholder = { Text("http://100.x.y.z  oppure  https://nome.ddns.net") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }

        SectionCard("Accesso", "Le stesse credenziali della pagina web del modem") {
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Utente") },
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
            ) { Text("Salva e verifica") }
        }

        SectionCard("Aspetto", "Tema dell'app") {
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
                                    ThemeMode.SYSTEM -> "Sistema"
                                    ThemeMode.LIGHT -> "Chiaro"
                                    ThemeMode.DARK -> "Scuro"
                                },
                            )
                        },
                    )
                }
            }
        }

        SectionCard("Aggiornamenti", "Versione installata: $installedVersion") {
            OutlinedTextField(
                value = updateUrl,
                onValueChange = { updateUrl = it },
                label = { Text("URL del manifest aggiornamenti") },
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
            ) { Text(if (state.updateChecking) "Controllo..." else "Controlla aggiornamenti") }
            state.updateError?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.updateInfo?.let { info ->
                Text(
                    "Disponibile: ${info.versionName}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (info.notes.isNotBlank()) {
                    Text(info.notes, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = viewModel::downloadUpdate,
                    enabled = !state.updateDownloading,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (state.updateDownloading) "Download..." else "Scarica e installa") }
            }
            Text(
                "Manifest JSON: {\"versionCode\":48,\"versionName\":\"1.8.0\"," +
                    "\"apk\":\"https://...\",\"notes\":\"...\"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard("Backup impostazioni app", "Nomi, tipi e lista bloccata") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { exportBackup.launch("station-control-backup.json") },
                    modifier = Modifier.weight(1f),
                ) { Text("Esporta") }
                OutlinedButton(
                    onClick = { importBackup.launch(arrayOf("application/json", "text/plain")) },
                    modifier = Modifier.weight(1f),
                ) { Text("Importa") }
            }
            Text(
                "Il file contiene solo le impostazioni dell'app (nomi, tipi, lista bloccata), " +
                    "non le credenziali.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard("Impostazioni avanzate", "Wi-Fi, canali, WPS, programmazione, riavvio") {
            val context = LocalContext.current
            Text(
                "Apre la pagina della Station dentro l'app, con le stesse credenziali. Serve per le " +
                    "impostazioni che il firmware accetta solo dal suo pannello web.",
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
            ) { Text("Apri pagina Station") }
        }

        SectionCard("Come funziona", "Ricostruito dalla UI web della Station") {
            Text(
                "Login su /data/login.json con doppio HMAC-SHA256, poi lettura di /data/overview.json. " +
                    "Nessun dato lascia la rete locale e non serve il pairing con certificato.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.snapshot?.error != null) {
                Text(
                    "Ultimo errore: ${state.snapshot.error}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        SectionCard("Note") {
            Text(
                "Project personale: l'app ufficiale Vodafone Station è stata dismessa. " +
                    "Nessun server intermedio, nessuna telemetria.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "Versione 0.4.0 — client basato sulla UI web",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}









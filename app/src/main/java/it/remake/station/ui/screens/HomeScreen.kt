package it.remake.station.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.remake.station.data.ProfileMode
import it.remake.station.ui.KeyValueRow
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StatTile
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState
import it.remake.station.ui.VpnLauncher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: UiState, viewModel: StationViewModel, modifier: Modifier = Modifier) {
    val snapshot = state.snapshot
    val settings = state.settings
    val context = LocalContext.current
    val vpnPackage = remember { VpnLauncher.installedPackage(context) }
    val overview = snapshot?.overview

    PullToRefreshBox(
        isRefreshing = state.showProgress,
        onRefresh = { viewModel.refresh(manual = true) },
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        if (overview == null) {
            OfflineBlock(
                error = snapshot?.error,
                onRetry = { viewModel.refresh(manual = true) },
                showRemoteHint = settings.remoteHost.isBlank(),
            )
            return@Column
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = settings.mode == ProfileMode.AUTO,
                onClick = { viewModel.setMode(ProfileMode.AUTO) },
                label = { Text("Auto") },
            )
            FilterChip(
                selected = settings.mode == ProfileMode.HOME,
                onClick = { viewModel.setMode(ProfileMode.HOME) },
                label = { Text("Casa") },
            )
            FilterChip(
                selected = settings.mode == ProfileMode.REMOTE,
                onClick = { viewModel.setMode(ProfileMode.REMOTE) },
                label = { Text("Fuori") },
                enabled = settings.remoteHost.isNotBlank(),
            )
        }


        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("online", overview.onlineDevices.toString(), Modifier.weight(1f))
            StatTile("totali", overview.deviceCount.toString(), Modifier.weight(1f))
            StatTile("offline", (overview.deviceCount - overview.onlineDevices).coerceAtLeast(0).toString(), Modifier.weight(1f))
        }

        SectionCard("Rete") {
            KeyValueRow("Programmazione Wi-Fi", if (overview.scheduleEnabled) "attiva" else "disattiva")
            KeyValueRow("Host", snapshot.host)
        }

        SectionCard("Impostazioni Wi-Fi", "Nella scheda Wi-Fi") {
            Text(
                "SSID, password, rete ospiti e filtro MAC si modificano dalla scheda Wi-Fi. " +
                    "Riavvio, log eventi e impostazioni di rete sono nella scheda Rete; WPS è nella scheda Wi-Fi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        }
    }
}



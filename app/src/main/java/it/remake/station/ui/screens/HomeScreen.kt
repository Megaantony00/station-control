package it.remake.station.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.remake.station.data.HomeDevice
import it.remake.station.data.Overview
import it.remake.station.data.ProfileMode
import it.remake.station.data.connectionLabel
import it.remake.station.data.typeEmoji
import it.remake.station.data.typeLabel
import it.remake.station.ui.KeyValueRow
import it.remake.station.ui.SectionCard
import it.remake.station.ui.StationViewModel
import it.remake.station.ui.UiState
import it.remake.station.ui.VpnLauncher
import it.remake.station.ui.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState,
    viewModel: StationViewModel,
    onNavigate: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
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

            DashboardWidth {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = settings.mode == ProfileMode.AUTO,
                        onClick = { viewModel.setMode(ProfileMode.AUTO) },
                        label = { Text(tr("Auto", "Auto")) },
                    )
                    FilterChip(
                        selected = settings.mode == ProfileMode.HOME,
                        onClick = { viewModel.setMode(ProfileMode.HOME) },
                        label = { Text(tr("Casa", "Home")) },
                    )
                    FilterChip(
                        selected = settings.mode == ProfileMode.REMOTE,
                        onClick = { viewModel.setMode(ProfileMode.REMOTE) },
                        label = { Text(tr("Fuori", "Away")) },
                        enabled = settings.remoteHost.isNotBlank(),
                    )
                }
            }

            DashboardWidth {
                StationHero(
                    overview = overview,
                    host = snapshot.host,
                    onRefresh = { viewModel.refresh(manual = true) },
                )
            }

            DashboardWidth {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickAction(
                        title = tr("Wi-Fi", "Wi-Fi"),
                        subtitle = tr("Reti e ospiti", "Networks & guests"),
                        container = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(1) },
                    )
                    QuickAction(
                        title = tr("Rete", "Network"),
                        subtitle = tr("DHCP e sistema", "DHCP & system"),
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(2) },
                    )
                    QuickAction(
                        title = tr("Dispositivi", "Devices"),
                        subtitle = tr("${overview.onlineDevices} online", "${overview.onlineDevices} online"),
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(3) },
                    )
                }
            }

            SectionCard(
                title = tr("Dispositivi", "Devices"),
                subtitle = tr(
                    "${overview.onlineDevices} online su ${overview.deviceCount}",
                    "${overview.onlineDevices} online of ${overview.deviceCount}",
                ),
            ) {
                val online = overview.devices.filter { it.online }.take(3)
                if (online.isEmpty()) {
                    Text(
                        tr(
                            "Nessun dispositivo connesso in questo momento.",
                            "No devices connected right now.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    online.forEach { device ->
                        DevicePreviewRow(
                            device = device,
                            alias = device.mac?.let { state.aliases[it.uppercase()] },
                            kind = device.mac?.let { state.kinds[it.uppercase()] } ?: device.kind,
                        )
                    }
                    TextButton(onClick = { onNavigate(3) }) {
                        Text(tr("Vedi tutti i dispositivi", "See all devices"))
                    }
                }
            }

            SectionCard(tr("Stato", "Status"), tr("Riepilogo della connessione", "Connection summary")) {
                KeyValueRow("Host", snapshot.host)
                KeyValueRow(
                    tr("Programmazione Wi-Fi", "Wi-Fi schedule"),
                    if (overview.scheduleEnabled) tr("attiva", "on") else tr("disattiva", "off"),
                )
                KeyValueRow("WPS", if (overview.wps) tr("attivo", "on") else tr("disattivo", "off"))
                KeyValueRow(
                    "VPN",
                    if (vpnPackage != null) tr("installata", "installed") else tr("non installata", "not installed"),
                )
            }
        }
    }
}

@Composable
private fun DashboardWidth(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 820.dp).fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun StationHero(
    overview: Overview,
    host: String,
    onRefresh: () -> Unit,
) {
    val total = overview.deviceCount.coerceAtLeast(overview.devices.size)
    val ratio = if (total > 0) overview.onlineDevices.toFloat() / total else 0f
    val colors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Box(
            Modifier
                .background(Brush.linearGradient(colors))
                .padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .background(Color(0xFF4ADE80), CircleShape),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        tr("Station online", "Station online"),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        host.removePrefix("http://"),
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        overview.onlineDevices.toString(),
                        color = Color.White,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        tr(" / $total dispositivi", " / $total devices"),
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }

                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.22f),
                )

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HeroPill(
                        if (overview.wifiSecure) {
                            tr("Wi-Fi protetto", "Wi-Fi secure")
                        } else {
                            tr("Wi-Fi aperto", "Wi-Fi open")
                        },
                    )
                    if (overview.wps) HeroPill(tr("WPS attivo", "WPS on"))
                    if (overview.scheduleEnabled) {
                        HeroPill(tr("Programmazione attiva", "Schedule on"))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onRefresh) {
                        Text(tr("Aggiorna", "Refresh"), color = Color.White)
                    }
                }


            }
        }
    }
}

@Composable
private fun HeroPill(text: String) {
    Box(
        Modifier
            .background(
                Color.White.copy(alpha = 0.18f),
                RoundedCornerShape(50),
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun QuickAction(
    title: String,
    subtitle: String,
    container: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier
            .height(82.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = container,
            contentColor = contentColor,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
private fun DevicePreviewRow(
    device: HomeDevice,
    alias: String?,
    kind: String?,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(typeEmoji(kind ?: device.kind), fontSize = 18.sp)
        }
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        ) {
            Text(
                alias ?: device.name ?: tr("Dispositivo", "Device"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            val detail = listOfNotNull(
                typeLabel(kind ?: device.kind),
                connectionLabel(device.band, device.connection),
                device.ip,
            ).joinToString(" · ")
            if (detail.isNotBlank()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box(
            Modifier
                .size(8.dp)
                .background(Color(0xFF2E7D32), CircleShape),
        )
    }
}

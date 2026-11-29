package it.remake.station.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.remake.station.ui.screens.DevicesScreen
import it.remake.station.ui.screens.HomeScreen
import it.remake.station.ui.screens.NetworkScreen
import it.remake.station.ui.screens.SettingsScreen
import it.remake.station.ui.screens.WifiScreen
import kotlinx.coroutines.launch

private val tabs = listOf("Home", "Wi-Fi", "Rete", "Dispositivi", "Impostazioni")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationApp(viewModel: StationViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    // Tornando dall'app VPN (o da qualunque altra app) riprova se eravamo scollegati.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshIfUnreachable()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Station Control", fontWeight = FontWeight.Bold)
                        Text(
                            text = state.settings.host,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxWidth()) {
            // Tab su misura: 5 voci con etichette intere, senza padding interno di Tab.
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                tabs.forEachIndexed { index, title ->
                    val selected = pagerState.currentPage == index
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            }
                            .padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            title,
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        Box(
                            Modifier
                                .padding(horizontal = 10.dp)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    RoundedCornerShape(2.dp),
                                ),
                        )
                    }
                }
            }
            if (state.showProgress) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
                Row(
                    Modifier
                        .fillMaxSize()
                        // Non usare detectTapGestures: consuma il down e blocca lo swipe
                        // orizzontale del pager (regressione tablet). Vedi BUGFIXES.md.
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                val up = waitForUpOrCancellation()
                                if (up != null) {
                                    focusManager.clearFocus()
                                    keyboard?.hide()
                                }
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.Top,
                ) {
                    // Lo scroll deve coprire tutta la pagina: le card restano larghe
                    // al massimo 820dp e sono centrate da SectionCard (BUGFIXES UI-05).
                    val contentModifier = Modifier.fillMaxSize()
                    when (page) {
                        0 -> HomeScreen(state, viewModel, contentModifier)
                        1 -> WifiScreen(state, viewModel, contentModifier)
                        2 -> NetworkScreen(state, viewModel, contentModifier)
                        3 -> DevicesScreen(state, viewModel, contentModifier)
                        else -> SettingsScreen(state, viewModel, contentModifier)
                    }
                }
            }
        }
    }
}





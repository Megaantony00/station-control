package it.remake.station.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.remake.station.AppState
import it.remake.station.data.AccessControlInfo
import it.remake.station.data.AccessControlRule
import it.remake.station.data.AppBackupCodec
import it.remake.station.data.BandSteeringDevice
import it.remake.station.data.BandSteeringInfo
import it.remake.station.data.DmzSettings
import it.remake.station.data.DnsSettings
import it.remake.station.data.DosRule
import it.remake.station.data.DosSettings
import it.remake.station.data.DynDnsSettings
import it.remake.station.data.EnergySettings
import it.remake.station.data.EventLogEntry
import it.remake.station.data.LanSettings
import it.remake.station.data.MacRule
import it.remake.station.data.NetworkStatus
import it.remake.station.data.PortForwardRule
import it.remake.station.data.PortTriggerRule
import it.remake.station.data.ProfileMode
import it.remake.station.data.RouterSettings
import it.remake.station.data.SecuritySettings
import it.remake.station.data.SettingsStore
import it.remake.station.data.ThemeMode
import it.remake.station.data.Snapshot
import it.remake.station.data.UpdateChecker
import it.remake.station.data.UpdateInfo
import it.remake.station.data.StationRepository
import it.remake.station.data.WifiAdvancedSettings
import it.remake.station.data.WifiGeneral
import it.remake.station.data.WifiScheduleInfo
import it.remake.station.data.WifiScheduleRule
import it.remake.station.data.WolSettings
import it.remake.station.data.WpsState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val settings: RouterSettings = RouterSettings(),
    val loading: Boolean = false,
    /** Barra di avanzamento: solo per refresh manuali o primo caricamento. */
    val showProgress: Boolean = false,
    val snapshot: Snapshot? = null,
    val message: String? = null,
    val blockedMacs: Set<String> = emptySet(),
    /** Nomi personalizzati (MAC maiuscolo -> nome). */
    val aliases: Map<String, String> = emptyMap(),
    /** Tipi scelti a mano (MAC maiuscolo -> tipo). */
    val kinds: Map<String, String> = emptyMap(),
    val wifi: WifiGeneral? = null,
    /** Vero solo durante la lettura del Wi-Fi (animazione pull-to-refresh). */
    val wifiLoading: Boolean = false,
    /** Cresce a ogni lettura riuscita: resetta i campi modificati a mano. */
    val wifiVersion: Int = 0,
    /** Stato rete/sistema (pagina Status & Support). */
    val network: NetworkStatus? = null,
    val networkLoading: Boolean = false,
    /** Errore dell'ultima lettura: la schermata mostra lo stato offline invece dei dati vecchi. */
    val wifiError: String? = null,
    val networkError: String? = null,
    /** Band steering. */
    val band: BandSteeringInfo? = null,
    val bandLoading: Boolean = false,
    /** Firewall / UPnP. */
    val security: SecuritySettings? = null,
    /** LAN / server DHCP. */
    val lan: LanSettings? = null,
    val lanLoading: Boolean = false,
    /** Energia / LED. */
    val energy: EnergySettings? = null,
    val energyLoading: Boolean = false,
    /** Port forwarding. */
    val portForward: List<PortForwardRule>? = null,
    val portLoading: Boolean = false,
    /** Aggiornamenti dell app. */
    val updateChecking: Boolean = false,
    val updateInfo: UpdateInfo? = null,
    val updateError: String? = null,
    val updateDownloading: Boolean = false,
    val updateFile: java.io.File? = null,
    /** Programmazione Wi-Fi. */
    val schedule: WifiScheduleInfo? = null,
    val scheduleLoading: Boolean = false,
    /** Log eventi. */
    val eventLog: List<EventLogEntry>? = null,
    val eventLogLoading: Boolean = false,
    /** WPS. */
    val wps: WpsState? = null,
    val wpsLoading: Boolean = false,
    val wpsPairing: Boolean = false,
    /** DNS / DynDNS / WoL / DMZ. */
    val dns: DnsSettings? = null,
    val dnsLoading: Boolean = false,
    val dyndns: DynDnsSettings? = null,
    val dyndnsLoading: Boolean = false,
    val wol: WolSettings? = null,
    val wolLoading: Boolean = false,
    val dmz: DmzSettings? = null,
    val dmzLoading: Boolean = false,
    /** Controllo accessi. */
    val accessControl: AccessControlInfo? = null,
    val accessControlLoading: Boolean = false,
    /** Wi-Fi avanzato. */
    val wifiAdvanced: WifiAdvancedSettings? = null,
    val wifiAdvancedLoading: Boolean = false,
    /** Port triggering. */
    val portTriggers: List<PortTriggerRule>? = null,
    val triggerLoading: Boolean = false,
)

class StationViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    private val _state = MutableStateFlow(
        UiState(
            settings = store.load(),
            aliases = store.loadAliases(),
            kinds = store.loadKinds(),
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Un solo repository: conserva le sessioni HTTP tra un refresh e l'altro. */
    private var repository = StationRepository(_state.value.settings)
    private var wpsPairJob: Job? = null

    init {
        refresh()
    }

    fun refresh(manual: Boolean = false) {
        val settings = _state.value.settings
        val showProgress = manual || _state.value.snapshot?.ok != true
        _state.update { it.copy(loading = true, showProgress = showProgress, message = null) }
        viewModelScope.launch {
            val snapshot = repository.load()
            _state.update {
                it.copy(
                    loading = false,
                    showProgress = false,
                    snapshot = snapshot,
                    // Gli errori di rete restano nella card della Home: niente snackbar a ripetizione.
                    message = null,
                )
            }
        }
    }

    private fun updateSettings(settings: RouterSettings) {
        store.save(settings)
        repository = StationRepository(settings)
        _state.update { it.copy(settings = settings) }
        refresh()
    }

    /** Nome scelto dall'utente; stringa vuota ripristina quello della Station. */
    fun renameDevice(mac: String, name: String) {
        val key = mac.uppercase()
        val map = _state.value.aliases.toMutableMap()
        if (name.isBlank()) map.remove(key) else map[key] = name.trim()
        store.saveAliases(map)
        _state.update { it.copy(aliases = map) }
    }

    /** Tipo scelto dall'utente (il firmware classifica male alcuni dispositivi). */
    fun setDeviceKind(mac: String, kind: String) {
        val key = mac.uppercase()
        val map = _state.value.kinds.toMutableMap()
        map[key] = kind
        store.saveKinds(map)
        _state.update { it.copy(kinds = map) }
    }

    fun setMode(mode: ProfileMode) {
        updateSettings(_state.value.settings.copy(mode = mode))
    }

    fun saveSettings(settings: RouterSettings) {
        updateSettings(settings)
    }

    /** Cambia solo il tema, senza rifare il refresh della Station. */
    fun setTheme(mode: ThemeMode) {
        val settings = _state.value.settings.copy(theme = mode)
        store.save(settings)
        _state.update { it.copy(settings = settings) }
    }

    fun setUpdateUrl(url: String) {
        val settings = _state.value.settings.copy(updateUrl = url.trim())
        store.save(settings)
        _state.update { it.copy(settings = settings) }
    }

    fun checkUpdates() {
        if (_state.value.updateChecking) return
        _state.update {
            it.copy(updateChecking = true, updateError = null, updateInfo = null, updateFile = null)
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val current = runCatching {
                val info = app.packageManager.getPackageInfo(app.packageName, 0)
                if (android.os.Build.VERSION.SDK_INT >= 28) {
                    info.longVersionCode.toInt()
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode
                }
            }.getOrDefault(0)
            UpdateChecker.check(_state.value.settings.updateUrl)
                .onSuccess { info ->
                    val newer = info.versionCode > current
                    _state.update {
                        it.copy(
                            updateChecking = false,
                            updateInfo = if (newer) info else null,
                            updateError = if (newer) null else "Sei gia' aggiornato (${info.versionName})",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            updateChecking = false,
                            updateError = error.message ?: "Controllo non riuscito",
                        )
                    }
                }
        }
    }

    fun downloadUpdate() {
        val info = _state.value.updateInfo ?: return
        if (_state.value.updateDownloading) return
        _state.update { it.copy(updateDownloading = true, updateError = null) }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val dir = java.io.File(app.cacheDir, "updates").apply { mkdirs() }
            val dest = java.io.File(dir, "StationApp-${info.versionName}.apk")
            UpdateChecker.download(info.apkUrl, dest)
                .onSuccess { file ->
                    _state.update { it.copy(updateDownloading = false, updateFile = file) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            updateDownloading = false,
                            updateError = error.message ?: "Download non riuscito",
                        )
                    }
                }
        }
    }

    fun clearUpdateFile() = _state.update { it.copy(updateFile = null) }

    fun postMessage(text: String) = _state.update { it.copy(message = text) }

    fun exportBackup(): String =
        AppBackupCodec.encode(_state.value.aliases, _state.value.kinds, store.loadBlocked())

    fun importBackup(text: String): Result<Unit> = runCatching {
        val backup = AppBackupCodec.decode(text)
        store.saveAliases(backup.aliases)
        store.saveKinds(backup.kinds)
        store.saveBlocked(backup.blocked)
        _state.update {
            it.copy(
                aliases = backup.aliases,
                kinds = backup.kinds,
                blockedMacs = backup.blocked.map { rule -> rule.mac.uppercase() }.toSet(),
                message = "Backup importato: ${backup.aliases.size} nomi, " +
                    "${backup.kinds.size} tipi, ${backup.blocked.size} blocchi",
            )
        }
    }.onFailure { error ->
        _state.update { it.copy(message = error.message ?: "Backup non valido") }
    }

    /** Al ritorno in primo piano: se eravamo scollegati, riprova da solo. */
    fun refreshIfUnreachable() {
        val current = _state.value
        if (!current.loading && !current.settings.demo && current.snapshot?.ok != true) {
            refresh()
        }
    }

    /** Auto-aggiornamento periodico mentre l'app è aperta. */
    fun refreshIfStale(maxAgeMillis: Long = 20_000) {
        val current = _state.value
        if (current.loading || current.settings.demo) return
        // Con la pagina della Station aperta la sessione è sua: non la rubiamo.
        if (AppState.webUiOpen) return
        val loadedAt = current.snapshot?.loadedAt ?: 0L
        // Se la Station non risponde, rallenta: inutile martellare ogni 2 secondi.
        val effective = if (current.snapshot?.ok == true) maxAgeMillis else maxOf(maxAgeMillis, 6_000)
        if (System.currentTimeMillis() - loadedAt > effective) refresh()
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    // ---------------------------------------------------------------- Wi-Fi

    fun loadWifi() {
        if (_state.value.settings.demo) return
        if (_state.value.wifiLoading) return
        _state.update { it.copy(wifiLoading = true) }
        viewModelScope.launch {
            repository.wifi()
                .onSuccess { wifi ->
                    _state.update {
                        it.copy(
                            wifi = wifi,
                            wifiLoading = false,
                            wifiError = null,
                            wifiVersion = it.wifiVersion + 1,
                        )
                    }
                    repository.bandSteering().onSuccess { band ->
                        _state.update { it.copy(band = band) }
                    }
                    repository.wifiSchedule().onSuccess { schedule ->
                        _state.update { it.copy(schedule = schedule) }
                    }
                    loadWpsAndAdvanced()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            wifiLoading = false,
                            wifiError = error.message ?: "Station non raggiungibile",
                        )
                    }
                }
        }
    }

    private suspend fun loadWpsAndAdvanced() {
        _state.update { it.copy(wpsLoading = true, wifiAdvancedLoading = true) }
        repository.wps()
            .onSuccess { wps -> _state.update { it.copy(wps = wps, wpsLoading = false) } }
            .onFailure { _state.update { it.copy(wpsLoading = false) } }
        repository.wifiAdvanced()
            .onSuccess { advanced ->
                _state.update { it.copy(wifiAdvanced = advanced, wifiAdvancedLoading = false) }
            }
            .onFailure { _state.update { it.copy(wifiAdvancedLoading = false) } }
    }

    private suspend fun loadAdvancedData() {
        _state.update {
            it.copy(
                eventLogLoading = true,
                dnsLoading = true,
                dyndnsLoading = true,
                wolLoading = true,
                dmzLoading = true,
                accessControlLoading = true,
                triggerLoading = true,
                lanLoading = true,
                energyLoading = true,
            )
        }
        repository.eventLog()
            .onSuccess { entries -> _state.update { it.copy(eventLog = entries, eventLogLoading = false) } }
            .onFailure { _state.update { it.copy(eventLogLoading = false) } }
        repository.dns(_state.value.network)
            .onSuccess { dns -> _state.update { it.copy(dns = dns, dnsLoading = false) } }
            .onFailure { _state.update { it.copy(dnsLoading = false) } }
        repository.dyndns()
            .onSuccess { ddns -> _state.update { it.copy(dyndns = ddns, dyndnsLoading = false) } }
            .onFailure { _state.update { it.copy(dyndnsLoading = false) } }
        repository.wol()
            .onSuccess { wol -> _state.update { it.copy(wol = wol, wolLoading = false) } }
            .onFailure { _state.update { it.copy(wolLoading = false) } }
        repository.dmz()
            .onSuccess { dmz -> _state.update { it.copy(dmz = dmz, dmzLoading = false) } }
            .onFailure { _state.update { it.copy(dmzLoading = false) } }
        repository.accessControl()
            .onSuccess { info ->
                _state.update { it.copy(accessControl = info, accessControlLoading = false) }
            }
            .onFailure { _state.update { it.copy(accessControlLoading = false) } }
        repository.portTriggers()
            .onSuccess { triggers ->
                _state.update { it.copy(portTriggers = triggers, triggerLoading = false) }
            }
            .onFailure { _state.update { it.copy(triggerLoading = false) } }
        repository.lanSettings()
            .onSuccess { lan ->
                _state.update { it.copy(lan = lan, lanLoading = false) }
            }
            .onFailure { _state.update { it.copy(lanLoading = false) } }
        repository.energySettings()
            .onSuccess { energy ->
                _state.update { it.copy(energy = energy, energyLoading = false) }
            }
            .onFailure { _state.update { it.copy(energyLoading = false) } }
    }

    // ---------------------------------------------------------------- WPS e Wi-Fi avanzato

    fun setWps(enabled: Boolean, appliedTo: String) {
        if (_state.value.wpsLoading) return
        _state.update { it.copy(wpsLoading = true) }
        viewModelScope.launch {
            repository.setWps(enabled, appliedTo)
                .onSuccess {
                    _state.update {
                        it.copy(
                            wpsLoading = false,
                            message = if (enabled) "WPS attivo" else "WPS disattivato",
                        )
                    }
                    refreshWps()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(wpsLoading = false, message = error.message ?: "WPS non modificato")
                    }
                }
        }
    }

    fun startWpsPair() {
        if (_state.value.wpsPairing) return
        _state.update {
            it.copy(wpsPairing = true, message = "WPS: premi il pulsante sul dispositivo da collegare")
        }
        wpsPairJob = viewModelScope.launch {
            try {
                val started = repository.startWpsPair()
                if (started.isFailure) {
                    _state.update {
                        it.copy(
                            wpsPairing = false,
                            message = started.exceptionOrNull()?.message ?: "WPS non avviato",
                        )
                    }
                    return@launch
                }
                var elapsed = 0
                while (elapsed < 120_000) {
                    delay(3_000)
                    elapsed += 3_000
                    val paired = repository.wpsPairStatus().getOrDefault(false)
                    if (paired) {
                        _state.update {
                            it.copy(wpsPairing = false, message = "WPS: dispositivo collegato")
                        }
                        return@launch
                    }
                }
                _state.update { it.copy(wpsPairing = false, message = "WPS: tempo scaduto") }
            } finally {
                wpsPairJob = null
            }
        }
    }

    fun stopWpsPair() {
        wpsPairJob?.cancel()
        wpsPairJob = null
        viewModelScope.launch {
            repository.stopWpsPair()
            _state.update { it.copy(wpsPairing = false, message = "WPS: accoppiamento annullato") }
        }
    }

    private fun refreshWps() {
        viewModelScope.launch {
            repository.wps().onSuccess { wps -> _state.update { it.copy(wps = wps) } }
        }
    }

    fun saveWifiChannel24(channel: String, bandwidth: String) =
        applyWifiBand(fiveGhz = false, channel = channel, bandwidth = bandwidth)

    fun saveWifiChannel5(channel: String, bandwidth: String) =
        applyWifiBand(fiveGhz = true, channel = channel, bandwidth = bandwidth)

    private fun applyWifiBand(fiveGhz: Boolean, channel: String, bandwidth: String) {
        if (_state.value.wifiAdvancedLoading) return
        _state.update { it.copy(wifiAdvancedLoading = true) }
        viewModelScope.launch {
            val result = if (fiveGhz) {
                repository.setWifiChannel5(channel, bandwidth)
            } else {
                repository.setWifiChannel24(channel, bandwidth)
            }
            result
                .onSuccess {
                    _state.update {
                        it.copy(
                            wifiAdvancedLoading = false,
                            wifiAdvanced = it.wifiAdvanced?.let { advanced ->
                                if (fiveGhz) {
                                    advanced.copy(channel5 = channel, bandwidth5 = bandwidth)
                                } else {
                                    advanced.copy(channel24 = channel, bandwidth24 = bandwidth)
                                }
                            },
                            message = if (fiveGhz) {
                                "Canale 5 GHz aggiornato: i dispositivi su 5 GHz possono riconnettersi"
                            } else {
                                "Canale 2.4 GHz aggiornato: i dispositivi su 2.4 GHz possono riconnettersi"
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            wifiAdvancedLoading = false,
                            message = error.message ?: "Canale Wi-Fi non modificato",
                        )
                    }
                }
        }
    }

    // ---------------------------------------------------------------- DNS / DynDNS / WoL / DMZ

    fun saveDns(
        auto: Boolean,
        configureAll: Boolean,
        ip4Primary: String,
        ip4Secondary: String,
        ip6Primary: String,
        ip6Secondary: String,
    ) {
        if (_state.value.dnsLoading) return
        _state.update { it.copy(dnsLoading = true) }
        viewModelScope.launch {
            repository.setDns(auto, configureAll, ip4Primary, ip4Secondary, ip6Primary, ip6Secondary)
                .onSuccess {
                    _state.update {
                        it.copy(
                            dnsLoading = false,
                            dns = DnsSettings(auto, configureAll, ip4Primary, ip4Secondary, ip6Primary, ip6Secondary),
                            message = "DNS aggiornati",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(dnsLoading = false, message = error.message ?: "DNS non modificati")
                    }
                }
        }
    }

    fun saveDynDns(
        enabled: Boolean,
        provider: String,
        domain: String,
        account: String,
        password: String,
    ) {
        if (_state.value.dyndnsLoading) return
        _state.update { it.copy(dyndnsLoading = true) }
        viewModelScope.launch {
            repository.setDynDns(enabled, provider, domain, account, password)
                .onSuccess {
                    _state.update {
                        it.copy(
                            dyndnsLoading = false,
                            dyndns = it.dyndns?.copy(
                                enabled = enabled,
                                provider = provider,
                                domain = domain,
                                account = account,
                                password = password,
                            ),
                            message = if (enabled) "DynDNS attivo" else "DynDNS disattivato",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(dyndnsLoading = false, message = error.message ?: "DynDNS non modificato")
                    }
                }
        }
    }

    fun saveWol(enabled: Boolean, publicPort: String, lanPort: String) {
        if (_state.value.wolLoading) return
        _state.update { it.copy(wolLoading = true) }
        viewModelScope.launch {
            repository.setWol(enabled, publicPort, lanPort)
                .onSuccess {
                    _state.update {
                        it.copy(
                            wolLoading = false,
                            wol = WolSettings(enabled, publicPort, lanPort),
                            message = if (enabled) "Wake-on-LAN attivo" else "Wake-on-LAN disattivato",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(wolLoading = false, message = error.message ?: "Wake-on-LAN non modificato")
                    }
                }
        }
    }

    fun saveDmz(enabled: Boolean, ip: String) {
        if (_state.value.dmzLoading) return
        _state.update { it.copy(dmzLoading = true) }
        viewModelScope.launch {
            repository.setDmz(enabled, ip)
                .onSuccess {
                    _state.update {
                        it.copy(
                            dmzLoading = false,
                            dmz = it.dmz?.copy(enabled = enabled, ip = ip),
                            message = if (enabled) "DMZ attiva" else "DMZ disattivata",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(dmzLoading = false, message = error.message ?: "DMZ non modificata")
                    }
                }
        }
    }

    // ---------------------------------------------------------------- DoS / controllo accessi / trigger

    fun saveDos(dos: DosSettings) {
        val security = _state.value.security ?: return
        viewModelScope.launch {
            repository.setDos(dos)
                .onSuccess {
                    _state.update {
                        it.copy(
                            security = security.copy(dos = dos),
                            message = if (dos.enabled) "Protezione DoS attiva" else "Protezione DoS disattivata",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(message = error.message ?: "Protezione DoS non modificata") }
                }
        }
    }

    fun saveAccessControl(rules: List<AccessControlRule>) {
        if (_state.value.accessControlLoading) return
        val current = _state.value.accessControl ?: AccessControlInfo(emptyList(), 20)
        _state.update { it.copy(accessControlLoading = true) }
        viewModelScope.launch {
            repository.setAccessControl(rules)
                .onSuccess {
                    _state.update {
                        it.copy(
                            accessControlLoading = false,
                            accessControl = current.copy(rules = rules),
                            message = "Regole di accesso aggiornate",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            accessControlLoading = false,
                            message = error.message ?: "Regole di accesso non modificate",
                        )
                    }
                }
        }
    }

    fun savePortTriggers(triggers: List<PortTriggerRule>) {
        if (_state.value.triggerLoading) return
        _state.update { it.copy(triggerLoading = true) }
        viewModelScope.launch {
            repository.setPortTriggers(triggers)
                .onSuccess {
                    _state.update {
                        it.copy(
                            triggerLoading = false,
                            portTriggers = triggers,
                            message = "Port triggering aggiornato",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            triggerLoading = false,
                            message = error.message ?: "Port triggering non modificato",
                        )
                    }
                }
        }
    }

    // ---------------------------------------------------------------- log eventi

    fun loadEventLog() {
        if (_state.value.eventLogLoading) return
        _state.update { it.copy(eventLogLoading = true) }
        viewModelScope.launch {
            repository.eventLog()
                .onSuccess { entries ->
                    _state.update { it.copy(eventLog = entries, eventLogLoading = false) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(eventLogLoading = false, message = error.message ?: "Log non leggibile")
                    }
                }
        }
    }

    fun deleteEventLog() {
        if (_state.value.eventLogLoading) return
        _state.update { it.copy(eventLogLoading = true) }
        viewModelScope.launch {
            repository.deleteEventLog()
                .onSuccess {
                    _state.update {
                        it.copy(eventLog = emptyList(), eventLogLoading = false, message = "Log eventi cancellato")
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            eventLogLoading = false,
                            message = error.message ?: "Log non cancellato",
                        )
                    }
                }
        }
    }

    fun restartStation() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            repository.restart()
                .onSuccess {
                    _state.update {
                        it.copy(
                            loading = false,
                            message = "Riavvio inviato: la Station torna tra circa un minuto",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(loading = false, message = error.message ?: "Riavvio non riuscito")
                    }
                }
        }
    }

    fun setBandSteering(enabled: Boolean) = applyBand { it.copy(enabled = enabled) }

    fun setBandExclusions(enabled: Boolean) = applyBand { it.copy(macEnabled = enabled) }

    fun addBandDevice(name: String, mac: String) = applyBand { band ->
        if (band.devices.any { it.mac.equals(mac, ignoreCase = true) }) {
            band
        } else {
            band.copy(macEnabled = true, devices = band.devices + BandSteeringDevice(name, mac))
        }
    }

    fun removeBandDevice(mac: String) = applyBand { band ->
        band.copy(devices = band.devices.filterNot { it.mac.equals(mac, ignoreCase = true) })
    }

    private fun applyBand(transform: (BandSteeringInfo) -> BandSteeringInfo) {
        if (_state.value.bandLoading) return
        val current = _state.value.band ?: BandSteeringInfo(false, false, emptyList())
        val target = transform(current)
        _state.update { it.copy(bandLoading = true) }
        viewModelScope.launch {
            repository.setBandSteering(target)
                .onSuccess {
                    _state.update { it.copy(bandLoading = false, band = target) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            bandLoading = false,
                            message = error.message ?: "Band steering non modificato",
                        )
                    }
                }
        }
    }

    fun addPortRule(rule: PortForwardRule) = applyPort { it + rule }

    fun removePortRule(index: Int) = applyPort { rules ->
        rules.filterIndexed { i, _ -> i != index }
    }

    private fun applyPort(transform: (List<PortForwardRule>) -> List<PortForwardRule>) {
        if (_state.value.portLoading) return
        val current = _state.value.portForward ?: emptyList()
        val target = transform(current)
        _state.update { it.copy(portLoading = true) }
        viewModelScope.launch {
            repository.setPortForwarding(target)
                .onSuccess {
                    _state.update { it.copy(portForward = target, portLoading = false) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            portLoading = false,
                            message = error.message ?: "Port forwarding non modificato",
                        )
                    }
                }
        }
    }

    fun setScheduleEnabled(enabled: Boolean) = applySchedule { it.copy(enabled = enabled) }

    fun addScheduleRule(rule: WifiScheduleRule) = applySchedule { it.copy(rules = it.rules + rule) }

    fun updateScheduleRule(index: Int, rule: WifiScheduleRule) = applySchedule { info ->
        info.copy(rules = info.rules.mapIndexed { i, current -> if (i == index) rule else current })
    }

    fun removeScheduleRule(index: Int) = applySchedule {
        it.copy(rules = it.rules.filterIndexed { i, _ -> i != index })
    }

    private fun applySchedule(transform: (WifiScheduleInfo) -> WifiScheduleInfo) {
        if (_state.value.scheduleLoading) return
        val current = _state.value.schedule ?: WifiScheduleInfo(false, emptyList())
        val target = transform(current)
        _state.update { it.copy(scheduleLoading = true) }
        viewModelScope.launch {
            repository.setWifiSchedule(target.enabled, target.rules)
                .onSuccess {
                    _state.update { it.copy(schedule = target, scheduleLoading = false) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            scheduleLoading = false,
                            message = error.message ?: "Programmazione non modificata",
                        )
                    }
                }
        }
    }

    fun setFirewall(enabled: Boolean) {
        val security = _state.value.security ?: return
        viewModelScope.launch {
            repository.setFirewall(enabled, security.allowPing)
                .onSuccess {
                    _state.update {
                        it.copy(
                            security = security.copy(firewallEnabled = enabled),
                            message = if (enabled) "Firewall attivo" else "Firewall disattivato",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(message = error.message ?: "Firewall non modificato") }
                }
        }
    }

    fun setAllowPing(enabled: Boolean) {
        val security = _state.value.security ?: return
        viewModelScope.launch {
            repository.setFirewall(security.firewallEnabled, enabled)
                .onSuccess {
                    _state.update {
                        it.copy(
                            security = security.copy(allowPing = enabled),
                            message = if (enabled) "Ping consentito" else "Ping bloccato",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(message = error.message ?: "Firewall non modificato") }
                }
        }
    }

    fun setUpnp(enabled: Boolean) {
        val security = _state.value.security ?: return
        viewModelScope.launch {
            repository.setUpnp(enabled)
                .onSuccess {
                    _state.update {
                        it.copy(
                            security = security.copy(upnpEnabled = enabled),
                            message = if (enabled) "UPnP attivo" else "UPnP disattivato",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(message = error.message ?: "UPnP non modificato") }
                }
        }
    }

    fun setDhcp(mainEnabled: Boolean, guestEnabled: Boolean) {
        if (_state.value.lanLoading) return
        _state.update { it.copy(lanLoading = true) }
        viewModelScope.launch {
            repository.setDhcp(mainEnabled, guestEnabled)
                .onSuccess {
                    val actual = repository.lanSettings().getOrNull()
                    _state.update {
                        it.copy(
                            lanLoading = false,
                            lan = actual ?: it.lan?.copy(
                                dhcpEnabled = mainEnabled,
                                guestDhcpEnabled = guestEnabled,
                            ),
                            message = if (mainEnabled) "Server DHCP attivo" else "Server DHCP disattivato",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            lanLoading = false,
                            message = error.message ?: "Server DHCP non modificato",
                        )
                    }
                }
        }
    }

    fun setLedSaving(enabled: Boolean) {
        if (_state.value.energyLoading) return
        _state.update { it.copy(energyLoading = true) }
        viewModelScope.launch {
            repository.setLedSaving(enabled)
                .onSuccess {
                    val actual = repository.energySettings().getOrNull()
                    _state.update {
                        it.copy(
                            energyLoading = false,
                            energy = actual ?: it.energy?.copy(ledSavingEnabled = enabled),
                            message = if (enabled) {
                                "Risparmio energetico LED attivo"
                            } else {
                                "Risparmio energetico LED disattivato"
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            energyLoading = false,
                            message = error.message ?: "LED non modificato",
                        )
                    }
                }
        }
    }

    fun loadNetwork() {
        if (_state.value.settings.demo) return
        if (_state.value.networkLoading) return
        _state.update { it.copy(networkLoading = true) }
        viewModelScope.launch {
            repository.networkStatus()
                .onSuccess { status ->
                    _state.update { it.copy(network = status, networkLoading = false, networkError = null) }
                    repository.security().onSuccess { security ->
                        _state.update { it.copy(security = security) }
                    }
                    repository.portForwarding().onSuccess { rules ->
                        _state.update { it.copy(portForward = rules) }
                    }
                    loadAdvancedData()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            networkLoading = false,
                            networkError = error.message ?: "Station non raggiungibile",
                        )
                    }
                }
        }
    }

    fun saveWifi(model: WifiGeneral) {
        viewModelScope.launch {
            // Blocca il polling mentre si scrive: la Station non regge due richieste insieme.
            _state.update { it.copy(loading = true) }
            repository.saveWifi(model)
                .onSuccess {
                    _state.update { it.copy(loading = false, wifi = model, message = "Wi-Fi aggiornato") }
                    loadWifi()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(loading = false, message = error.message ?: "Salvataggio non riuscito")
                    }
                }
        }
    }

    // ---------------------------------------------------------------- blocco MAC

    fun refreshMacFilter() {
        if (_state.value.settings.demo) return
        _state.update {
            it.copy(blockedMacs = store.loadBlocked().map { rule -> rule.mac.uppercase() }.toSet())
        }
    }

    fun setBlocked(mac: String, name: String?, blocked: Boolean) {
        viewModelScope.launch {
            val rules = store.loadBlocked().toMutableList()
            if (blocked) {
                if (rules.none { it.mac.equals(mac, ignoreCase = true) }) {
                    rules += MacRule(name?.takeIf { it.isNotBlank() } ?: mac, mac)
                }
            } else {
                rules.removeAll { it.mac.equals(mac, ignoreCase = true) }
            }
            repository.applyBlocked(rules)
                .onSuccess {
                    store.saveBlocked(rules)
                    _state.update {
                        it.copy(
                            blockedMacs = rules.map { rule -> rule.mac.uppercase() }.toSet(),
                            message = if (blocked) "Dispositivo bloccato" else "Dispositivo sbloccato",
                        )
                    }
                    refresh()
                }
                .onFailure { error ->
                    _state.update { it.copy(message = error.message ?: "Operazione non riuscita") }
                }
        }
    }
}
















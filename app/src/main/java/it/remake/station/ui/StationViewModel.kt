package it.remake.station.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.remake.station.AppState
import it.remake.station.data.AccessControlInfo
import it.remake.station.data.AppLocale
import it.remake.station.data.AccessControlRule
import it.remake.station.data.AppBackupCodec
import it.remake.station.data.BandSteeringDevice
import it.remake.station.data.BandSteeringInfo
import it.remake.station.data.DmzSettings
import it.remake.station.data.DnsSettings
import it.remake.station.data.DeviceConnection
import it.remake.station.data.DosRule
import it.remake.station.data.DosSettings
import it.remake.station.data.DynDnsSettings
import it.remake.station.data.EnergySettings
import it.remake.station.data.EventLogEntry
import it.remake.station.data.FullBackupCodec
import it.remake.station.data.FullBackupData
import it.remake.station.data.HomeDevice
import it.remake.station.data.LanSettings
import it.remake.station.data.LanguageMode
import it.remake.station.data.LocalAddresses
import it.remake.station.data.MacRule
import it.remake.station.data.NetworkStatus
import it.remake.station.data.PortForwardRule
import it.remake.station.data.PortTriggerRule
import it.remake.station.data.ProfileMode
import it.remake.station.data.RouterSettings
import it.remake.station.data.SecuritySettings
import it.remake.station.data.SettingsStore
import it.remake.station.data.StationDevice
import it.remake.station.data.StationProfile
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
import it.remake.station.data.mergeLanDevices
import it.remake.station.data.normalizeMac
import it.remake.station.data.profileForLocalIp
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
    /** Profili opzionali per più Station (disattivi di default). */
    val profiles: List<StationProfile> = emptyList(),
    val multiStation: Boolean = false,
    val activeProfileId: String? = null,
    val customHosts: List<String> = emptyList(),
    /** Unione dei dispositivi di tutti i profili per la vista "Tutta la LAN". */
    val lanDevices: List<StationDevice> = emptyList(),
) {
    val activeProfile: StationProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId }
}

class StationViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    private val _state = MutableStateFlow(
        UiState(
            settings = store.load(),
            aliases = store.loadAliases(),
            kinds = store.loadKinds(),
            profiles = store.loadProfiles(),
            multiStation = store.loadMultiStation(),
            activeProfileId = store.loadActiveProfileId(),
            customHosts = store.loadCustomHosts(),
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Un solo repository: conserva le sessioni HTTP tra un refresh e l'altro. */
    private var repository = StationRepository(_state.value.settings)
    private var wpsPairJob: Job? = null
    private var lanRefreshJob: Job? = null

    /** Repository per profilo: riusa la sessione HTTP anche nel polling lento. */
    private val profileRepositories = mutableMapOf<String, StationRepository>()
    /** Dopo un errore, l'altra Station non viene ritentata per 5 minuti. */
    private val otherRetryAfter = mutableMapOf<String, Long>()

    /** Nomi visti negli altri profili: servono a riempire le voci Ethernet senza nome. */
    private val knownNamesByMac = mutableMapOf<String, String>()
    private val knownNamesByIp = mutableMapOf<String, String>()

    /** Ultima lista grezza per profilo: serve a riconoscere i client Wi-Fi delle altre Station. */
    private val devicesByProfile = mutableMapOf<String, List<HomeDevice>>()

    init {
        AppLocale.mode = _state.value.settings.language
        refresh()
        autoSelectProfile()
    }

    /**
     * Con più Station, all'avvio riconosce quella a cui il dispositivo è associato:
     * cerca il proprio IP tra i client online degli altri profili. L'IP compare solo
     * nella Station che lo sta servendo, quindi non serve leggere l'SSID (e la
     * posizione). Se nessun profilo corrisponde, resta quello attivo.
     */
    private fun autoSelectProfile() {
        val current = _state.value
        if (!current.multiStation || current.profiles.size < 2 || current.settings.demo) return
        val activeId = current.activeProfileId
        val candidates = current.profiles.filter {
            it.id != activeId && it.host != current.settings.host
        }
        if (candidates.isEmpty()) return

        viewModelScope.launch {
            val localIps = LocalAddresses.ipv4(getApplication())
            if (localIps.isEmpty()) return@launch

            val loaded = mutableListOf<Pair<StationProfile, List<HomeDevice>>>()
            for (profile in candidates) {
                val settings = current.settings.copy(
                    host = profile.host,
                    remoteHost = profile.remoteHost,
                    username = profile.username,
                    password = profile.password,
                )
                val overview = profileRepository(profile, settings).load().overview ?: continue
                devicesByProfile[profile.id] = overview.devices
                rememberNames(overview.devices)
                loaded += profile to overview.devices
            }

            // I nomi appresi dagli altri profili possono completare la lista attuale.
            if (loaded.isNotEmpty()) {
                val lanDevices = buildLanDevices()
                _state.update { state ->
                    state.copy(
                        snapshot = state.snapshot?.withKnownNames(),
                        lanDevices = lanDevices,
                    )
                }
            }

            // Se nel frattempo l'utente ha scelto un'altra Station, non sovrascrivere.
            if (_state.value.activeProfileId != activeId) return@launch
            val match = profileForLocalIp(localIps, loaded) ?: return@launch
            applyProfile(match, _state.value.profiles)
        }
    }

    private fun rememberNames(devices: List<HomeDevice>) {
        devices.forEach { device ->
            val name = device.name?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
            normalizeMac(device.mac)?.let { knownNamesByMac[it] = name }
            device.ip?.trim()?.takeIf { it.isNotBlank() }?.let { knownNamesByIp[it] = name }
        }
    }

    /** Riempie solo i nomi mancanti: quelli letti dalla Station attiva restano prioritari. */
    private fun Snapshot.withKnownNames(): Snapshot {
        val current = overview ?: return this
        val activeId = _state.value.activeProfileId
        val foreignEnabled = _state.value.multiStation
        val validIds = _state.value.profiles.map { it.id }.toSet()
        val foreignWifi = if (foreignEnabled) {
            devicesByProfile
                .filterKeys { it != activeId && it in validIds }
                .values
                .flatten()
                .filter { it.online && it.connection == DeviceConnection.WIFI }
        } else {
            emptyList()
        }
        val foreignMacs = foreignWifi.mapNotNull { normalizeMac(it.mac) }.toSet()
        val foreignIps = foreignWifi.mapNotNull { it.ip }.toSet()

        val devices = current.devices.mapNotNull { device ->
            // Un client Wi-Fi dell'altra Station, qui, è solo visto attraverso la LAN:
            // non è un dispositivo di questa Station.
            val foreignWifiDevice = foreignEnabled &&
                !(device.online && device.connection == DeviceConnection.WIFI) &&
                (
                    normalizeMac(device.mac)?.let { it in foreignMacs } == true ||
                        device.ip?.let { it in foreignIps } == true
                    )
            if (foreignWifiDevice) {
                null
            } else if (!device.name.isNullOrBlank()) {
                device
            } else {
                val name = if (foreignEnabled) {
                    normalizeMac(device.mac)?.let { knownNamesByMac[it] }
                        ?: device.ip?.let { knownNamesByIp[it] }
                } else {
                    null
                }
                if (name.isNullOrBlank()) device else device.copy(name = name)
            }
        }
        return copy(overview = current.copy(devices = devices))
    }

    private fun buildLanDevices(): List<StationDevice> {
        val current = _state.value
        val entries = current.profiles.mapNotNull { profile ->
            devicesByProfile[profile.id]?.map { StationDevice(profile.name, it) }
        }.flatten()
        if (entries.isNotEmpty()) return mergeLanDevices(entries)

        val name = current.activeProfile?.name ?: AppLocale.t("Station", "Station")
        val active = devicesByProfile["active"].orEmpty() +
            current.activeProfileId?.let { devicesByProfile[it] }.orEmpty()
        return mergeLanDevices(active.map { StationDevice(name, it) })
    }

    private fun profileRepository(
        profile: StationProfile,
        settings: RouterSettings,
    ): StationRepository = profileRepositories.getOrPut(profile.id) {
        StationRepository(settings)
    }

    /**
     * Rilegge gli altri profili per "Tutta la LAN". `force` salta il backoff
     * (tap sul chip o pull-to-refresh); il polling lento lo rispetta.
     */
    fun refreshOtherStations(force: Boolean = false) {
        val current = _state.value
        if (!current.multiStation || current.profiles.size < 2) return
        if (lanRefreshJob?.isActive == true) return
        lanRefreshJob = viewModelScope.launch {
            for (profile in current.profiles.filter {
                it.id != current.activeProfileId && it.host != current.settings.host
            }) {
                val now = System.currentTimeMillis()
                if (!force && now < (otherRetryAfter[profile.id] ?: 0L)) continue
                val settings = current.settings.copy(
                    host = profile.host,
                    remoteHost = profile.remoteHost,
                    username = profile.username,
                    password = profile.password,
                )
                val overview = profileRepository(profile, settings).load().overview
                if (overview == null) {
                    // Station spenta o che rifiuta: non insistere per 5 minuti.
                    otherRetryAfter[profile.id] = System.currentTimeMillis() + 5 * 60_000
                    continue
                }
                otherRetryAfter.remove(profile.id)
                devicesByProfile[profile.id] = overview.devices
                rememberNames(overview.devices)
            }
            val lanDevices = buildLanDevices()
            _state.update { state ->
                state.copy(
                    snapshot = state.snapshot?.withKnownNames(),
                    lanDevices = lanDevices,
                )
            }
        }
    }

    fun refresh(manual: Boolean = false) {
        val settings = _state.value.settings
        val showProgress = manual || _state.value.snapshot?.ok != true
        _state.update { it.copy(loading = true, showProgress = showProgress, message = null) }
        viewModelScope.launch {
            val loaded = repository.load()
            val activeKey = _state.value.activeProfileId ?: "active"
            loaded.overview?.let { devicesByProfile[activeKey] = it.devices }
            val snapshot = loaded.withKnownNames()
            val lanDevices = buildLanDevices()
            _state.update {
                it.copy(
                    loading = false,
                    showProgress = false,
                    snapshot = snapshot,
                    lanDevices = lanDevices,
                    // Gli errori di rete restano nella card della Home: niente snackbar a ripetizione.
                    message = null,
                )
            }
        }
    }

    private fun updateSettings(settings: RouterSettings) {
        profileRepositories.clear()
        otherRetryAfter.clear()
        store.save(settings)
        AppLocale.mode = settings.language
        val current = _state.value
        val activeId = current.activeProfileId
        val profiles = if (current.multiStation && activeId != null) {
            current.profiles.map { profile ->
                if (profile.id == activeId) {
                    profile.copy(
                        host = settings.host,
                        remoteHost = settings.remoteHost,
                        username = settings.username,
                        password = settings.password,
                    )
                } else {
                    profile
                }
            }
        } else {
            current.profiles
        }
        if (profiles != current.profiles) store.saveProfiles(profiles)
        repository = StationRepository(settings)
        _state.update { it.copy(settings = settings, profiles = profiles) }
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

    /** Attiva o disattiva il blocco con impronta, anche nella build di release. */
    fun setBiometricEnabled(enabled: Boolean) {
        val settings = _state.value.settings.copy(biometricEnabled = enabled)
        store.save(settings)
        _state.update { it.copy(settings = settings) }
    }

    /** Cambia solo il tema, senza rifare il refresh della Station. */
    fun setTheme(mode: ThemeMode) {
        val settings = _state.value.settings.copy(theme = mode)
        store.save(settings)
        _state.update { it.copy(settings = settings) }
    }

    /** Cambia la lingua dell'interfaccia senza toccare la connessione alla Station. */
    fun setLanguage(mode: LanguageMode) {
        val settings = _state.value.settings.copy(language = mode)
        store.save(settings)
        AppLocale.mode = mode
        _state.update { it.copy(settings = settings) }
    }

    /** Aggiunge un URL personalizzato alla riga delle scorciatoie. */
    fun addCustomHost(raw: String): String? {
        val normalized = RouterSettings.normalizeHost(raw)
        if (normalized.isBlank()) return null
        if (RouterSettings.KNOWN_HOSTS.contains(normalized)) {
            _state.update {
                it.copy(message = AppLocale.t("URL già presente", "URL already present"))
            }
            return normalized
        }
        val hosts = (_state.value.customHosts + normalized).distinct()
        store.saveCustomHosts(hosts)
        _state.update {
            it.copy(customHosts = hosts, message = AppLocale.t("URL aggiunto", "URL added"))
        }
        return normalized
    }

    // ---------------------------------------------------------------- più Station

    /**
     * Attiva il cambio rapido tra due (o più) Station. Alla prima attivazione
     * crea un profilo con i dati già presenti, così l'utente non perde nulla.
     */
    fun setMultiStation(enabled: Boolean) {
        profileRepositories.clear()
        otherRetryAfter.clear()
        val current = _state.value
        if (!enabled) {
            store.saveMultiStation(false)
            devicesByProfile.clear()
            knownNamesByMac.clear()
            knownNamesByIp.clear()
            _state.update { it.copy(multiStation = false, lanDevices = emptyList()) }
            return
        }

        var profiles = current.profiles.toList()
        var activeId = current.activeProfileId
        if (profiles.isEmpty()) {
            val first = StationProfile(
                id = "station-1",
                name = "Station 1",
                host = current.settings.host,
                remoteHost = current.settings.remoteHost,
                username = current.settings.username,
                password = current.settings.password,
            )
            profiles = listOf(first)
            activeId = first.id
        } else if (activeId == null || profiles.none { it.id == activeId }) {
            activeId = profiles.firstOrNull { it.host == current.settings.host }?.id
                ?: profiles.first().id
        }

        // Il profilo attivo deve riflettere i dati correnti, non quelli vecchi.
        val active = profiles.first { it.id == activeId }
        profiles = profiles.map { profile ->
            if (profile.id == active.id) {
                profile.copy(
                    host = current.settings.host,
                    remoteHost = current.settings.remoteHost,
                    username = current.settings.username,
                    password = current.settings.password,
                )
            } else {
                profile
            }
        }
        store.saveProfiles(profiles)
        store.saveActiveProfileId(activeId)
        store.saveMultiStation(true)
        _state.update {
            it.copy(multiStation = true, profiles = profiles, activeProfileId = activeId)
        }
    }

    /** Salva un profilo nuovo o modificato. Se è quello attivo, aggiorna la connessione. */
    fun saveProfile(profile: StationProfile) {
        profileRepositories.remove(profile.id)
        otherRetryAfter.remove(profile.id)
        val current = _state.value
        val normalized = profile.copy(
            name = profile.name.trim().ifBlank { "Station" },
            host = profile.host.trim().ifBlank { RouterSettings.DEFAULT_HOST },
            username = profile.username.trim().ifBlank { RouterSettings.DEFAULT_USER },
        )
        val exists = current.profiles.any { it.id == normalized.id }
        val profiles = if (exists) {
            current.profiles.map { if (it.id == normalized.id) normalized else it }
        } else {
            current.profiles + normalized
        }
        store.saveProfiles(profiles)

        if (normalized.id == current.activeProfileId || current.profiles.isEmpty()) {
            applyProfile(normalized, profiles)
        } else {
            _state.update {
                it.copy(profiles = profiles, message = AppLocale.t("Station salvata", "Station saved"))
            }
        }
    }

    /** Passa a un'altra Station senza perdere le credenziali della precedente. */
    fun activateProfile(id: String) {
        val current = _state.value
        val profile = current.profiles.firstOrNull { it.id == id } ?: return
        if (current.activeProfileId == id) return
        applyProfile(profile, current.profiles)
    }

    /** Elimina un profilo. Non permette di restare senza nessuna Station. */
    fun deleteProfile(id: String) {
        profileRepositories.remove(id)
        otherRetryAfter.remove(id)
        val current = _state.value
        val remaining = current.profiles.filterNot { it.id == id }
        if (remaining.isEmpty()) {
            _state.update {
                it.copy(message = AppLocale.t("Serve almeno una Station", "At least one Station is required"))
            }
            return
        }
        store.saveProfiles(remaining)
        devicesByProfile.remove(id)
        if (current.activeProfileId == id) {
            applyProfile(remaining.first(), remaining)
        } else {
            _state.update {
                it.copy(
                    profiles = remaining,
                    lanDevices = buildLanDevices(),
                    message = AppLocale.t("Station eliminata", "Station deleted"),
                )
            }
        }
    }

    private fun applyProfile(profile: StationProfile, profiles: List<StationProfile>) {
        profileRepositories.remove(profile.id)
        otherRetryAfter.remove(profile.id)
        val settings = _state.value.settings.copy(
            host = profile.host,
            remoteHost = profile.remoteHost,
            username = profile.username,
            password = profile.password,
        )
        store.save(settings)
        store.saveActiveProfileId(profile.id)
        store.saveProfiles(profiles)
        repository = StationRepository(settings)
        _state.update {
            it.copy(
                settings = settings,
                profiles = profiles,
                activeProfileId = profile.id,
                message = "Station: ${profile.name}",
            )
        }
        refresh()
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
            UpdateChecker.check(_state.value.settings.updateUrl, current)
                .onSuccess { info ->
                    val newer = info.versionCode > current
                    _state.update {
                        it.copy(
                            updateChecking = false,
                            updateInfo = if (newer) info else null,
                            updateError = if (newer) null else "Sei già aggiornato (${info.versionName})",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            updateChecking = false,
                            updateError = error.message
                                ?: AppLocale.t("Controllo non riuscito", "Check failed"),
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
            UpdateChecker.download(info.apkUrl, dest, info.sha256)
                .onSuccess { file ->
                    _state.update { it.copy(updateDownloading = false, updateFile = file) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            updateDownloading = false,
                            updateError = error.message
                                ?: AppLocale.t("Download non riuscito", "Download failed"),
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
                message = AppLocale.t(
                    "Backup importato: ${backup.aliases.size} nomi, " +
                        "${backup.kinds.size} tipi, ${backup.blocked.size} blocchi",
                    "Backup imported: ${backup.aliases.size} names, " +
                        "${backup.kinds.size} types, ${backup.blocked.size} blocks",
                ),
            )
        }
    }.onFailure { error ->
        _state.update {
            it.copy(
                message = error.message
                    ?: AppLocale.t("Backup non valido", "Invalid backup"),
            )
        }
    }

    /**
     * Backup completo cifrato: include host, credenziali, profili, URL personalizzati,
     * tema, nome/tipi/blocchi. Serve per migrare da debug a release senza reinserire tutto.
     */
    fun exportFullBackup(password: String): Result<String> = runCatching {
        val current = _state.value
        FullBackupCodec.encode(
            FullBackupData(
                settings = current.settings,
                profiles = current.profiles,
                multiStation = current.multiStation,
                activeProfileId = current.activeProfileId,
                customHosts = current.customHosts,
                aliases = current.aliases,
                kinds = current.kinds,
                blocked = store.loadBlocked(),
            ),
            password,
        )
    }

    fun importFullBackup(text: String, password: String): Result<Unit> = runCatching {
        val backup = FullBackupCodec.decode(text, password)
        var profiles = backup.profiles
        var activeId = backup.activeProfileId
        if (backup.multiStation && profiles.isEmpty()) {
            val first = StationProfile(
                id = "station-1",
                name = "Station 1",
                host = backup.settings.host,
                remoteHost = backup.settings.remoteHost,
                username = backup.settings.username,
                password = backup.settings.password,
            )
            profiles = listOf(first)
            activeId = first.id
        }
        if (activeId == null || profiles.none { it.id == activeId }) {
            activeId = profiles.firstOrNull()?.id
        }

        store.save(backup.settings)
        AppLocale.mode = backup.settings.language
        store.saveProfiles(profiles)
        store.saveMultiStation(backup.multiStation)
        store.saveActiveProfileId(activeId)
        store.saveCustomHosts(backup.customHosts)
        store.saveAliases(backup.aliases)
        store.saveKinds(backup.kinds)
        store.saveBlocked(backup.blocked)
        repository = StationRepository(backup.settings)
        profileRepositories.clear()
        otherRetryAfter.clear()
        devicesByProfile.clear()
        knownNamesByMac.clear()
        knownNamesByIp.clear()
        _state.update {
            it.copy(
                settings = backup.settings,
                profiles = profiles,
                multiStation = backup.multiStation,
                activeProfileId = activeId,
                customHosts = backup.customHosts,
                aliases = backup.aliases,
                kinds = backup.kinds,
                blockedMacs = backup.blocked.map { rule -> rule.mac.uppercase() }.toSet(),
                lanDevices = emptyList(),
                message = AppLocale.t("Configurazione importata", "Configuration imported"),
            )
        }
        refresh()
    }.onFailure { error ->
        _state.update {
            it.copy(
                message = error.message
                    ?: AppLocale.t("Backup completo non valido", "Invalid full backup"),
            )
        }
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
                            wifiError = error.message
                                ?: AppLocale.t("Station non raggiungibile", "Station unreachable"),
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
                            message = if (enabled) {
                                AppLocale.t("WPS attivo", "WPS on")
                            } else {
                                AppLocale.t("WPS disattivato", "WPS off")
                            },
                        )
                    }
                    refreshWps()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            wpsLoading = false,
                            message = error.message
                                ?: AppLocale.t("WPS non modificato", "WPS not changed"),
                        )
                    }
                }
        }
    }

    fun startWpsPair() {
        if (_state.value.wpsPairing) return
        _state.update {
            it.copy(
                wpsPairing = true,
                message = AppLocale.t(
                    "WPS: premi il pulsante sul dispositivo da collegare",
                    "WPS: press the button on the device to connect",
                ),
            )
        }
        wpsPairJob = viewModelScope.launch {
            try {
                val started = repository.startWpsPair()
                if (started.isFailure) {
                    _state.update {
                        it.copy(
                            wpsPairing = false,
                            message = started.exceptionOrNull()?.message
                                ?: AppLocale.t("WPS non avviato", "WPS not started"),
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
                            it.copy(
                                wpsPairing = false,
                                message = AppLocale.t("WPS: dispositivo collegato", "WPS: device connected"),
                            )
                        }
                        return@launch
                    }
                }
                _state.update {
                    it.copy(
                        wpsPairing = false,
                        message = AppLocale.t("WPS: tempo scaduto", "WPS: timed out"),
                    )
                }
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
            _state.update {
                it.copy(
                    wpsPairing = false,
                    message = AppLocale.t("WPS: accoppiamento annullato", "WPS: pairing cancelled"),
                )
            }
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
                                AppLocale.t(
                                    "Canale 5 GHz aggiornato: i dispositivi su 5 GHz possono riconnettersi",
                                    "5 GHz channel updated: 5 GHz devices may reconnect",
                                )
                            } else {
                                AppLocale.t(
                                    "Canale 2.4 GHz aggiornato: i dispositivi su 2.4 GHz possono riconnettersi",
                                    "2.4 GHz channel updated: 2.4 GHz devices may reconnect",
                                )
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            wifiAdvancedLoading = false,
                            message = error.message
                                ?: AppLocale.t("Canale Wi-Fi non modificato", "Wi-Fi channel not changed"),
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
                            message = AppLocale.t("DNS aggiornati", "DNS updated"),
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            dnsLoading = false,
                            message = error.message
                                ?: AppLocale.t("DNS non modificati", "DNS not changed"),
                        )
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
                            message = if (enabled) {
                                AppLocale.t("DynDNS attivo", "DynDNS on")
                            } else {
                                AppLocale.t("DynDNS disattivato", "DynDNS off")
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            dyndnsLoading = false,
                            message = error.message
                                ?: AppLocale.t("DynDNS non modificato", "DynDNS not changed"),
                        )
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
                            message = if (enabled) {
                                AppLocale.t("Wake-on-LAN attivo", "Wake-on-LAN on")
                            } else {
                                AppLocale.t("Wake-on-LAN disattivato", "Wake-on-LAN off")
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            wolLoading = false,
                            message = error.message
                                ?: AppLocale.t("Wake-on-LAN non modificato", "Wake-on-LAN not changed"),
                        )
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
                            message = if (enabled) {
                                AppLocale.t("DMZ attiva", "DMZ on")
                            } else {
                                AppLocale.t("DMZ disattivata", "DMZ off")
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            dmzLoading = false,
                            message = error.message
                                ?: AppLocale.t("DMZ non modificata", "DMZ not changed"),
                        )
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
                            message = if (dos.enabled) {
                                AppLocale.t("Protezione DoS attiva", "DoS protection on")
                            } else {
                                AppLocale.t("Protezione DoS disattivata", "DoS protection off")
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            message = error.message
                                ?: AppLocale.t("Protezione DoS non modificata", "DoS protection not changed"),
                        )
                    }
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
                            message = AppLocale.t("Regole di accesso aggiornate", "Access rules updated"),
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            accessControlLoading = false,
                            message = error.message
                                ?: AppLocale.t("Regole di accesso non modificate", "Access rules not changed"),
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
                            message = AppLocale.t("Port triggering aggiornato", "Port triggering updated"),
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            triggerLoading = false,
                            message = error.message
                                ?: AppLocale.t("Port triggering non modificato", "Port triggering not changed"),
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
                        it.copy(
                            eventLogLoading = false,
                            message = error.message
                                ?: AppLocale.t("Log non leggibile", "Log not readable"),
                        )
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
                        it.copy(
                            eventLog = emptyList(),
                            eventLogLoading = false,
                            message = AppLocale.t("Log eventi cancellato", "Event log deleted"),
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            eventLogLoading = false,
                            message = error.message
                                ?: AppLocale.t("Log non cancellato", "Log not deleted"),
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
                            message = AppLocale.t(
                                "Riavvio inviato: la Station torna tra circa un minuto",
                                "Restart sent: the Station returns in about a minute",
                            ),
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            loading = false,
                            message = error.message
                                ?: AppLocale.t("Riavvio non riuscito", "Restart failed"),
                        )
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
                            message = error.message
                                ?: AppLocale.t("Band steering non modificato", "Band steering not changed"),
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
                            message = error.message
                                ?: AppLocale.t("Port forwarding non modificato", "Port forwarding not changed"),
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
                            message = error.message
                                ?: AppLocale.t("Programmazione non modificata", "Schedule not changed"),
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
                            message = if (enabled) {
                                AppLocale.t("Firewall attivo", "Firewall on")
                            } else {
                                AppLocale.t("Firewall disattivato", "Firewall off")
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            message = error.message
                                ?: AppLocale.t("Firewall non modificato", "Firewall not changed"),
                        )
                    }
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
                            message = if (enabled) {
                                AppLocale.t("Ping consentito", "Ping allowed")
                            } else {
                                AppLocale.t("Ping bloccato", "Ping blocked")
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            message = error.message
                                ?: AppLocale.t("Firewall non modificato", "Firewall not changed"),
                        )
                    }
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
                            message = if (enabled) {
                                AppLocale.t("UPnP attivo", "UPnP on")
                            } else {
                                AppLocale.t("UPnP disattivato", "UPnP off")
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            message = error.message
                                ?: AppLocale.t("UPnP non modificato", "UPnP not changed"),
                        )
                    }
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
                            message = if (mainEnabled) {
                                AppLocale.t("Server DHCP attivo", "DHCP server on")
                            } else {
                                AppLocale.t("Server DHCP disattivato", "DHCP server off")
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            lanLoading = false,
                            message = error.message
                                ?: AppLocale.t("Server DHCP non modificato", "DHCP server not changed"),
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
                                AppLocale.t("Risparmio energetico LED attivo", "LED power saving on")
                            } else {
                                AppLocale.t("Risparmio energetico LED disattivato", "LED power saving off")
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            energyLoading = false,
                            message = error.message
                                ?: AppLocale.t("LED non modificato", "LED not changed"),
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
                            networkError = error.message
                                ?: AppLocale.t("Station non raggiungibile", "Station unreachable"),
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
                    _state.update {
                        it.copy(
                            loading = false,
                            wifi = model,
                            message = AppLocale.t("Wi-Fi aggiornato", "Wi-Fi updated"),
                        )
                    }
                    loadWifi()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            loading = false,
                            message = error.message
                                ?: AppLocale.t("Salvataggio non riuscito", "Save failed"),
                        )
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
                            message = if (blocked) {
                                AppLocale.t("Dispositivo bloccato", "Device blocked")
                            } else {
                                AppLocale.t("Dispositivo sbloccato", "Device unblocked")
                            },
                        )
                    }
                    refresh()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            message = error.message
                                ?: AppLocale.t("Operazione non riuscita", "Operation failed"),
                        )
                    }
                }
        }
    }
}
















package it.remake.station.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Carica lo stato dalla Station usando la UI web (niente pairing).
 * Con il profilo AUTO prova prima l'indirizzo di casa, poi quello remoto.
 *
 * Le sessioni dei client vengono riusate: un refresh costa una sola GET
 * (`/data/overview.json`) invece di tre richieste di login.
 */
class StationRepository(private val settings: RouterSettings) {

    /** La Station serve una richiesta alla volta: senza lock il polling scarta i POST. */
    private val mutex = Mutex()

    private val clients = mutableMapOf<String, WebStationClient>()
    private var decryptTested = false

    private fun clientFor(host: String): WebStationClient = clients.getOrPut(host) {
        WebStationClient(
            baseUrl = host,
            username = settings.username.ifBlank { RouterSettings.DEFAULT_USER },
            password = settings.password,
        )
    }

    suspend fun load(): Snapshot = mutex.withLock {
        loadLocked()
    }

    private suspend fun loadLocked(): Snapshot {        if (settings.demo) return demoSnapshot()

        val candidates = buildList {
            when (settings.mode) {
                ProfileMode.HOME -> add(settings.host)
                ProfileMode.REMOTE -> if (settings.remoteHost.isNotBlank()) add(settings.remoteHost)
                ProfileMode.AUTO -> {
                    add(settings.host)
                    if (settings.remoteHost.isNotBlank()) add(settings.remoteHost)
                }
            }
        }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        if (candidates.isEmpty()) {
            return Snapshot(
                settings.host,
                null,
                AppLocale.t("Nessun indirizzo configurato", "No address configured"),
                System.currentTimeMillis(),
            )
        }

        var lastError: String? = null
        for (host in candidates) {
            var result = clientFor(host).overview()
            if (result.isFailure) {
                // Sessione scaduta o router riavviato: una sola retry con client nuovo.
                clients.remove(host)
                result = clientFor(host).overview()
            }
            result.getOrNull()?.let { overview ->
                if (!decryptTested) {
                    decryptTested = true
                    clientFor(host).debugDecryptWifi()
                }
                return Snapshot(host, overview, null, System.currentTimeMillis())
            }
            lastError = result.exceptionOrNull()?.message
        }

        return Snapshot(
            settings.host,
            null,
            lastError ?: AppLocale.t("Station non raggiungibile", "Station unreachable"),
            System.currentTimeMillis(),
        )
    }

    private fun demoSnapshot(): Snapshot =
        Snapshot("demo", OverviewParser.parse(DemoData.OVERVIEW), null, System.currentTimeMillis())

    // ---------------------------------------------------------------- MAC filter

    suspend fun macFilter(): Result<MacFilterState> {
        if (settings.demo) return Result.success(MacFilterState(false, false, emptyList()))
        return clientFor(activeHost()).macFilter()
    }

    /**
     * Applica la lista di blocco gestita dall'app. La Station non permette di leggere le
     * regole esistenti, quindi la lista completa la tiene l'app e la invia così com'è.
     */
    suspend fun applyBlocked(rules: List<MacRule>): Result<Unit> = mutex.withLock {
        runCatching {
            if (settings.demo) return@runCatching
            val client = clientFor(activeHost())
            val state = client.macFilter().getOrThrow()
            if (state.allowListed) {
                error(
                AppLocale.t(
                    "Filtro in whitelist: va modificato a mano dalla pagina web",
                    "Whitelist filter: change it manually from the web page",
                ),
            )
            }
            client.saveMacFilter(
                MacFilterState(
                    enabled = rules.isNotEmpty(),
                    allowListed = false,
                    rules = rules,
                ),
            ).getOrThrow()
        }
    }

    private fun activeHost(): String = when (settings.mode) {
        ProfileMode.HOME -> settings.host
        ProfileMode.REMOTE -> settings.remoteHost.ifBlank { settings.host }
        ProfileMode.AUTO -> settings.host
    }

    /** Solo diagnostica: verifica che il decifratore SJCL funzioni. */
    suspend fun debugDecrypt(): Boolean = clientFor(activeHost()).debugDecryptWifi()

    // ---------------------------------------------------------------- Wi-Fi

    suspend fun wifi(): Result<WifiGeneral> = clientFor(activeHost()).wifiGeneral()

    suspend fun networkStatus(): Result<NetworkStatus> = clientFor(activeHost()).networkStatus()

    suspend fun bandSteering(): Result<BandSteeringInfo> = clientFor(activeHost()).bandSteering()



    suspend fun setBandSteering(info: BandSteeringInfo): Result<Unit> =
        clientFor(activeHost()).setBandSteering(info)

    suspend fun security(): Result<SecuritySettings> = clientFor(activeHost()).security()

    suspend fun portForwarding(): Result<List<PortForwardRule>> = clientFor(activeHost()).portForwarding()

    suspend fun setPortForwarding(rules: List<PortForwardRule>): Result<Unit> =
        clientFor(activeHost()).setPortForwarding(rules)

    suspend fun setFirewall(enabled: Boolean, allowPing: Boolean): Result<Unit> =
        clientFor(activeHost()).setFirewall(enabled, allowPing)

    suspend fun setUpnp(enabled: Boolean): Result<Unit> = clientFor(activeHost()).setUpnp(enabled)

    suspend fun lanSettings(): Result<LanSettings> = clientFor(activeHost()).lanSettings()

    suspend fun setDhcp(mainEnabled: Boolean, guestEnabled: Boolean): Result<Unit> =
        mutex.withLock {
            clientFor(activeHost()).setDhcp(mainEnabled, guestEnabled)
        }

    suspend fun energySettings(): Result<EnergySettings> = clientFor(activeHost()).energySettings()

    suspend fun setLedSaving(enabled: Boolean): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).setLedSaving(enabled)
    }

    suspend fun wifiSchedule(): Result<WifiScheduleInfo> = clientFor(activeHost()).wifiSchedule()

    suspend fun setWifiSchedule(enabled: Boolean, rules: List<WifiScheduleRule>): Result<Unit> =
        clientFor(activeHost()).setWifiSchedule(enabled, rules)


    suspend fun restart() = clientFor(activeHost()).restartStation()

    suspend fun saveWifi(model: WifiGeneral): Result<Unit> = mutex.withLock {
        // La Station accetta scritture solo da una sessione appena aperta: rinnoviamo il client.
        clients.remove(activeHost())
        clientFor(activeHost()).saveWifiGeneral(model)
    }

    /** Diagnostica: risalva gli stessi valori per verificare la catena di scrittura. */
    suspend fun debugSaveSame(): Result<Unit> = runCatching {
        val model = clientFor(activeHost()).wifiGeneral().getOrThrow()
        clientFor(activeHost()).saveWifiGeneral(model).getOrThrow()
    }

    /** Diagnostica: cambia l'SSID ospiti di una lettera (X) e salva. */
    suspend fun debugToggleGuest(): Result<Unit> = mutex.withLock {
        runCatching {
            val client = clientFor(activeHost())
            val model = client.wifiGeneral().getOrThrow()
            val current = model.guest.ssid
            val target = if (current.endsWith("X")) current.dropLast(1) else current + "X"
            android.util.Log.d("StationWifi", "debug toggle '$current' -> len ${target.length}")
            client.saveWifiGeneral(
                model.withGuest(target, model.guest.password, model.guest.enabled),
            ).getOrThrow()
        }
    }

    // ---------------------------------------------------------------- funzioni avanzate

    suspend fun eventLog(): Result<List<EventLogEntry>> = clientFor(activeHost()).eventLog()

    suspend fun deleteEventLog(): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).deleteEventLog()
    }

    suspend fun wps(): Result<WpsState> = clientFor(activeHost()).wps()

    suspend fun setWps(enabled: Boolean, appliedTo: String): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).setWps(enabled, appliedTo)
    }

    suspend fun startWpsPair(): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).startWpsPair()
    }

    suspend fun stopWpsPair(): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).stopWpsPair()
    }

    suspend fun wpsPairStatus(): Result<Boolean> = clientFor(activeHost()).wpsPairStatus()

    suspend fun dns(fallback: NetworkStatus? = null): Result<DnsSettings> =
        clientFor(activeHost()).dns(fallback)

    suspend fun setDns(
        auto: Boolean,
        configureAll: Boolean,
        ip4Primary: String,
        ip4Secondary: String,
        ip6Primary: String,
        ip6Secondary: String,
    ): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).setDns(auto, configureAll, ip4Primary, ip4Secondary, ip6Primary, ip6Secondary)
    }

    suspend fun dyndns(): Result<DynDnsSettings> = clientFor(activeHost()).dyndns()

    suspend fun setDynDns(
        enabled: Boolean,
        provider: String,
        domain: String,
        account: String,
        password: String,
    ): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).setDynDns(enabled, provider, domain, account, password)
    }

    suspend fun wol(): Result<WolSettings> = clientFor(activeHost()).wol()

    suspend fun setWol(enabled: Boolean, publicPort: String, lanPort: String): Result<Unit> =
        mutex.withLock {
            clientFor(activeHost()).setWol(enabled, publicPort, lanPort)
        }

    suspend fun dmz(): Result<DmzSettings> = clientFor(activeHost()).dmz()

    suspend fun setDmz(enabled: Boolean, ip: String): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).setDmz(enabled, ip)
    }

    suspend fun setDos(dos: DosSettings): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).setDos(dos)
    }

    suspend fun accessControl(): Result<AccessControlInfo> = clientFor(activeHost()).accessControl()

    suspend fun setAccessControl(rules: List<AccessControlRule>): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).setAccessControl(rules)
    }

    suspend fun wifiAdvanced(): Result<WifiAdvancedSettings> = clientFor(activeHost()).wifiAdvanced()

    suspend fun setWifiChannel24(channel: String, bandwidth: String): Result<Unit> =
        mutex.withLock {
            clientFor(activeHost()).setWifiChannel24(channel, bandwidth)
        }

    suspend fun setWifiChannel5(channel: String, bandwidth: String): Result<Unit> =
        mutex.withLock {
            clientFor(activeHost()).setWifiChannel5(channel, bandwidth)
        }

    suspend fun portTriggers(): Result<List<PortTriggerRule>> = clientFor(activeHost()).portTriggers()

    suspend fun setPortTriggers(triggers: List<PortTriggerRule>): Result<Unit> = mutex.withLock {
        clientFor(activeHost()).setPortTriggers(triggers)
    }
}


















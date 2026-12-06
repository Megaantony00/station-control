package it.remake.station.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Client per la UI web della Station (Sercomm/Vodafone), l'unica via che non
 * richiede il pairing con certificato.
 *
 * Protocollo ricostruito il 17/11/2026, vedi docs/web-api.md.
 */
class WebStationClient(
    private val baseUrl: String,
    private val username: String,
    private val password: String,
) {

    private var sessionId: String? = null
    private var csrf: String? = null
    private var cachedWifiCsrf: String? = null
    private var passwordSaltHex: String? = null

    suspend fun login(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val loginPage = request("GET", "/login.html").getOrThrow()
            csrf = extractCsrf(loginPage)
                ?: error(AppLocale.t("csrf non trovato", "csrf not found"))
            val token = csrf!!

            val lang = request(
                "GET",
                "/data/user_lang.json?_=${System.currentTimeMillis()}&csrf_token=$token",
            ).getOrThrow()
            val encKey = extractValue(lang, "encryption_key")
                ?: error(AppLocale.t("encryption_key non trovata", "encryption_key not found"))
            passwordSaltHex = extractValue(lang, "salt")

            val h1 = hmacHex("\$1\$SERCOMM\$", password)
            val pwd = hmacHex(encKey, h1)

            val body = "LoginName=${encode(username)}&LoginPWD=$pwd"
            val response = request(
                method = "POST",
                path = "/data/login.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                body = body,
            ).getOrThrow()

            when {
                response.contains("\"1\"") -> Unit
                response.contains("\"2\"") -> error(
                    AppLocale.t(
                        "Un utente è già collegato alla Station",
                        "A user is already connected to the Station",
                    ),
                )
                response.contains("\"3\"") || response.contains("\"4\"") -> error(
                    AppLocale.t("Password errata", "Wrong password"),
                )
                response.contains("\"5\"") ->
                    error(
                        AppLocale.t(
                            "Accesso rifiutato (5): controlla utente/password o chiudi la sessione web della Station",
                            "Access denied (5): check username/password or close the Station web session",
                        ),
                    )
                else -> error(
                    AppLocale.t(
                        "Login rifiutato: ${response.trim().take(40)}",
                        "Login rejected: ${response.trim().take(40)}",
                    ),
                )
            }

            // Il csrf cambia dopo il login: si rilegge dalla pagina principale.
            val overview = request("GET", "/overview.html").getOrThrow()
            csrf = extractCsrf(overview) ?: csrf
        }
    }

    suspend fun overview(): Result<Overview> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = csrf
                ?: error(AppLocale.t("sessione non inizializzata", "session not initialized"))
            val json = request(
                "GET",
                "/data/overview.json?_=${System.currentTimeMillis()}&csrf_token=$token",
            ).getOrThrow()
            OverviewParser.parse(json)
        }
    }

    /** Regole del filtro MAC attualmente configurate. */
    suspend fun macFilter(): Result<MacFilterState> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val stamp = System.currentTimeMillis()
            val state = request("GET", "/data/wifi_mac_filter.json?_=$stamp&csrf_token=$token")
                .getOrElse { "" }
            val list = request(
                "GET",
                "/data/wifi_mac_filter.list.json?_=$stamp&csrf_token=$token",
                lenientRead = true,
            ).getOrElse { "" }
            if (state.isEmpty() && list.isEmpty()) {
                error(AppLocale.t("filtro MAC non leggibile", "MAC filter not readable"))
            }
            MacFilterParser.parse(state, list)
        }
    }

    /** Salva la lista completa (il firmware non ha un "aggiungi": sovrascrive). */
    suspend fun saveMacFilter(state: MacFilterState): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val json = state.rules.joinToString(",", "[", "]") { rule ->
                "{\"macfilter_name\":\"${rule.name.replace("\"", "'")}\"," +
                    "\"macfilter_mac\":\"${rule.mac}\"}"
            }
            val body = buildString {
                append("macFilterFiltering=").append(if (state.enabled) "1" else "0")
                append("&mac_filtering_guest=").append(if (state.guestEnabled) "1" else "0")
                append("&macFilterList=").append(URLEncoder.encode(json, "UTF-8"))
                append("&access_listed=").append(if (state.allowListed) "1" else "0")
                append("&macFilterList_guest=").append(URLEncoder.encode("[]", "UTF-8"))
                append("&access_listed_guest=0")
            }
            val response = request(
                "POST",
                "/data/wifi_mac_filter.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                body,
            ).getOrThrow()
            if (!response.contains("\"1\"")) {
                error(
                AppLocale.t(
                    "La Station ha rifiutato la modifica (risposta: ${response.trim().take(30)})",
                    "The Station rejected the change (response: ${response.trim().take(30)})",
                ),
            )
            }
        }
    }

    /** Il csrf delle pagine dati è diverso da quello del login: si prende da wifi.html. */
    private suspend fun wifiCsrf(): String {
        // Sempre fresco: la Station ruota il token e un valore vecchio fa scartare la scrittura.
        var page = request("GET", "/wifi.html").getOrElse { "" }
        var fromPage = extractCsrf(page)
        android.util.Log.d(
            "StationWifi",
            "wifiCsrf page_len=${page.length} from_page=${fromPage != null}",
        )
        if (page.length < 1000 || fromPage == null) {
            // Sessione scaduta: la Station risponde vuoto (o con la pagina di login).
            android.util.Log.d("StationWifi", "sessione scaduta, rifaccio il login")
            login().getOrThrow()
            page = request("GET", "/wifi.html").getOrElse { "" }
            fromPage = extractCsrf(page)
            android.util.Log.d(
                "StationWifi",
                "wifiCsrf dopo login page_len=${page.length} from_page=${fromPage != null}",
            )
        }
        val token = fromPage ?: csrf
            ?: error(AppLocale.t("csrf non disponibile", "csrf not available"))
        cachedWifiCsrf = token
        return token
    }

    /**
     * Il salt della Station cambia nel tempo (dopo un riavvio o dopo un salvataggio):
     * se resta quello del login la Station non riesce a decifrare e scarta la scrittura
     * con una risposta 200 vuota.
     */
    private fun refreshCrypto() {
        val token = csrf ?: return
        val lang = request(
            "GET",
            "/data/user_lang.json?_=${System.currentTimeMillis()}&csrf_token=$token",
        ).getOrElse { return }
        val fresh = extractValue(lang, "salt")
        if (fresh != null && fresh != passwordSaltHex) {
            android.util.Log.d("StationWifi", "salt cambiato: $passwordSaltHex -> $fresh")
            passwordSaltHex = fresh
        }
    }

    // ---------------------------------------------------------------- Wi-Fi

    /** Riavvio della Station: campo "restart_device" della pagina Status & Support. */
    suspend fun restartStation(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            request(
                "POST",
                "/data/statussupportrestart.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                "restart_device=1",
            ).getOrThrow()
            Unit
        }
    }

    /** Band steering: stato e dispositivi con banda fissa. */
    suspend fun bandSteering(): Result<BandSteeringInfo> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val stamp = System.currentTimeMillis()
            val state = request(
                "GET",
                "/data/wifi_band_steering.json?_=$stamp&csrf_token=$token",
            ).getOrThrow()
            val list = request(
                "GET",
                "/data/wifi_band_steering_list.json?_=$stamp&csrf_token=$token",
            ).getOrElse { "[]" }
            BandSteeringInfo.parse(state, list)
        }
    }

    /**
     * Scrive l'intero stato del band steering. La lista dei dispositivi esclusi
     * va inviata sempre completa (la Station la sovrascrive).
     */
    suspend fun setBandSteering(info: BandSteeringInfo): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val body = buildString {
                append("band_steering_enable=").append(if (info.enabled) "1" else "0")
                append("&macOnOff=").append(if (info.macEnabled) "1" else "0")
                if (info.macEnabled) {
                    val json = info.devices.joinToString(",", "[", "]") { device ->
                        "{\"name\":\"${device.name.replace("\"", "'")}\",\"mac\":\"${device.mac}\"}"
                    }
                    append("&mac_list=").append(URLEncoder.encode(json, "UTF-8"))
                }
            }
            val response = request(
                "POST",
                "/data/wifi_band_steering.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                body,
            ).getOrThrow()
            if (!response.contains("1")) {
                error(AppLocale.t("La Station ha rifiutato il band steering", "The Station rejected band steering"))
            }
        }
    }

    /** Scrive la programmazione Wi-Fi completa. */
    suspend fun setWifiSchedule(enabled: Boolean, rules: List<WifiScheduleRule>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (sessionId == null) login().getOrThrow()
                val token = wifiCsrf()
                val plan = WifiScheduleInfo(enabled, rules).planJson()
                val body = "ScheduleFunction=${if (enabled) "1" else "0"}" +
                    "&ScheduleList=" + URLEncoder.encode(plan, "UTF-8")
                val response = request(
                    "POST",
                    "/data/wifi_schedule.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                    body,
                ).getOrThrow()
                if (!response.contains("1")) {
                error(AppLocale.t("La Station ha rifiutato la programmazione", "The Station rejected the schedule"))
            }
            }
        }

    /** Firewall e UPnP. */
    suspend fun security(): Result<SecuritySettings> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val stamp = System.currentTimeMillis()
            val firewall = request(
                "GET",
                "/data/internet_firewall.json?_=$stamp&csrf_token=$token",
            ).getOrThrow()
            val upnp = request(
                "GET",
                "/data/internet_upnp.json?_=$stamp&csrf_token=$token",
            ).getOrElse { "[]" }
            SecuritySettings.parse(firewall, upnp)
        }
    }

    suspend fun setFirewall(enabled: Boolean, allowPing: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (sessionId == null) login().getOrThrow()
                val token = wifiCsrf()
                val body = "firewallContent=${if (enabled) "1" else "0"}" +
                    "&firewallAllowPing=${if (allowPing) "1" else "0"}"
                val response = request(
                    "POST",
                    "/data/internet_firewall.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                    body,
                ).getOrThrow()
                if (!response.contains("1")) {
                error(AppLocale.t("La Station ha rifiutato il firewall", "The Station rejected the firewall"))
            }
            }
        }

    suspend fun setUpnp(enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val response = request(
                "POST",
                "/data/internet_upnp.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                "upnp=${if (enabled) "1" else "0"}",
            ).getOrThrow()
            if (!response.contains("1")) {
                error(AppLocale.t("La Station ha rifiutato l'UPnP", "The Station rejected UPnP"))
            }
        }
    }

    // ---------------------------------------------------------------- LAN / DHCP

    private suspend fun settingsCsrf(): String {
        var page = request("GET", "/settings.html", refererPath = "/settings.html").getOrElse { "" }
        var token = extractCsrf(page)
        if (page.length < 1000 || token == null) {
            login().getOrThrow()
            page = request("GET", "/settings.html", refererPath = "/settings.html").getOrElse { "" }
            token = extractCsrf(page)
        }
        return token ?: csrf
            ?: error(AppLocale.t("csrf settings non disponibile", "settings csrf not available"))
    }

    suspend fun lanSettings(): Result<LanSettings> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = settingsCsrf()
            val raw = request(
                "GET",
                "/data/settings_lan.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                refererPath = "/settings.html",
            ).getOrThrow()
            val map = flattenStationJson(raw)
            if (map.isEmpty()) {
                error(AppLocale.t("Impostazioni LAN non leggibili", "LAN settings not readable"))
            }
            LanSettings(
                dhcpEnabled = map["LanDHCP"] == "1",
                guestDhcpEnabled = map["LanDHCP_guest"] == "1",
                raw = map,
            )
        }
    }

    suspend fun setDhcp(mainEnabled: Boolean, guestEnabled: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (sessionId == null) login().getOrThrow()
                val token = settingsCsrf()
                val raw = request(
                    "GET",
                    "/data/settings_lan.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                    refererPath = "/settings.html",
                ).getOrThrow()
                val map = flattenStationJson(raw)
                if (map.isEmpty()) {
                error(AppLocale.t("Impostazioni LAN non leggibili", "LAN settings not readable"))
            }
                val fields = map.toMutableMap()
                fields["LanDHCP"] = if (mainEnabled) "1" else "0"
                if (map.containsKey("LanDHCP_guest")) {
                    fields["LanDHCP_guest"] = if (guestEnabled) "1" else "0"
                }
                val body = fields.entries.joinToString("&") { (key, value) -> "$key=${encode(value)}" }
                val response = request(
                    "POST",
                    "/data/settings_lan.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                    body,
                    refererPath = "/settings.html",
                ).getOrThrow()
                expectOk(response, "DHCP non modificato")
                val check = lanSettings().getOrThrow()
                if (check.dhcpEnabled != mainEnabled ||
                    (map.containsKey("LanDHCP_guest") && check.guestDhcpEnabled != guestEnabled)
                ) {
                    error(AppLocale.t("La Station non ha applicato il DHCP", "The Station did not apply DHCP"))
                }
            }
        }

    // ---------------------------------------------------------------- energia / LED

    suspend fun energySettings(): Result<EnergySettings> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = settingsCsrf()
            val raw = request(
                "GET",
                "/data/settings_energy_settings.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                refererPath = "/settings.html",
            ).getOrThrow()
            val map = flattenStationJson(raw)
            if (map.isEmpty()) {
                error(AppLocale.t("Impostazioni energia non leggibili", "Power settings not readable"))
            }
            EnergySettings(
                // 0 = risparmio energetico LED attivo (LED fissi spenti), 1 = LED normali.
                ledSavingEnabled = map["led_status"] == "0",
                usbPortEnabled = map["usb_port"] == "1",
                fxsEnabled = map["fxs_status"] == "1",
                cpuPowerSaving = map["cpu_power_saving_status"] == "1",
                raw = map,
            )
        }
    }

    /**
     * `led_status = 0` significa risparmio energetico LED attivo: spegne i LED fissi,
     * restano accesi Power e i LED lampeggianti. `led_status = 1` sono LED normali.
     * `led_power`/`led_power_brightness` sono letti ma la scrittura è commentata nella UI.
     */
    suspend fun setLedSaving(enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = settingsCsrf()
            val raw = request(
                "GET",
                "/data/settings_energy_settings.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                refererPath = "/settings.html",
            ).getOrThrow()
            val map = flattenStationJson(raw)
            if (map.isEmpty()) {
                error(AppLocale.t("Impostazioni energia non leggibili", "Power settings not readable"))
            }
            val fields = listOf(
                "usb_port" to (map["usb_port"] ?: "0"),
                "led_status" to if (enabled) "0" else "1",
                "fxs_status" to (map["fxs_status"] ?: "0"),
                "cpu_power_saving_status" to
                    (map["cpu_power_saving_status"]?.takeIf { it.isNotBlank() } ?: "0"),
            )
            val body = fields.joinToString("&") { (key, value) -> "$key=${encode(value)}" }
            val response = request(
                "POST",
                "/data/settings_energy_settings.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                body,
                refererPath = "/settings.html",
            ).getOrThrow()
            expectOk(response, "LED non modificato")
            val check = energySettings().getOrThrow()
            if (check.ledSavingEnabled != enabled) {
                error(AppLocale.t("La Station non ha applicato il LED status", "The Station did not apply LED status"))
            }
        }
    }

    /** Port forwarding: legge e riscrive l'intera lista (la Station non ha "aggiungi"). */
    suspend fun portForwarding(): Result<List<PortForwardRule>> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val json = request(
                "GET",
                "/data/internet_port_mappin.json?_=${System.currentTimeMillis()}&csrf_token=$token",
            ).getOrThrow()
            PortForwardRule.parse(json)
        }
    }

    suspend fun setPortForwarding(rules: List<PortForwardRule>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (sessionId == null) login().getOrThrow()
                val token = wifiCsrf()
                // Le regole di triggering non si toccano: si rimandano come sono.
                val triggers = request(
                    "GET",
                    "/data/internet_port_mappin_trigger.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                ).getOrElse { "[]" }
                val triggerJson = runCatching {
                    org.json.JSONArray(triggers.trim()).toString()
                }.getOrDefault("[]")
                val body = "PortMappingEditData=" +
                    URLEncoder.encode(PortForwardRule.toJson(rules), "UTF-8") +
                    "&PortMappingTriggerEditData=" + URLEncoder.encode(triggerJson, "UTF-8")
                val response = request(
                    "POST",
                    "/data/internet_port_mappin.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                    body,
                ).getOrThrow()
                if (!response.contains("1")) {
                error(AppLocale.t("La Station ha rifiutato la regola", "The Station rejected the rule"))
            }
            }
        }

    /** Programmazione Wi-Fi: solo lettura (la modifica si fa nella pagina della Station). */
    suspend fun wifiSchedule(): Result<WifiScheduleInfo> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val stamp = System.currentTimeMillis()
            val state = request(
                "GET",
                "/data/wifi_schedule.json?_=$stamp&csrf_token=$token",
            ).getOrThrow()
            val plan = request(
                "GET",
                "/data/wifi_schedule_plan.json?_=$stamp&csrf_token=$token",
            ).getOrElse { "[]" }
            WifiScheduleInfo.parse(state, plan)
        }
    }


    /** Stato rete e sistema (pagina "Status & Support"). */
    suspend fun networkStatus(): Result<NetworkStatus> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val json = request(
                "GET",
                "/data/statussupportstatus.json?_=${System.currentTimeMillis()}&csrf_token=$token",
            ).getOrThrow()
            StatusParser.parse(json)
        }
    }

    suspend fun wifiGeneral(): Result<WifiGeneral> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            refreshCrypto()
            val raw = request(
                "GET",
                "/data/wifi_general.json?_=${System.currentTimeMillis()}&csrf_token=$token",
            ).getOrThrow()
            val salt = passwordSaltHex ?: error(AppLocale.t("salt assente", "missing salt"))
            WifiGeneralParser.parse(Sjcl.decrypt(raw, salt, password))
        }
    }

    suspend fun saveWifiGeneral(model: WifiGeneral): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            // Il salt puo' essere cambiato dall'ultimo login: senza quello giusto la POST viene scartata.
            refreshCrypto()
            val raw = model.raw
            val body = buildString {
                fun add(key: String, value: String) {
                    if (isNotEmpty()) append('&')
                    append(key).append('=').append(URLEncoder.encode(value, "UTF-8"))
                }
                add("wifi_network_onoff", raw["wifi_network_onoff"] ?: "0")
                add("wifi_network_onoff_5g", raw["wifi_network_onoff_5g"] ?: "0")
                add("select_frenquency", raw["select_frenquency"] ?: "0")
                add("select_5g_frenquency", raw["select_5g_frenquency"] ?: "0")
                add("wifi_network_onoff_guest", raw["wifi_network_onoff_guest"] ?: "0")
                if (raw["wifi_network_onoff"] == "1") {
                    add("wifi_ssid", raw["wifi_ssid"].orEmpty())
                    add("wifi_broadcast_ssid", raw["wifi_broadcast_ssid"] ?: "1")
                    add("wifi_password", raw["wifi_password"].orEmpty())
                    add("wifi_protection", raw["wifi_protection"].orEmpty())
                }
                if (raw["wifi_network_onoff_5g"] == "1") {
                    add("wifi_ssid_5g", raw["wifi_ssid_5g"].orEmpty())
                    add("wifi_broadcast_ssid_5g", raw["wifi_broadcast_ssid_5g"] ?: "1")
                    add("wifi_password_5g", raw["wifi_password_5g"].orEmpty())
                    add("wifi_protection_5g", raw["wifi_protection_5g"].orEmpty())
                }
                if (raw["wifi_network_onoff_guest"] == "1") {
                    add("wifi_ssid_guest", raw["wifi_ssid_guest"].orEmpty())
                    add("wifi_broadcast_ssid_guest", raw["wifi_broadcast_ssid_guest"] ?: "1")
                    add("wifi_Frenquency_guest", raw["wifi_Frenquency_guest"] ?: "0")
                    add("wifi_protection_guest", raw["wifi_protection_guest"].orEmpty())
                    add("wifi_password_guest", raw["wifi_password_guest"].orEmpty())
                }
            }
            val encrypted = Sjcl.encrypt(
                plainText = body,
                passwordSaltHex = passwordSaltHex ?: error(AppLocale.t("salt assente", "missing salt")),
                password = password,
            )
            android.util.Log.d("StationWifi", "POST body=${body.length} enc=${encrypted.length}")
            android.util.Log.d(
                "StationWifi",
                "BODYKEYS " + body.split("&").joinToString("|") { seg ->
                    val k = seg.substringBefore('=')
                    k + ":" + (seg.length - k.length - 1)
                },
            )
            android.util.Log.d("StationWifi", "salt=${passwordSaltHex}")
            android.util.Log.d("StationWifi", "env=$encrypted")
            val resp = request(
                "POST",
                "/data/wifi_general.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                encrypted,
            ).getOrThrow()
            android.util.Log.d("StationWifi", "POST ok resp_len=${resp.length}")

            // Verifica: rilegge e confronta tutti gli SSID (la risposta è cifrata, non affidabile).
            // Verifica: rilegge e confronta tutti gli SSID. La Station applica con qualche
            // secondo di ritardo, quindi si riprova un paio di volte.
            var check = wifiGeneral().getOrThrow()
            var attempts = 0
            while (attempts < 3 &&
                (check.b24.ssid != model.b24.ssid ||
                    check.b5.ssid != model.b5.ssid ||
                    check.guest.ssid != model.guest.ssid)
            ) {
                attempts++
                kotlinx.coroutines.delay(1500)
                check = wifiGeneral().getOrThrow()
            }
            android.util.Log.d(
                "StationWifi",
                "verify 2.4=${check.b24.ssid.length}/${model.b24.ssid.length} " +
                    "5=${check.b5.ssid.length}/${model.b5.ssid.length} " +
                    "guest=${check.guest.ssid.length}/${model.guest.ssid.length} tentativi=$attempts",
            )
            val unchanged = check.b24.ssid == model.b24.ssid &&
                check.b5.ssid == model.b5.ssid &&
                check.guest.ssid == model.guest.ssid
            if (!unchanged) {
                error(AppLocale.t("La Station non ha applicato le modifiche", "The Station did not apply the changes"))
            }
        }
    }

    // ---------------------------------------------------------------- pagine avanzate

    private fun formBody(fields: List<Pair<String, String>>): String =
        fields.joinToString("&") { (key, value) -> "$key=${encode(value)}" }

    private suspend fun postForm(path: String, fields: List<Pair<String, String>>): String {
        if (sessionId == null) login().getOrThrow()
        val token = wifiCsrf()
        return request(
            "POST",
            "$path?_=${System.currentTimeMillis()}&csrf_token=$token",
            formBody(fields),
        ).getOrThrow()
    }

    private fun expectOk(response: String, message: String) {
        val trimmed = response.trim()
        // Alcune pagine della Station applicano la modifica ma chiudono la connessione
        // senza corpo (HTTP 200 vuoto). In quel caso la verifica è la rilettura.
        if (trimmed.isEmpty()) return
        if (!trimmed.contains("1")) {
            error(
                AppLocale.t(
                    "$message (risposta: $trimmed)",
                    "$message (response: $trimmed)",
                ).take(80),
            )
        }
    }

    private fun unwrapEnvelope(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("[")) return trimmed
        val array = runCatching { JSONArray(trimmed) }.getOrNull() ?: return trimmed
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.has("ct")) return obj.toString()
        }
        return trimmed
    }

    suspend fun eventLog(): Result<List<EventLogEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val stamp = System.currentTimeMillis()
            val all = request(
                "GET",
                "/data/statussupporteventlog.json?_=$stamp&lang=en&csrf_token=$token",
            ).getOrElse { "[]" }
            val errors = request(
                "GET",
                "/data/statussupporteventlog_error.json?_=$stamp&lang=en&csrf_token=$token",
            ).getOrElse { "[]" }
            EventLogEntry.parse(all, errors)
        }
    }

    suspend fun deleteEventLog(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val response = postForm(
                "/data/statussupporteventlog.json",
                listOf("delete_all_log" to "1"),
            )
            expectOk(
                response,
                AppLocale.t("La Station non ha cancellato il log", "The Station did not delete the log"),
            )
        }
    }

    // ---------------------------------------------------------------- WPS

    suspend fun wps(): Result<WpsState> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val stamp = System.currentTimeMillis()
            val wps = request(
                "GET",
                "/data/wifi_wps.json?_=$stamp&csrf_token=$token",
            ).getOrThrow()
            val superWifi = request(
                "GET",
                "/data/wifi_super_wifi.json?_=$stamp&csrf_token=$token",
            ).getOrElse { "[]" }
            WpsState.parse(wps, superWifi)
        }
    }

    suspend fun setWps(enabled: Boolean, appliedTo: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fields = mutableListOf(
                    "wps_24g_onoff" to if (enabled) "1" else "0",
                    "wps_5g_onoff" to if (enabled) "1" else "0",
                )
                if (enabled) fields.add("wps_applied_to" to appliedTo)
                val response = postForm("/data/wifi_wps.json", fields)
                expectOk(response, "WPS non modificato")
            }
        }

    suspend fun startWpsPair(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val response = postForm(
                "/data/wifi_wps.json",
                listOf("WPSPairToDeviceOnOff" to "1"),
            )
            expectOk(response, "Accoppiamento WPS non avviato")
        }
    }

    suspend fun stopWpsPair(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val response = postForm(
                "/data/wifi_wps.json",
                listOf("WPSPairToDeviceOnOff" to "0"),
            )
            expectOk(response, "Accoppiamento WPS non annullato")
        }
    }

    suspend fun wpsPairStatus(): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val response = postForm(
                "/data/wifi_wps.json",
                listOf("WPSGetPairStatus" to ""),
            )
            response.contains("\"1\"") || response.trim() == "1"
        }
    }

    // ---------------------------------------------------------------- DNS

    suspend fun dns(fallback: NetworkStatus? = null): Result<DnsSettings> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (sessionId == null) login().getOrThrow()
                val token = wifiCsrf()
                val raw = request(
                    "GET",
                    "/data/internet_dns.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                ).getOrThrow()
                DnsSettings.parse(raw, fallback)
            }
        }

    suspend fun setDns(
        auto: Boolean,
        configureAll: Boolean,
        ip4Primary: String,
        ip4Secondary: String,
        ip6Primary: String,
        ip6Secondary: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val fields = mutableListOf("secure_dns_enable" to if (auto) "1" else "0")
            if (!auto) {
                fields.add("configure_dns_enable" to if (configureAll) "1" else "0")
                if (configureAll) {
                    fields.add("ip4_pri_dns_addr" to ip4Primary)
                    fields.add("ip4_sec_dns_addr" to ip4Secondary)
                    if (ip6Primary.isNotBlank()) fields.add("ip6_pri_dns_addr" to ip6Primary)
                    if (ip6Secondary.isNotBlank()) fields.add("ip6_sec_dns_addr" to ip6Secondary)
                }
            }
            val response = postForm("/data/internet_dns.json", fields)
            expectOk(response, "DNS non modificato")

            // La Station può accettare la POST ma ignorarla (es. Secure Net attivo).
            val check = dns().getOrThrow()
            val applied = if (auto) {
                check.auto
            } else if (configureAll) {
                !check.auto &&
                    check.ip4Primary.trim() == ip4Primary.trim() &&
                    check.ip4Secondary.trim() == ip4Secondary.trim() &&
                    check.configureAll
            } else {
                !check.auto
            }
            if (!applied) {
                error(
                    AppLocale.t(
                        "La Station non ha applicato i DNS (possibile Secure Net attivo)",
                        "The Station did not apply DNS (Secure Net may be active)",
                    ),
                )
            }
        }
    }

    // ---------------------------------------------------------------- DynDNS

    suspend fun dyndns(): Result<DynDnsSettings> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            refreshCrypto()
            val raw = request(
                "GET",
                "/data/internet_dyndns.json?_=${System.currentTimeMillis()}&csrf_token=$token",
            ).getOrThrow()
            val salt = passwordSaltHex ?: error(AppLocale.t("salt assente", "missing salt"))
            DynDnsSettings.parse(Sjcl.decrypt(unwrapEnvelope(raw), salt, password))
        }
    }

    suspend fun setDynDns(
        enabled: Boolean,
        provider: String,
        domain: String,
        account: String,
        passwordValue: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            refreshCrypto()
            val plain = formBody(
                listOf(
                    "internetdyndnsDNS" to if (enabled) "1" else "0",
                    "internetdyndnsProvider" to provider,
                    "internetdyndnsDomainName" to domain,
                    "internetdyndnsAccount" to account,
                    "internetdyndnsPassword" to passwordValue,
                ),
            )
            val encrypted = Sjcl.encrypt(
                plainText = plain,
                passwordSaltHex = passwordSaltHex ?: error(AppLocale.t("salt assente", "missing salt")),
                password = password,
            )
            val response = request(
                "POST",
                "/data/internet_dyndns.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                encrypted,
            ).getOrThrow()

            // Le scritture SJCL della Station rispondono spesso 200 con corpo vuoto:
            // la verifica vera è rileggere e confrontare i valori.
            var check = dyndns().getOrThrow()
            var attempts = 0
            while (attempts < 3 &&
                (check.enabled != enabled ||
                    check.provider != provider ||
                    check.domain != domain ||
                    check.account != account)
            ) {
                attempts++
                kotlinx.coroutines.delay(1_000)
                check = dyndns().getOrThrow()
            }
            val applied = check.enabled == enabled &&
                check.provider == provider &&
                check.domain == domain &&
                check.account == account
            if (!applied) {
                error(
                    AppLocale.t(
                        "La Station non ha applicato il DynDNS" +
                            if (response.isNotBlank()) " (risposta: ${response.trim().take(30)})" else "",
                        "The Station did not apply DynDNS" +
                            if (response.isNotBlank()) " (response: ${response.trim().take(30)})" else "",
                    ),
                )
            }
        }
    }

    // ---------------------------------------------------------------- Wake-on-LAN

    suspend fun wol(): Result<WolSettings> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            WolSettings.parse(
                request(
                    "GET",
                    "/data/internet_wolan.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                ).getOrThrow(),
            )
        }
    }

    suspend fun setWol(enabled: Boolean, publicPort: String, lanPort: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fields = mutableListOf("wolan" to if (enabled) "1" else "0")
                if (enabled) {
                    fields.add("public_port" to publicPort)
                    fields.add("lan_port" to lanPort)
                }
                val response = postForm("/data/internet_wolan.json", fields)
                expectOk(response, "Wake-on-LAN non modificato")
            }
        }

    // ---------------------------------------------------------------- DMZ

    suspend fun dmz(): Result<DmzSettings> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            DmzSettings.parse(
                request(
                    "GET",
                    "/data/internet_dmz.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                ).getOrThrow(),
            )
        }
    }

    suspend fun setDmz(enabled: Boolean, ip: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (enabled) {
                val check = postForm(
                    "/data/internet_dmz.json",
                    listOf("chk_dmz_ip" to ip),
                )
                expectOk(check, "IP non valido per la DMZ")
            }
            val response = postForm(
                "/data/internet_dmz.json",
                listOf(
                    "dmz_enable" to if (enabled) "1" else "0",
                    "dmz_ip" to ip,
                ),
            )
            expectOk(response, "DMZ non modificata")
        }
    }

    // ---------------------------------------------------------------- DoS

    suspend fun setDos(dos: DosSettings): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val fields = mutableListOf("DoS" to if (dos.enabled) "1" else "0")
            if (dos.enabled) {
                dos.rules.forEach { fields.add(it.key to if (it.enabled) "1" else "0") }
                dos.rules.filter { it.enabled && it.thresholdKey != null }.forEach {
                    fields.add(it.thresholdKey!! to it.threshold)
                }
            }
            val response = postForm("/data/internet_firewall.json", fields)
            expectOk(
                response,
                AppLocale.t("Protezione DoS non modificata", "DoS protection not changed"),
            )
        }
    }

    // ---------------------------------------------------------------- controllo accessi

    suspend fun accessControl(): Result<AccessControlInfo> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val stamp = System.currentTimeMillis()
            val list = request(
                "GET",
                "/data/internet_access_control_list.json?_=$stamp&csrf_token=$token",
            ).getOrElse { "[]" }
            val max = request(
                "GET",
                "/data/internet_access_control_list_max_num.json?_=$stamp&csrf_token=$token",
            ).getOrElse { "[]" }
            AccessControlInfo(
                rules = AccessControlRule.parse(list),
                max = AccessControlRule.maxFrom(max),
            )
        }
    }

    suspend fun setAccessControl(rules: List<AccessControlRule>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val json = rules.joinToString(",", "[", "]") { it.toJson().toString() }
                val response = postForm(
                    "/data/internet_access_control_list.json",
                    listOf("internet_access_control_list" to json),
                )
                expectOk(response, "Controllo accessi non modificato")
            }
        }

    // ---------------------------------------------------------------- Wi-Fi avanzato

    suspend fun wifiAdvanced(): Result<WifiAdvancedSettings> = withContext(Dispatchers.IO) {
        runCatching {
            val general = wifiGeneral().getOrThrow()
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val settings = request(
                "GET",
                "/data/wifi_settings.json?_=${System.currentTimeMillis()}&csrf_token=$token",
            ).getOrElse { "[]" }
            WifiAdvancedSettings.parse(settings, general.raw)
        }
    }

    /** Applica solo il canale/banda 2.4 GHz: l'altra banda resta com'è. */
    suspend fun setWifiChannel24(channel: String, bandwidth: String): Result<Unit> =
        setWifiBand(fiveGhz = false, channel = channel, bandwidth = bandwidth)

    /** Applica solo il canale/banda 5 GHz: l'altra banda resta com'è. */
    suspend fun setWifiChannel5(channel: String, bandwidth: String): Result<Unit> =
        setWifiBand(fiveGhz = true, channel = channel, bandwidth = bandwidth)

    private suspend fun setWifiBand(
        fiveGhz: Boolean,
        channel: String,
        bandwidth: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val fields = if (fiveGhz) {
                listOf("channelSelect_5g" to channel, "bandwidth_5g" to bandwidth)
            } else {
                listOf("channelSelect" to channel, "bandwidth" to bandwidth)
            }
            val response = postForm("/data/wifi_settings.json", fields)
            expectOk(
                response,
                AppLocale.t("Canale Wi-Fi non modificato", "Wi-Fi channel not changed"),
            )

            // Alcuni firmware accettano la POST ma non cambiano il canale.
            if (channel != "auto") {
                var current = ""
                var attempts = 0
                while (attempts < 3) {
                    val advanced = wifiAdvanced().getOrThrow()
                    current = if (fiveGhz) advanced.currentChannel5 else advanced.currentChannel24
                    if (current.isBlank()) {
                        val net = networkStatus().getOrThrow()
                        current = (if (fiveGhz) net.wifi5.channel else net.wifi24.channel).orEmpty()
                    }
                    if (current.trim() == channel.trim()) break
                    attempts++
                    kotlinx.coroutines.delay(1_000)
                }
                if (current.trim() != channel.trim()) {
                    error(
                        AppLocale.t(
                            "La Station non ha applicato il canale $channel (firmware/provider)",
                            "The Station did not apply channel $channel (firmware/provider)",
                        ),
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- port triggering

    suspend fun portTriggers(): Result<List<PortTriggerRule>> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            PortTriggerRule.parse(
                request(
                    "GET",
                    "/data/internet_port_mappin_trigger.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                ).getOrElse { "[]" },
            )
        }
    }

    suspend fun setPortTriggers(triggers: List<PortTriggerRule>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (sessionId == null) login().getOrThrow()
                val token = wifiCsrf()
                val forwarding = portForwarding().getOrThrow()
                val triggerJson = triggers.joinToString(",", "[", "]") { it.toJson().toString() }
                val body = "PortMappingEditData=" +
                    URLEncoder.encode(PortForwardRule.toJson(forwarding), "UTF-8") +
                    "&PortMappingTriggerEditData=" + URLEncoder.encode(triggerJson, "UTF-8")
                val response = request(
                    "POST",
                    "/data/internet_port_mappin.json?_=${System.currentTimeMillis()}&csrf_token=$token",
                    body,
                ).getOrThrow()
                expectOk(response, "Port triggering non modificato")

                // La risposta 1 non basta: alcuni firmware accettano la POST ma non
                // salvano le regole. Si rilegge e si confronta.
                var after = portTriggers().getOrThrow()
                var attempts = 0
                while (attempts < 3 && !sameTriggers(after, triggers)) {
                    attempts++
                    kotlinx.coroutines.delay(1_000)
                    after = portTriggers().getOrThrow()
                }
                if (!sameTriggers(after, triggers)) {
                    error(
                    AppLocale.t(
                        "La Station non ha salvato il port triggering",
                        "The Station did not save port triggering",
                    ),
                )
                }
            }
        }

    private fun sameTriggers(a: List<PortTriggerRule>, b: List<PortTriggerRule>): Boolean {
        fun key(rule: PortTriggerRule) =
            "${rule.triggerPort}|${rule.triggerProtocol}|${rule.openPort}|${rule.openProtocol}"
        return a.map(::key).sorted() == b.map(::key).sorted()
    }

    /** Diagnostica: prova a decifrare wifi_general e dice se contiene wifi_ssid. */    suspend fun debugDecryptWifi(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionId == null) login().getOrThrow()
            val token = wifiCsrf()
            val raw = request(
                "GET",
                "/data/wifi_general.json?_=${System.currentTimeMillis()}&csrf_token=$token",
            ).getOrThrow()
            val salt = passwordSaltHex ?: error(AppLocale.t("salt assente", "missing salt"))
            val plain = Sjcl.decrypt(raw, salt, password)
            android.util.Log.d(
                "StationSjcl",
                "decrypt ok len=${plain.length} has_ssid=${plain.contains("wifi_ssid")}",
            )
            plain.contains("wifi_ssid")
        }.getOrElse {
            android.util.Log.d("StationSjcl", "decrypt FAIL: ${it.message}")
            false
        }
    }

    // ---------------------------------------------------------------- HTTP

    private fun request(
        method: String,
        path: String,
        body: String? = null,
        lenientRead: Boolean = false,
        refererPath: String = "/wifi.html",
    ): Result<String> = runCatching {
        val url = URL(baseUrl.trimEnd('/') + path)
        val hostName = url.host
        val port = if (url.port > 0) url.port else 80
        android.util.Log.d("StationWeb", "→ $method $path")

        // Socket raw: HttpURLConnection aggiunge/ordina header in un modo che la Station rifiuta.
        val header = StringBuilder()
        header.append("$method $path HTTP/1.1\r\n")
        header.append("User-Agent: $USER_AGENT\r\n")
        header.append("Accept: $ACCEPT\r\n")
        header.append("Accept-Language: it-IT,it;q=0.9\r\n")
        header.append("X-Requested-With: XMLHttpRequest\r\n")
        header.append("Origin: ${baseUrl.trimEnd('/')}\r\n")
        header.append("Referer: ${baseUrl.trimEnd('/')}$refererPath\r\n")
        header.append("Cookie: cwd=No")
        sessionId?.let { header.append("; session_id=").append(it) }
        header.append("\r\n")
        if (body != null) {
            val bytes = body.toByteArray(Charsets.UTF_8)
            header.append("Content-Type: application/x-www-form-urlencoded; charset=UTF-8\r\n")
            header.append("Content-Length: ").append(bytes.size).append("\r\n")
        }
        header.append("Host: $hostName\r\n")
        header.append("Connection: Keep-Alive\r\n")
        header.append("\r\n")

        java.net.Socket().use { socket ->
            val resolved = runCatching { java.net.InetAddress.getAllByName(hostName) }
            val address = resolved.getOrNull()?.firstOrNull { it is java.net.Inet4Address }
                ?: if (hostName == "vodafone.station") {
                    android.util.Log.d("StationWeb", "DNS vodafone.station fallito: provo 192.168.1.1")
                    runCatching { java.net.InetAddress.getByName("192.168.1.1") }.getOrNull()
                } else {
                    null
                }
                ?: resolved.getOrThrow().first()
            socket.connect(java.net.InetSocketAddress(address, port), 6000)
            socket.soTimeout = if (lenientRead) 2500 else 20000
            val out = socket.getOutputStream()
            // Header e corpo in un'unica scrittura: il parser della Station legge il primo pacchetto.
            val payloadBytes = if (body != null) body.toByteArray(Charsets.UTF_8) else ByteArray(0)
            val headBytes = header.toString().toByteArray(Charsets.UTF_8)
            val all = ByteArray(headBytes.size + payloadBytes.size)
            System.arraycopy(headBytes, 0, all, 0, headBytes.size)
            System.arraycopy(payloadBytes, 0, all, headBytes.size, payloadBytes.size)
            out.write(all)
            out.flush()

            // Cattura dei byte inviati (sessione mascherata) per confronto con lo script che funziona.
            run {
                val wire = String(all, Charsets.UTF_8)
                    .replace(Regex("session_id=[^;\\r\\n]+"), "session_id=<segreto>")
                android.util.Log.d("StationWire", ">>> $wire")
            }

            val text = readLenient(socket.getInputStream())
            run {
                val masked = text.take(400).replace(Regex("session_id=[^;\\r\\n]+"), "session_id=<segreto>")
                android.util.Log.d("StationWire", "<<< ${masked.replace("\r\n", " | ")}")
            }
            val headEnd = text.indexOf("\r\n\r\n")
            val head = if (headEnd >= 0) text.substring(0, headEnd) else text
            val payload = if (headEnd >= 0) text.substring(headEnd + 4) else ""

            Regex("Set-Cookie:\\s*session_id=([^;\\r\\n]+)", RegexOption.IGNORE_CASE)
                .find(head)?.let { sessionId = it.groupValues[1].trim() }

            val code = Regex("HTTP/[0-9.]+\\s+(\\d{3})").find(head)?.groupValues?.get(1)?.toInt() ?: 0
            android.util.Log.d("StationWeb", "← $code $path len=${payload.length}")
            when {
                code == 302 -> ""
                code in 200..299 -> payload
                // Alcune POST della Station chiudono la connessione senza status line né corpo.
                code == 0 && head.isBlank() && payload.isBlank() -> ""
                else -> error(AppLocale.t("HTTP $code su $path", "HTTP $code on $path"))
            }
        }
    }

    // ---------------------------------------------------------------- helper

    /** Legge finché arriva roba; su timeout restituisce quello che ha già. */
    private fun readLenient(input: java.io.InputStream): String {
        val out = StringBuilder()
        val buffer = ByteArray(4096)
        try {
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.append(String(buffer, 0, n, Charsets.UTF_8))
            }
        } catch (_: java.net.SocketTimeoutException) {
            // risposta chunked senza terminatore: ci basta il JSON già arrivato
        }
        return out.toString()
    }

    private fun extractCsrf(html: String): String? =
        Regex("csrf_token\\s*=\\s*'([^']+)'").find(html)?.groupValues?.get(1)

    private fun extractValue(json: String, key: String): String? =
        Regex("\"$key\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)

    private fun hmacHex(key: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal(message.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131 Safari/537.36"
        const val ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
    }
}

/** Parsing del modello `overview` (array di { chiave: valore }). */
internal object OverviewParser {

    fun parse(json: String): Overview {
        val array = JSONArray(json.trim())
        val values = mutableMapOf<String, String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                values[k] = obj.optString(k, "")
            }
        }

        val parsedWifi = values["wifi_user"].orEmpty()
            .split(';')
            .mapNotNull { entry -> entry.takeIf { it.contains('|') }?.let { parseDevice(it) } }
        val parsedWired = values["ethernet"].orEmpty()
            .split(';')
            .mapNotNull { entry -> entry.takeIf { it.contains('|') }?.let { parseEthernet(it) } }
            // Le voci Ethernet senza nome sono spesso client Wi-Fi dell'altra Station
            // visti attraverso l'uplink: non sono dispositivi di questa Station.
            .filterNot { it.name.isNullOrBlank() }
        val parsed = parsedWifi + parsedWired

        // La Station elenca lo stesso dispositivo una volta per banda: una voce "on"
        // sulla 5 GHz e una "off" sulla 2.4, spesso con MAC diversi (MAC casuale per
        // banda su Android) ma stesso IP. Si uniscono prima per MAC e poi per IP,
        // altrimenti il tablet compare anche tra i disconnessi.
        val byMacIp = parsed
            .groupBy { (it.mac ?: it.ip ?: it.name ?: "?").uppercase() }
            .map { (_, group) -> merge(group) }
            .groupBy { it.ip?.takeIf { ip -> ip.isNotBlank() } ?: it.mac?.uppercase() ?: "?" }
            .map { (_, group) -> merge(group) }

        // Terza passata: la Station puo' tenere una voce vecchia con IP/MAC diversi.
        // Se ci sono piu' voci con lo stesso nome e UNA sola e' online, quella e' la
        // stessa macchina: si tiene la voce online e si sommano le bande.
        val devices = byMacIp
            .groupBy { device ->
                device.name?.trim()?.lowercase()
                    ?.takeIf { it.isNotBlank() && it != "dispositivo sconosciuto" }
            }
            .flatMap { (name, group) ->
                val online = group.filter { it.online }
                if (name == null || group.size == 1 || online.size != 1) {
                    group
                } else {
                    // Tiene la voce online com'e' (banda attuale), scarta le voci stantie.
                    listOf(online.first())
                }
            }
            // Le voci Ethernet senza nome sono spesso client Wi-Fi dell'altra Station
            // visti attraverso l'uplink: non sono dispositivi di questa Station.
            .filterNot {
                it.connection == DeviceConnection.ETHERNET && it.name.isNullOrBlank()
            }
            .sortedByDescending { it.online }

        return Overview(
            devices = devices,
            deviceCount = values["dev_connection"]?.toIntOrNull() ?: devices.size,
            downloadRate = values["down_str"],
            uploadRate = values["up_str"],
            wifiSecure = values["wifi_secure"] == "1",
            wps = values["wps"] == "1",
            scheduleEnabled = values["wifi_schedule"] == "1",
            raw = values,
        )
    }

    /** Unisce le voci dello stesso MAC/IP: online se almeno una connessione lo è. */
    private fun merge(group: List<HomeDevice>): HomeDevice {
        // Stesso MAC in Wi-Fi ed Ethernet = stessa scheda vista due volte (es. ARP),
        // non una doppia connessione: in quel caso vale solo la voce Wi-Fi.
        val distinctMacs = group.mapNotNull { normalizeMac(it.mac) }.distinct()
        val dualInterface = distinctMacs.size > 1
        val effective = if (!dualInterface && group.any { it.connection == DeviceConnection.WIFI }) {
            group.filter { it.connection == DeviceConnection.WIFI }
        } else {
            group
        }

        val online = effective.filter { it.online }
        val onlineWifi = online.filter { it.connection == DeviceConnection.WIFI }
        val onlineEthernet = online.filter { it.connection == DeviceConnection.ETHERNET }
        val primary = online.firstOrNull { !it.name.isNullOrBlank() }
            ?: online.firstOrNull()
            ?: effective.first()
        val allBands = effective.mapNotNull { it.band }.distinct()
        val onlineWifiBands = onlineWifi.mapNotNull { it.band }.distinct()
        val connection = when {
            // Due interfacce reali (MAC diversi): se il cavo è attivo vince Ethernet;
            // se è attivo anche il Wi-Fi si mostra "Ethernet + Wi-Fi <banda>".
            dualInterface && onlineEthernet.isNotEmpty() -> DeviceConnection.ETHERNET
            onlineWifi.isNotEmpty() -> DeviceConnection.WIFI
            onlineEthernet.isNotEmpty() -> DeviceConnection.ETHERNET
            // Tutte offline: resta l'ultima connessione conosciuta.
            effective.any { it.connection == DeviceConnection.WIFI } -> DeviceConnection.WIFI
            effective.any { it.connection == DeviceConnection.ETHERNET } -> DeviceConnection.ETHERNET
            else -> DeviceConnection.UNKNOWN
        }
        val band = when {
            connection == DeviceConnection.ETHERNET && onlineWifi.isNotEmpty() ->
                onlineWifiBands.joinToString(" + ").ifBlank { null }
            connection == DeviceConnection.ETHERNET -> null
            connection == DeviceConnection.WIFI && onlineWifi.isNotEmpty() ->
                onlineWifiBands.joinToString(" + ").ifBlank { null }
            else -> allBands.joinToString(" + ").ifBlank { null }
        }
        return primary.copy(
            online = online.isNotEmpty(),
            band = band,
            connection = connection,
        )
    }

    private fun parseDevice(entry: String): HomeDevice? {
        val parts = entry.split('|')
        if (parts.size < 5) return null
        val name = parts[2].trim()
        val band = Regex("\\(([^)]+)\\)$").find(name)?.groupValues?.get(1)
        return HomeDevice(
            online = parts[0].equals("on", true),
            kind = parts[1].trim().ifBlank { null },
            name = cleanDeviceName(name.replace(Regex("\\s*\\([^)]+\\)$"), "")),
            mac = parts[3].trim().ifBlank { null },
            ip = parts[4].trim().ifBlank { null },
            ipv6 = parts.getOrNull(5)?.trim()?.ifBlank { null },
            band = band,
            connection = DeviceConnection.WIFI,
        )
    }

    /** Formato ethernet: `tipo|nome|mac|ip|ipv6` (senza stato on/off). */
    private fun parseEthernet(entry: String): HomeDevice? {
        val parts = entry.split('|')
        if (parts.size < 4) return null
        return HomeDevice(
            online = true,
            kind = parts[0].trim().ifBlank { null },
            name = cleanDeviceName(parts[1]),
            mac = parts[2].trim().ifBlank { null },
            ip = parts[3].trim().ifBlank { null },
            ipv6 = parts.getOrNull(4)?.trim()?.ifBlank { null },
            band = null,
            connection = DeviceConnection.ETHERNET,
        )
    }
}











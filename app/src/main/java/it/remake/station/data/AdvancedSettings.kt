package it.remake.station.data

import org.json.JSONArray
import org.json.JSONObject

// ------------------------------------------------------------------ util

/** Appiattisce un JSON della Station (array di oggetti oppure oggetto singolo). */
internal fun flattenStationJson(json: String): Map<String, String> {
    val out = mutableMapOf<String, String>()
    val text = json.trim()
    if (text.isEmpty()) return out
    runCatching {
        if (text.startsWith("[")) {
            val array = JSONArray(text)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    out[key] = obj.optString(key, "")
                }
            }
        } else if (text.startsWith("{")) {
            val obj = JSONObject(text)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                out[key] = obj.optString(key, "")
            }
        }
    }
    return out
}

internal fun JSONObject.toStringMap(): Map<String, String> {
    val out = mutableMapOf<String, String>()
    val keys = keys()
    while (keys.hasNext()) {
        val key = keys.next()
        out[key] = optString(key, "")
    }
    return out
}

// ------------------------------------------------------------------ log eventi

data class EventLogEntry(
    val date: String,
    val time: String,
    val details: String,
    val category: String,
    val error: Boolean,
) {
    val categoryLabel: String
        get() = when (category) {
            "606004", "PAGE_EVENT_LOG_CATEGORIES_SYSTEM" -> AppLocale.t("Sistema", "System")
            "606005", "PAGE_EVENT_LOG_CATEGORIES_WAN" -> "WAN"
            "606006", "PAGE_EVENT_LOG_CATEGORIES_LAN" -> "LAN"
            "606007", "PAGE_EVENT_LOG_CATEGORIES_VOICE" -> AppLocale.t("Voce", "Voice")
            "606008", "PAGE_EVENT_LOG_CATEGORIES_DATA" -> AppLocale.t("Dati", "Data")
            "606027", "PAGE_EVENT_LOG_CATEGORIES_USB" -> "USB"
            "606010" -> "UMTS"
            "606028", "PAGE_EVENT_LOG_CATEGORIES_FIREWALL" -> "Firewall"
            else -> category
        }

    /** Data nel formato italiano; la Station usa MM-DD-YYYY. */
    val dateLabel: String
        get() {
            val parts = date.split('-')
            return if (parts.size == 3) "${parts[1]}/${parts[0]}/${parts[2]}" else date
        }

    private val sortKey: String
        get() {
            val parts = date.split('-')
            return if (parts.size == 3) {
                parts[2] + parts[0].padStart(2, '0') + parts[1].padStart(2, '0')
            } else {
                date
            }
        }

    companion object {
        fun parse(allJson: String, errorJson: String): List<EventLogEntry> {
            val list = parseOne(allJson) + parseOne(errorJson)
            return list
                .filter { it.date.isNotBlank() || it.details.isNotBlank() }
                .distinctBy { it.date + "|" + it.time + "|" + it.details + "|" + it.category }
                .sortedWith(
                    compareByDescending<EventLogEntry> { it.sortKey }
                        .thenByDescending { it.time },
                )
        }

        private fun parseOne(json: String): List<EventLogEntry> = runCatching {
            val array = JSONArray(json.trim())
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                EventLogEntry(
                    date = obj.optString("date", ""),
                    time = obj.optString("time", ""),
                    details = obj.optString("logdetails", ""),
                    category = obj.optString("category", ""),
                    error = obj.optString("error", "0") == "1",
                )
            }
        }.getOrDefault(emptyList())
    }
}

// ------------------------------------------------------------------ WPS

data class WpsState(
    val supported: Boolean,
    val enabled: Boolean,
    val appliedTo: String,
    val wifiDisabled: Boolean,
    val pbcEnabled: Boolean,
    val superWifiActive: Boolean,
    val protection: String,
) {
    companion object {
        fun parse(wpsJson: String, superWifiJson: String): WpsState {
            val map = flattenStationJson(wpsJson)
            val superMap = flattenStationJson(superWifiJson)
            val superEnabled = superMap["super_wifi_enable"] == "1"
            val superMode = superMap["super_wifi_mode"].orEmpty()
            return WpsState(
                supported = map["wps_not_supported"] != "1",
                enabled = map["wps_24g_onoff"] == "1" || map["wps_5g_onoff"] == "1",
                appliedTo = map["wps_applied_to"].orEmpty().ifBlank { "main" },
                wifiDisabled = map["wifi_disabled"] == "1",
                pbcEnabled = map["wps_pbc_enable"] == "1",
                superWifiActive = superEnabled && superMode.contains("Active", ignoreCase = true),
                protection = map["wifi_type"].orEmpty(),
            )
        }
    }
}

// ------------------------------------------------------------------ DNS

data class DnsSettings(
    val auto: Boolean,
    val configureAll: Boolean,
    val ip4Primary: String,
    val ip4Secondary: String,
    val ip6Primary: String,
    val ip6Secondary: String,
) {
    companion object {
        fun parse(json: String, fallback: NetworkStatus? = null): DnsSettings {
            val map = flattenStationJson(json)
            if (map.isEmpty()) {
                return DnsSettings(
                    auto = true,
                    configureAll = false,
                    ip4Primary = fallback?.dns1.orEmpty(),
                    ip4Secondary = fallback?.dns2.orEmpty(),
                    ip6Primary = "",
                    ip6Secondary = "",
                )
            }
            return DnsSettings(
                auto = map["secure_dns_enable"] != "0",
                configureAll = map["configure_dns_enable"] == "1",
                ip4Primary = map["ip4_pri_dns_addr"].orEmpty(),
                ip4Secondary = map["ip4_sec_dns_addr"].orEmpty(),
                ip6Primary = map["ip6_pri_dns_addr"].orEmpty(),
                ip6Secondary = map["ip6_sec_dns_addr"].orEmpty(),
            )
        }
    }
}

// ------------------------------------------------------------------ DynDNS

data class DynDnsSettings(
    val enabled: Boolean,
    val provider: String,
    val domain: String,
    val account: String,
    val password: String,
    val status: String,
    val secureDns: Boolean,
) {
    companion object {
        val PROVIDERS = listOf("dyndns.org", "no-ip.com", "changeip.com", "tzo.com", "easydns.com")

        fun parse(plainJson: String): DynDnsSettings {
            val map = flattenStationJson(plainJson)
            return DynDnsSettings(
                enabled = map["dyndnsEnable"] == "1",
                provider = map["dyndnsProvider"].orEmpty().ifBlank { PROVIDERS.first() },
                domain = map["dyndnsDomainName"].orEmpty(),
                account = map["dyndnsAccount"].orEmpty(),
                password = map["dyndnsPassword"].orEmpty(),
                status = map["ddns_status"].orEmpty(),
                secureDns = map["secure_dns_enable"] == "1",
            )
        }
    }
}

// ------------------------------------------------------------------ WoL

data class WolSettings(
    val enabled: Boolean,
    val publicPort: String,
    val lanPort: String,
) {
    companion object {
        fun parse(json: String): WolSettings {
            val map = flattenStationJson(json)
            return WolSettings(
                enabled = map["wolan"] == "1",
                publicPort = map["public_port"].orEmpty().ifBlank { "9" },
                lanPort = map["lan_port"].orEmpty().ifBlank { "9" },
            )
        }
    }
}

// ------------------------------------------------------------------ DMZ

data class DmzSettings(
    val enabled: Boolean,
    val ip: String,
    val publicIp: String,
    val notForwardedPorts: String,
) {
    companion object {
        fun parse(json: String): DmzSettings {
            val map = flattenStationJson(json)
            return DmzSettings(
                enabled = map["dmz_enable"] == "1",
                ip = map["dmz_ip"].orEmpty(),
                publicIp = map["dmz_public_ip"].orEmpty(),
                notForwardedPorts = map["dmz_not_forwarded_ports"].orEmpty(),
            )
        }
    }
}

// ------------------------------------------------------------------ DoS

data class DosRule(
    val key: String,
    val label: String,
    val enabled: Boolean,
    val thresholdKey: String?,
    val threshold: String,
)

data class DosSettings(
    val enabled: Boolean,
    val rules: List<DosRule>,
) {
    companion object {
        private data class Spec(val key: String, val label: String, val thresholdKey: String? = null)

        private val SPECS = listOf(
            Spec("system_icmp", AppLocale.t("ICMP verso il router", "ICMP to router"), "system_icmp_text"),
            Spec("ip_icmp", AppLocale.t("ICMP verso la LAN", "ICMP to LAN"), "ip_icmp_text"),
            Spec("system_tcp", AppLocale.t("TCP verso il router", "TCP to router"), "system_tcp_text"),
            Spec("ip_tcp", AppLocale.t("TCP verso la LAN", "TCP to LAN"), "ip_tcp_text"),
            Spec("system_udp", AppLocale.t("UDP verso il router", "UDP to router"), "system_udp_text"),
            Spec("ip_udp", AppLocale.t("UDP verso la LAN", "UDP to LAN"), "ip_udp_text"),
            Spec("icmp_smurf", "ICMP Smurf"),
            Spec("ip_fragmentation", AppLocale.t("Frammentazione IP", "IP fragmentation")),
            Spec("ip_land", "IP Land"),
            Spec("ip_spoof", "IP Spoofing"),
            Spec("tcpudp_portscan", "Port scan TCP/UDP"),
            Spec("tcp_synwithdata", AppLocale.t("TCP SYN con dati", "TCP SYN with data")),
            Spec("udp_bomb", "UDP Bomb"),
        )

        fun parse(firewallJson: String): DosSettings {
            val map = SecuritySettings.flatten(firewallJson)
            return DosSettings(
                enabled = map["DoS"] == "1",
                rules = SPECS.map { spec ->
                    DosRule(
                        key = spec.key,
                        label = spec.label,
                        enabled = map[spec.key] == "1",
                        thresholdKey = spec.thresholdKey,
                        threshold = spec.thresholdKey?.let { map[it] }.orEmpty().ifBlank { "100" },
                    )
                },
            )
        }
    }
}

// ------------------------------------------------------------------ energia / LED

data class EnergySettings(
    val ledSavingEnabled: Boolean,
    val usbPortEnabled: Boolean,
    val fxsEnabled: Boolean,
    val cpuPowerSaving: Boolean,
    val raw: Map<String, String>,
)

// ------------------------------------------------------------------ LAN / DHCP

data class LanSettings(
    val dhcpEnabled: Boolean,
    val guestDhcpEnabled: Boolean,
    val raw: Map<String, String>,
)

// ------------------------------------------------------------------ controllo accessi

data class AccessControlRule(
    val enable: Boolean,
    val name: String,
    val order: String,
    val policy: String,
    val interfaceName: String,
    val protocol: String,
    val dataDirection: String,
    val ipProtocol: String,
    val sourceIp: String,
    val sourceMask: String,
    val sourcePortRange: String,
    val destinationIp: String,
    val destinationMask: String,
    val destinationPortRange: String,
    val tosRange: String,
    val raw: Map<String, String> = emptyMap(),
) {
    val summary: String
        get() = buildString {
            append(
                if (policy == "accept") {
                    AppLocale.t("Consenti", "Allow")
                } else {
                    AppLocale.t("Blocca", "Block")
                },
            )
            append(" · ").append(ipProtocol.uppercase())
            if (sourceIp.isNotBlank()) append(" · ").append(sourceIp)
            if (destinationIp.isNotBlank()) append(" → ").append(destinationIp)
        }

    fun toJson(): JSONObject {
        val obj = JSONObject()
        raw.forEach { (key, value) -> if (value.isNotEmpty()) obj.put(key, value) }
        obj.put("enable", if (enable) "1" else "0")
        obj.put("name", name)
        obj.put("order", order)
        obj.put("policy", policy)
        obj.put("interface", interfaceName)
        obj.put("protocol", protocol)
        obj.put("data_direction", dataDirection)
        obj.put("ip_protocol", ipProtocol)
        obj.put("source_ip", sourceIp)
        obj.put("source_mask", sourceMask)
        obj.put("source_port_range", normalizeRange(sourcePortRange))
        obj.put("destination_ip", destinationIp)
        obj.put("destination_mask", destinationMask)
        obj.put("destination_port_range", normalizeRange(destinationPortRange))
        obj.put("tos_range", normalizeRange(tosRange))
        return obj
    }

    companion object {
        private fun normalizeRange(value: String): String {
            val clean = value.trim()
            if (clean.isEmpty() || clean == "-") return "0-0"
            return if (clean.contains('-')) clean else "$clean-$clean"
        }

        fun parse(json: String): List<AccessControlRule> = runCatching {
            val array = JSONArray(json.trim())
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                AccessControlRule(
                    enable = obj.optString("enable", "1") == "1",
                    name = obj.optString("name", ""),
                    order = obj.optString("order", ""),
                    policy = obj.optString("policy", "accept"),
                    interfaceName = obj.optString("interface", "lan"),
                    protocol = obj.optString("protocol", "ipv4"),
                    dataDirection = obj.optString("data_direction", "input"),
                    ipProtocol = obj.optString("ip_protocol", "tcp"),
                    sourceIp = obj.optString("source_ip", ""),
                    sourceMask = obj.optString("source_mask", ""),
                    sourcePortRange = obj.optString("source_port_range", "0-0"),
                    destinationIp = obj.optString("destination_ip", ""),
                    destinationMask = obj.optString("destination_mask", ""),
                    destinationPortRange = obj.optString("destination_port_range", "0-0"),
                    tosRange = obj.optString("tos_range", "0-0"),
                    raw = obj.toStringMap(),
                )
            }
        }.getOrDefault(emptyList())

        fun maxFrom(json: String): Int {
            val map = flattenStationJson(json)
            if (map.isEmpty()) return 0
            return map["max_num"]?.toIntOrNull()?.coerceIn(1, 100) ?: 0
        }
    }
}

data class AccessControlInfo(
    val rules: List<AccessControlRule>,
    val max: Int,
)

// ------------------------------------------------------------------ Wi-Fi avanzato

data class WifiAdvancedSettings(
    val channel24: String,
    val channel5: String,
    val bandwidth24: String,
    val bandwidth5: String,
    val mode24: String,
    val mode5: String,
    val autoscan24: String,
    val autoscan5: String,
    val signal24: String,
    val signal5: String,
    val currentChannel24: String,
    val currentChannel5: String,
    val currentBandwidth24: String,
    val currentBandwidth5: String,
) {
    companion object {
        val BANDWIDTH_24 = listOf("20MHz", "20MHz_40MHz")
        val BANDWIDTH_5 = listOf("20MHz", "20MHz_40MHz_auto", "20MHz_40MHz_80MHz_auto")
        val CHANNELS_24 = listOf("auto") + (1..13).map { it.toString() }
        val CHANNELS_5 = listOf(
            "auto",
            "36", "40", "44", "48",
            "52", "56", "60", "64",
            "100", "104", "108", "112", "116", "120", "124", "128", "132", "136", "140",
            "149", "153", "157", "161", "165",
        )

        fun parse(settingsJson: String, generalRaw: Map<String, String>): WifiAdvancedSettings {
            val map = flattenStationJson(settingsJson)
            val configured24 = selectedChannel(
                map["channelSelect"].orEmpty()
                    .ifBlank { generalRaw["wifi_channel"].orEmpty() },
            )
            val configured5 = selectedChannel(
                map["channelSelect_5g"].orEmpty()
                    .ifBlank { generalRaw["wifi_channel_5g"].orEmpty() },
            )
            return WifiAdvancedSettings(
                channel24 = if (configured24.isBlank() || configured24 == "auto") "auto" else configured24,
                channel5 = if (configured5.isBlank() || configured5 == "auto") "auto" else configured5,
                bandwidth24 = map["bandwidth"].orEmpty().ifBlank {
                    guessBandwidth24(generalRaw["wifi_now_bandwidth"].orEmpty())
                },
                bandwidth5 = map["bandwidth_5g"].orEmpty().ifBlank {
                    guessBandwidth5(generalRaw["wifi_now_bandwidth_5g"].orEmpty())
                },
                mode24 = map["wifi-mode"].orEmpty(),
                mode5 = map["wifi-mode_5g"].orEmpty(),
                autoscan24 = map["perodic_autoscan"].orEmpty(),
                autoscan5 = map["perodic_autoscan_5g"].orEmpty(),
                signal24 = map["signalStrength"].orEmpty(),
                signal5 = map["signalStrength_5g"].orEmpty(),
                currentChannel24 = generalRaw["wifi_now_channel"].orEmpty(),
                currentChannel5 = generalRaw["wifi_now_channel_5g"].orEmpty(),
                currentBandwidth24 = generalRaw["wifi_now_bandwidth"].orEmpty(),
                currentBandwidth5 = generalRaw["wifi_now_bandwidth_5g"].orEmpty(),
            )
        }

        /**
         * La pagina 5 GHz della Station restituisce le opzioni del canale come stringa
         * `canale id:auto|value:auto|select:1~id:36|value:36|select:0~...`.
         * Qui si estrae il valore selezionato.
         */
        private fun selectedChannel(raw: String): String {
            val text = raw.trim()
            if (text.isEmpty()) return ""
            if (!text.contains("value:")) return text
            val selected = text.split('~').firstOrNull { it.contains("select:1") }
                ?: return "auto"
            return selected.substringAfter("value:", "").substringBefore('|').trim().ifBlank { "auto" }
        }

        private fun guessBandwidth24(now: String): String =
            if (now.contains("40")) "20MHz_40MHz" else "20MHz"

        private fun guessBandwidth5(now: String): String = when {
            now.contains("80") || now.contains("160") -> "20MHz_40MHz_80MHz_auto"
            now.contains("40") -> "20MHz_40MHz_auto"
            else -> "20MHz"
        }
    }
}

// ------------------------------------------------------------------ port triggering

data class PortTriggerRule(
    val triggerPort: String,
    val triggerProtocol: String,
    val openPort: String,
    val openProtocol: String,
    val raw: Map<String, String> = emptyMap(),
) {
    val summary: String
        get() = "$triggerProtocol ${triggerPort.ifBlank { "-" }} → ${openProtocol.ifBlank { "-" }} ${openPort.ifBlank { "-" }}"

    fun toJson(): JSONObject {
        val obj = JSONObject()
        raw.forEach { (key, value) -> if (value.isNotEmpty()) obj.put(key, value) }
        obj.put("data", "trigger")
        obj.put("trigger_type", if (triggerPort.contains('-')) "2" else "1")
        obj.put("trigger_port", triggerPort.trim())
        obj.put("trigger_protocol", triggerProtocol)
        obj.put("open_type", if (openPort.contains('-')) "2" else "1")
        obj.put("open_port", openPort.trim())
        obj.put("open_protocol", openProtocol)
        return obj
    }

    companion object {
        fun parse(json: String): List<PortTriggerRule> = runCatching {
            val array = JSONArray(json.trim())
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                val triggerPort = obj.optString("trigger_port", "")
                if (obj.optString("data", "") != "trigger" && triggerPort.isBlank()) {
                    return@mapNotNull null
                }
                PortTriggerRule(
                    triggerPort = triggerPort,
                    triggerProtocol = obj.optString("trigger_protocol", "tcp"),
                    openPort = obj.optString("open_port", ""),
                    openProtocol = obj.optString("open_protocol", "tcp"),
                    raw = obj.toStringMap(),
                )
            }
        }.getOrDefault(emptyList())
    }
}



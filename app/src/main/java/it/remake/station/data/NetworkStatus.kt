package it.remake.station.data

/** Porta LAN fisica con stato e velocita' negoziata. */
data class LanPort(
    val index: Int,
    val connected: Boolean,
    val speedMbps: Int?,
)

/** Stato di una radio Wi-Fi. */
data class RadioStatus(
    val name: String?,
    val channel: String?,
    val active: Boolean,
)

/** Dati di `/data/statussupportstatus.json`. */
data class NetworkStatus(
    val wanIp: String?,
    val gateway: String?,
    val dns1: String?,
    val dns2: String?,
    val lanNetwork: String?,
    val lanMac: String?,
    val ports: List<LanPort>,
    val wifi24: RadioStatus,
    val wifi5: RadioStatus,
    val guest: RadioStatus,
    val firmware: String?,
    val bootloader: String?,
    val uptime: String?,
    val cpu: String?,
    val memory: String?,
    val systemTime: String?,
    val serial: String?,
)

object StatusParser {

    /** 601036 = attivo, 601045 = porta collegata, 601046 = porta libera. */
    private fun isOn(code: String?): Boolean = code == "601036" || code == "601045"

    private fun usable(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && it != "N/A" && it != "0.0.0.0" }

    fun parse(json: String): NetworkStatus {
        val values = mutableMapOf<String, String>()
        val array = org.json.JSONArray(json.trim())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                values[k] = obj.optString(k, "")
            }
        }

        fun v(key: String): String? = usable(values[key])

        val ports = (1..4).map { n ->
            LanPort(
                index = n,
                connected = isOn(values["lan_port$n"]),
                speedMbps = values["lan_port${n}_speed"]?.toIntOrNull()?.takeIf { it > 0 },
            )
        }

        return NetworkStatus(
            wanIp = v("inter_ip_address") ?: v("dsl_ipaddr"),
            gateway = v("inter_gateway"),
            dns1 = v("inter_primary_dns"),
            dns2 = v("inter_secondary_dns"),
            lanNetwork = v("lan_ip_network"),
            lanMac = v("lan_mac_address")?.replace('-', ':'),
            ports = ports,
            wifi24 = RadioStatus(
                name = v("wifi_name"),
                channel = v("wifi_channel"),
                active = isOn(values["wifi_status"]),
            ),
            wifi5 = RadioStatus(
                name = v("wifi_name_5g"),
                channel = v("wifi_channel_5g"),
                active = isOn(values["wifi_status_5g"]),
            ),
            guest = RadioStatus(
                name = v("guest_wifi_name"),
                channel = v("guest_wifi_channel"),
                active = isOn(values["guest_wifi_status"]),
            ),
            firmware = v("sys_firmware_version"),
            bootloader = v("sys_bootloader_version"),
            uptime = v("sys_uptime"),
            cpu = v("sys_cpu_usage"),
            // Alcuni firmware restituiscono un numero corrotto (centinaia di cifre): non mostrarlo.
            memory = v("sys_memory_usage")?.let { raw ->
                val numeric = raw.removeSuffix("%").trim().toDoubleOrNull()
                if (raw.length <= 8 && numeric != null && numeric in 0.0..100.0) raw else null
            },
            systemTime = v("sys_date_time"),
            serial = v("sys_serial_number"),
        )
    }
}



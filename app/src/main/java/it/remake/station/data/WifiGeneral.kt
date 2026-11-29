package it.remake.station.data

import org.json.JSONArray
import org.json.JSONObject

/** Una banda Wi-Fi (2.4, 5 o ospiti). */
data class WifiBand(
    val enabled: Boolean,
    val ssid: String,
    val password: String,
    val protection: String,
    val broadcast: Boolean,
)

/** Impostazioni Wi-Fi lette da `wifi_general` (payload SJCL). */
data class WifiGeneral(
    val b24: WifiBand,
    val b5: WifiBand,
    val guest: WifiBand,
    val raw: Map<String, String>,
) {
    fun withMain(ssid: String, password: String, enabled: Boolean, broadcast: Boolean): WifiGeneral =
        copy(
            b24 = b24.copy(ssid = ssid, password = password, enabled = enabled, broadcast = broadcast),
            raw = raw + mapOf(
                "wifi_ssid" to ssid,
                "wifi_password" to password,
                "wifi_network_onoff" to if (enabled) "1" else "0",
                "wifi_broadcast_ssid" to if (broadcast) "1" else "0",
            ),
        )

    fun withMain5(ssid: String, password: String, enabled: Boolean, broadcast: Boolean): WifiGeneral =
        copy(
            b5 = b5.copy(ssid = ssid, password = password, enabled = enabled, broadcast = broadcast),
            raw = raw + mapOf(
                "wifi_ssid_5g" to ssid,
                "wifi_password_5g" to password,
                "wifi_network_onoff_5g" to if (enabled) "1" else "0",
                "wifi_broadcast_ssid_5g" to if (broadcast) "1" else "0",
            ),
        )

    fun withGuest(ssid: String, password: String, enabled: Boolean): WifiGeneral =
        copy(
            guest = guest.copy(ssid = ssid, password = password, enabled = enabled),
            raw = raw + mapOf(
                "wifi_ssid_guest" to ssid,
                "wifi_password_guest" to password,
                "wifi_network_onoff_guest" to if (enabled) "1" else "0",
            ),
        )
}

internal object WifiGeneralParser {

    fun parse(plainJson: String): WifiGeneral {
        val text = plainJson.trim()
        val map = mutableMapOf<String, String>()

        val root = runCatching { JSONObject(text) }.getOrNull()
        if (root != null) {
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = root.optString(k, "")
            }
        } else {
            val array = JSONArray(text)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    map[k] = obj.optString(k, "")
                }
            }
        }

        fun band(prefix: String) = WifiBand(
            enabled = map["wifi_network_onoff$prefix"] == "1",
            ssid = map["wifi_ssid$prefix"].orEmpty(),
            password = map["wifi_password$prefix"].orEmpty(),
            protection = map["wifi_protection$prefix"].orEmpty(),
            broadcast = map["wifi_broadcast_ssid$prefix"] == "1",
        )

        return WifiGeneral(
            b24 = band(""),
            b5 = band("_5g"),
            guest = band("_guest"),
            raw = map,
        )
    }
}


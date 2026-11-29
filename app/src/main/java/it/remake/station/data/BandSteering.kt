package it.remake.station.data

/** Dispositivo con banda fissa nel band steering. */
data class BandSteeringDevice(val name: String, val mac: String)

/** Stato del band steering: `/data/wifi_band_steering.json` + `..._list.json`. */
data class BandSteeringInfo(
    val enabled: Boolean,
    val macEnabled: Boolean,
    val devices: List<BandSteeringDevice>,
) {
    companion object {
        fun parse(stateJson: String, listJson: String): BandSteeringInfo {
            var enabled = false
            var macEnabled = false
            runCatching {
                val array = org.json.JSONArray(stateJson.trim())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        when (val key = keys.next()) {
                            "band_steering_enable" -> enabled = obj.optString(key) == "1"
                            "macOnOff" -> macEnabled = obj.optString(key) == "1"
                        }
                    }
                }
            }

            val devices = runCatching {
                val array = org.json.JSONArray(listJson.trim())
                (0 until array.length()).mapNotNull { i ->
                    val obj = array.optJSONObject(i) ?: return@mapNotNull null
                    val mac = obj.optString("mac", "").trim()
                    if (mac.isBlank()) null
                    else BandSteeringDevice(obj.optString("name", mac), mac)
                }
            }.getOrDefault(emptyList())

            return BandSteeringInfo(enabled, macEnabled, devices)
        }
    }
}


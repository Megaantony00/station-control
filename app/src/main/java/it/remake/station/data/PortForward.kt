package it.remake.station.data

/** Una regola di port forwarding. */
data class PortForwardRule(
    val name: String,
    val protocol: String,
    val publicPort: String,
    val localPort: String,
    val deviceIp: String,
    val enabled: Boolean = true,
) {
    val protocolLabel: String get() = protocol.uppercase()

    /** La Station usa 1 per TCP e 2 per UDP. */
    val typeCode: String get() = if (protocol.equals("udp", true)) "2" else "1"

    companion object {
        fun parse(json: String): List<PortForwardRule> {
            val out = mutableListOf<PortForwardRule>()
            runCatching {
                val array = org.json.JSONArray(json.trim())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    if (obj.optString("data") != "service") continue
                    val publicPort = obj.optString("public_port", "")
                    val deviceIp = obj.optString("device_ip", "")
                    if (publicPort.isBlank() || deviceIp.isBlank()) continue
                    out += PortForwardRule(
                        name = obj.optString("name", "").takeUnless { it == "undefined0" }.orEmpty(),
                        protocol = obj.optString("protocol", "tcp").ifBlank { "tcp" },
                        publicPort = publicPort,
                        localPort = obj.optString("lan_port", publicPort),
                        deviceIp = deviceIp,
                        enabled = obj.optString("onoff", "1") == "1",
                    )
                }
            }
            return out
        }

        /** JSON che la Station si aspetta in PortMappingEditData. */
        fun toJson(rules: List<PortForwardRule>): String = rules.joinToString(",", "[", "]") { rule ->
            org.json.JSONObject()
                .put("data", "service")
                .put("onoff", if (rule.enabled) "1" else "0")
                .put("name", rule.name)
                .put("protocol", rule.protocol.lowercase())
                .put("type", rule.typeCode)
                .put("lan_port", rule.localPort)
                .put("public_port", rule.publicPort)
                .put("device_ip", rule.deviceIp)
                .toString()
        }

        fun validPort(value: String): Boolean {
            if (value.isBlank()) return false
            val parts = value.split('-')
            if (parts.size > 2) return false
            return parts.all { p ->
                val n = p.toIntOrNull() ?: return false
                n in 1..65535
            }
        }

        fun validIp(value: String): Boolean =
            Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")
                .matches(value)
    }
}


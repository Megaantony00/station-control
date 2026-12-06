package it.remake.station.data

/** Firewall e UPnP (pagine Internet). */
data class SecuritySettings(
    val firewallEnabled: Boolean,
    val allowPing: Boolean,
    val upnpEnabled: Boolean,
    val dos: DosSettings = DosSettings(false, emptyList()),
) {
    companion object {
        fun parse(firewallJson: String, upnpJson: String): SecuritySettings {
            val firewall = flatten(firewallJson)
            val upnp = flatten(upnpJson)
            return SecuritySettings(
                firewallEnabled = firewall["firewallContent"] == "1",
                allowPing = firewall["firewallAllowPing"] == "1",
                upnpEnabled = upnp["upnp"] == "1",
                dos = DosSettings.parse(firewallJson),
            )
        }

        internal fun flatten(json: String): Map<String, String> {
            val out = mutableMapOf<String, String>()
            runCatching {
                val array = org.json.JSONArray(json.trim())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        out[key] = obj.optString(key, "")
                    }
                }
            }
            return out
        }
    }
}

/** Una fascia della programmazione Wi-Fi. */
data class WifiScheduleRule(
    val name: String,
    val days: List<String>,
    val from: String,
    val to: String,
    val enabled: Boolean = true,
    val timeframe: String = "700007",
) {
    val dayLabel: String
        get() = days.mapNotNull { dayName(it) }.joinToString(" ")

    companion object {
        val DAY_CODES = listOf("402012", "402013", "402014", "402015", "402016", "402017", "402018")
        val DAY_LABELS = mapOf(
            "402012" to ("Lun" to "Mon"),
            "402013" to ("Mar" to "Tue"),
            "402014" to ("Mer" to "Wed"),
            "402015" to ("Gio" to "Thu"),
            "402016" to ("Ven" to "Fri"),
            "402017" to ("Sab" to "Sat"),
            "402018" to ("Dom" to "Sun"),
        )

        fun dayName(code: String): String? = DAY_LABELS[code]?.let { (it, en) ->
            AppLocale.t(it, en)
        }
    }
}

/** Programmazione Wi-Fi: stato, fasce e serializzazione per la POST. */
data class WifiScheduleInfo(
    val enabled: Boolean,
    val rules: List<WifiScheduleRule>,
) {
    val planCount: Int get() = rules.size

    fun planJson(): String = rules.joinToString(",", "[", "]") { rule ->
        org.json.JSONObject()
            .put("status", if (rule.enabled) "1" else "0")
            .put("name", rule.name)
            .put("schedule_day", rule.days.joinToString(","))
            .put("timeframe", rule.timeframe)
            .put("schedule_foem", rule.from)
            .put("schedule_to", rule.to)
            .toString()
    }

    companion object {
        fun parse(stateJson: String, planJson: String): WifiScheduleInfo {
            val state = SecuritySettings.flatten(stateJson)
            val rules = runCatching {
                val array = org.json.JSONArray(planJson.trim())
                (0 until array.length()).mapNotNull { i ->
                    val obj = array.optJSONObject(i) ?: return@mapNotNull null
                    val from = obj.optString("schedule_foem", "")
                    val to = obj.optString("schedule_to", "")
                    if (from.isBlank() && to.isBlank()) return@mapNotNull null
                    WifiScheduleRule(
                        name = obj.optString("name", ""),
                        days = obj.optString("schedule_day", "").split(',').filter { it.isNotBlank() },
                        from = from,
                        to = to,
                        enabled = obj.optString("status", "1") == "1",
                        timeframe = obj.optString("timeframe", "700007").ifBlank { "700007" },
                    )
                }
            }.getOrDefault(emptyList())

            return WifiScheduleInfo(
                enabled = state["schedule_function"] == "1",
                rules = rules,
            )
        }
    }
}


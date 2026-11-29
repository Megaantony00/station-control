package it.remake.station.data

import org.json.JSONArray

/** Una regola del filtro MAC della Station. */
data class MacRule(val name: String, val mac: String)

/** Stato del filtro MAC: attivo/disattivo, whitelist o blacklist, regole. */
data class MacFilterState(
    val enabled: Boolean,
    val allowListed: Boolean,
    val rules: List<MacRule>,
    val guestEnabled: Boolean = false,
) {
    /** true se il dispositivo è bloccato (blacklist attiva con quel MAC). */
    fun blocks(mac: String?): Boolean =
        enabled && !allowListed && rules.any { it.mac.equals(mac, ignoreCase = true) }
}

internal object MacFilterParser {

    fun parse(stateJson: String, listJson: String): MacFilterState {
        val enabled = matchFlag(stateJson, "mac_filtering", "macFilterFiltering")
        val allowListed = matchFlag(stateJson, "access_listed", "accessListed")
        val guest = matchFlag(stateJson, "mac_filtering_guest")
        val rules = parseRules(listJson).ifEmpty { parseRules(stateJson) }
        return MacFilterState(enabled = enabled, allowListed = allowListed, rules = rules, guestEnabled = guest)
    }

    private fun matchFlag(json: String, vararg keys: String): Boolean {
        for (key in keys) {
            val m = Regex("\"?" + Regex.escape(key) + "\"?\\s*:\\s*\"?([01])\"?").find(json)
            if (m != null) return m.groupValues[1] == "1"
        }
        return false
    }

    private fun parseRules(json: String): List<MacRule> {
        val start = json.indexOf('[')
        if (start < 0) return emptyList()
        val rules = mutableListOf<MacRule>()
        runCatching {
            val array = JSONArray(json.substring(start))
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val mac = obj.optString("macfilter_mac", "").trim()
                if (mac.isEmpty() || mac.contains('{')) continue
                val name = obj.optString("macfilter_name", "").trim().ifBlank { mac }
                rules += MacRule(name, mac)
            }
        }
        return rules
    }
}


package it.remake.station.data

import org.json.JSONArray
import org.json.JSONObject

/** Contenuto del backup delle impostazioni locali dell'app. */
data class AppBackup(
    val aliases: Map<String, String>,
    val kinds: Map<String, String>,
    val blocked: List<MacRule>,
)

object AppBackupCodec {

    fun encode(aliases: Map<String, String>, kinds: Map<String, String>, blocked: List<MacRule>): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("aliases", JSONObject(aliases as Map<*, *>))
        root.put("kinds", JSONObject(kinds as Map<*, *>))
        val array = JSONArray()
        blocked.forEach { rule ->
            array.put(JSONObject().put("name", rule.name).put("mac", rule.mac))
        }
        root.put("blocked", array)
        return root.toString(2)
    }

    fun decode(text: String): AppBackup {
        val root = JSONObject(text)
        val aliases = root.optJSONObject("aliases")?.let { obj ->
            buildMap {
                obj.keys().forEach { key -> put(key, obj.optString(key, "")) }
            }
        }.orEmpty()
        val kinds = root.optJSONObject("kinds")?.let { obj ->
            buildMap {
                obj.keys().forEach { key -> put(key, obj.optString(key, "")) }
            }
        }.orEmpty()
        val blocked = mutableListOf<MacRule>()
        val array = root.optJSONArray("blocked")
        if (array != null) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val mac = obj.optString("mac", "").trim()
                if (mac.isNotBlank()) {
                    blocked += MacRule(obj.optString("name", mac), mac)
                }
            }
        }
        return AppBackup(aliases, kinds, blocked)
    }
}


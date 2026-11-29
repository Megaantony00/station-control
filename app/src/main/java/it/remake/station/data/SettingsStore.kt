@file:Suppress("DEPRECATION")

package it.remake.station.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

enum class ProfileMode { AUTO, HOME, REMOTE }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Impostazioni locali: URL, credenziali della UI web, modalità demo. */
data class RouterSettings(
    val host: String = DEFAULT_HOST,
    val remoteHost: String = "",
    val username: String = DEFAULT_USER,
    val password: String = "",
    val demo: Boolean = false,
    val mode: ProfileMode = ProfileMode.AUTO,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val updateUrl: String = DEFAULT_UPDATE_URL,
) {
    companion object {
        const val DEFAULT_HOST = "http://vodafone.station"
        const val DEFAULT_USER = "vodafone"
        const val DEFAULT_UPDATE_URL = "https://raw.githubusercontent.com/Megaantony00/station-control/main/update.json"
        val KNOWN_HOSTS = listOf(
            "http://vodafone.station",
            "http://192.168.0.1",
            "http://192.168.1.1",
        )
    }
}

/**
 * Preferenze cifrate (AES256-GCM, chiave nel keystore Android).
 * Migra automaticamente dalle vecchie preferenze in chiaro e poi le cancella.
 */
@Suppress("DEPRECATION")
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences = runCatching { openEncrypted(context) }
        .getOrElse { legacy(context) }

    private fun openEncrypted(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        val encrypted = EncryptedSharedPreferences.create(
            context,
            FILE_ENCRYPTED,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        migrate(context, encrypted)
        return encrypted
    }

    private fun legacy(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE_LEGACY, Context.MODE_PRIVATE)

    /** Copia i valori dalle vecchie preferenze in chiaro e le elimina. */
    private fun migrate(context: Context, target: SharedPreferences) {
        if (target.all.isNotEmpty()) return
        val old = context.getSharedPreferences(FILE_LEGACY, Context.MODE_PRIVATE)
        val values = old.all
        if (values.isEmpty()) return
        val editor = target.edit()
        values.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
            }
        }
        editor.apply()
        context.deleteSharedPreferences(FILE_LEGACY)
    }

    fun load(): RouterSettings {
        val schema = prefs.getInt(KEY_SCHEMA, 0)
        if (schema < 2) prefs.edit().putBoolean(KEY_DEMO, false).apply()
        if (schema < SCHEMA_VERSION) prefs.edit().putInt(KEY_SCHEMA, SCHEMA_VERSION).apply()
        return RouterSettings(
            host = prefs.getString(KEY_HOST, null) ?: RouterSettings.DEFAULT_HOST,
            remoteHost = prefs.getString(KEY_REMOTE_HOST, "").orEmpty(),
            username = prefs.getString(KEY_USER, null) ?: RouterSettings.DEFAULT_USER,
            password = prefs.getString(KEY_PASSWORD, "").orEmpty(),
            demo = false, // modalita demo rimossa nella 1.0
            mode = runCatching {
                ProfileMode.valueOf(prefs.getString(KEY_MODE, ProfileMode.AUTO.name)!!)
            }.getOrDefault(ProfileMode.AUTO),
            theme = runCatching {
                ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!)
            }.getOrDefault(ThemeMode.SYSTEM),
            updateUrl = prefs.getString(KEY_UPDATE_URL, RouterSettings.DEFAULT_UPDATE_URL).orEmpty()
                .ifBlank { RouterSettings.DEFAULT_UPDATE_URL },
        )
    }

    fun save(settings: RouterSettings) {
        prefs.edit()
            .putString(KEY_HOST, settings.host)
            .putString(KEY_REMOTE_HOST, settings.remoteHost)
            .putString(KEY_USER, settings.username)
            .putString(KEY_PASSWORD, settings.password)
            .putBoolean(KEY_DEMO, settings.demo)
            .putString(KEY_MODE, settings.mode.name)
            .putString(KEY_THEME, settings.theme.name)
            .putString(KEY_UPDATE_URL, settings.updateUrl)
            .apply()
    }

    /** Regole di blocco gestite dall'app (la Station non le espone in lettura). */
    fun loadBlocked(): List<MacRule> {
        val raw = prefs.getString(KEY_BLOCKED, null) ?: return emptyList()
        return runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val mac = o.optString("mac", "")
                if (mac.isBlank()) null else MacRule(o.optString("name", mac), mac)
            }
        }.getOrDefault(emptyList())
    }

    fun saveBlocked(rules: List<MacRule>) {
        val array = org.json.JSONArray()
        rules.forEach { rule ->
            array.put(org.json.JSONObject().put("name", rule.name).put("mac", rule.mac))
        }
        prefs.edit().putString(KEY_BLOCKED, array.toString()).apply()
    }

    /** Nome scelto dall'utente per un MAC (la Station non li espone). */
    fun loadAliases(): Map<String, String> = loadMap(KEY_ALIASES)

    fun saveAliases(map: Map<String, String>) = saveMap(KEY_ALIASES, map)

    /** Tipo scelto dall'utente per un MAC (il firmware sbaglia, es. clima = tablet). */
    fun loadKinds(): Map<String, String> = loadMap(KEY_KINDS)

    fun saveKinds(map: Map<String, String>) = saveMap(KEY_KINDS, map)

    private fun loadMap(key: String): Map<String, String> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return runCatching {
            val obj = org.json.JSONObject(raw)
            val out = mutableMapOf<String, String>()
            obj.keys().forEach { k -> out[k] = obj.optString(k, "") }
            out
        }.getOrDefault(emptyMap())
    }

    private fun saveMap(key: String, map: Map<String, String>) {
        val obj = org.json.JSONObject()
        map.forEach { (k, v) -> if (v.isNotBlank()) obj.put(k, v) }
        prefs.edit().putString(key, obj.toString()).apply()
    }

    private companion object {
        const val FILE_ENCRYPTED = "station_settings_enc"
        const val FILE_LEGACY = "station_settings"
        const val KEY_HOST = "host"
        const val KEY_REMOTE_HOST = "remote_host"
        const val KEY_USER = "username"
        const val KEY_PASSWORD = "password"
        const val KEY_DEMO = "demo"
        const val KEY_MODE = "profile_mode"
        const val KEY_THEME = "theme_mode"
        const val KEY_UPDATE_URL = "update_url"
        const val KEY_BLOCKED = "blocked_rules"
        const val KEY_ALIASES = "device_aliases"
        const val KEY_KINDS = "device_kinds"
        const val KEY_SCHEMA = "schema_version"
        const val SCHEMA_VERSION = 4
    }
}







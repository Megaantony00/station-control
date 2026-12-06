@file:Suppress("DEPRECATION")

package it.remake.station.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

enum class ProfileMode { AUTO, HOME, REMOTE }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class LanguageMode { SYSTEM, ITALIAN, ENGLISH }

/**
 * Una Station salvata dall'utente. Il profilo contiene solo ciò che serve per
 * collegarsi: nome scelto, URL, credenziali e URL remoto opzionale.
 */
data class StationProfile(
    val id: String,
    val name: String,
    val host: String,
    val remoteHost: String = "",
    val username: String = RouterSettings.DEFAULT_USER,
    val password: String = "",
)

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
    /** Blocco con impronta/PIN all'avvio; vale anche per la build di release. */
    val biometricEnabled: Boolean = true,
    /** Lingua dell'app; il default segue la lingua di sistema. */
    val language: LanguageMode = LanguageMode.SYSTEM,
) {
    companion object {
        const val DEFAULT_HOST = "http://vodafone.station"
        const val DEFAULT_USER = "vodafone"
        const val DEFAULT_UPDATE_URL = "https://raw.githubusercontent.com/Megaantony00/station-control/main/update.json"
        val KNOWN_HOSTS = listOf(
            "http://vodafone.station",
            "http://192.168.1.1",
        )

        /** Normalizza un URL scritto a mano: aggiunge lo schema e tiene solo host/porta. */
        fun normalizeHost(raw: String): String {
            var value = raw.trim()
            if (value.isBlank()) return ""
            val scheme = when {
                value.startsWith("https://") -> "https://"
                value.startsWith("http://") -> "http://"
                else -> {
                    value = "http://$value"
                    "http://"
                }
            }
            val host = value.removePrefix("http://").removePrefix("https://")
                .substringBefore('/')
                .trim()
            if (host.isBlank()) return ""
            return scheme + host
        }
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
            biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC, true),
            language = runCatching {
                LanguageMode.valueOf(
                    prefs.getString(KEY_LANGUAGE, LanguageMode.SYSTEM.name)!!,
                )
            }.getOrDefault(LanguageMode.SYSTEM),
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
            .putBoolean(KEY_BIOMETRIC, settings.biometricEnabled)
            .putString(KEY_LANGUAGE, settings.language.name)
            .apply()
    }

    /** Profili delle Station configurate. La funzione è opzionale e disattiva di default. */
    fun loadProfiles(): List<StationProfile> {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id", "").trim()
                if (id.isEmpty()) return@mapNotNull null
                StationProfile(
                    id = id,
                    name = o.optString("name", "Station").ifBlank { "Station" },
                    host = o.optString("host", RouterSettings.DEFAULT_HOST)
                        .ifBlank { RouterSettings.DEFAULT_HOST },
                    remoteHost = o.optString("remoteHost", ""),
                    username = o.optString("username", RouterSettings.DEFAULT_USER)
                        .ifBlank { RouterSettings.DEFAULT_USER },
                    password = o.optString("password", ""),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveProfiles(profiles: List<StationProfile>) {
        val array = org.json.JSONArray()
        profiles.forEach { profile ->
            array.put(
                org.json.JSONObject()
                    .put("id", profile.id)
                    .put("name", profile.name)
                    .put("host", profile.host)
                    .put("remoteHost", profile.remoteHost)
                    .put("username", profile.username)
                    .put("password", profile.password),
            )
        }
        prefs.edit().putString(KEY_PROFILES, array.toString()).apply()
    }

    fun loadMultiStation(): Boolean = prefs.getBoolean(KEY_MULTI_STATION, false)

    fun saveMultiStation(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MULTI_STATION, enabled).apply()
    }

    fun loadActiveProfileId(): String? = prefs.getString(KEY_ACTIVE_PROFILE, null)

    fun saveActiveProfileId(id: String?) {
        prefs.edit().apply {
            if (id.isNullOrBlank()) remove(KEY_ACTIVE_PROFILE) else putString(KEY_ACTIVE_PROFILE, id)
        }.apply()
    }

    /** URL personalizzati aggiunti con il riquadro tratteggiato. */
    fun loadCustomHosts(): List<String> {
        val raw = prefs.getString(KEY_CUSTOM_HOSTS, null) ?: return emptyList()
        return runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                RouterSettings.normalizeHost(array.optString(i, "")).ifBlank { null }
            }.distinct()
        }.getOrDefault(emptyList())
    }

    fun saveCustomHosts(hosts: List<String>) {
        val array = org.json.JSONArray()
        hosts.map { RouterSettings.normalizeHost(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { array.put(it) }
        prefs.edit().putString(KEY_CUSTOM_HOSTS, array.toString()).apply()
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
        const val KEY_BIOMETRIC = "biometric_enabled"
        const val KEY_LANGUAGE = "language_mode"
        const val KEY_PROFILES = "station_profiles"
        const val KEY_MULTI_STATION = "multi_station"
        const val KEY_ACTIVE_PROFILE = "active_profile"
        const val KEY_CUSTOM_HOSTS = "custom_hosts"
        const val KEY_BLOCKED = "blocked_rules"
        const val KEY_ALIASES = "device_aliases"
        const val KEY_KINDS = "device_kinds"
        const val KEY_SCHEMA = "schema_version"
        const val SCHEMA_VERSION = 6
    }
}







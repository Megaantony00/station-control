package it.remake.station.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Backup completo della configurazione dell'app: impostazioni della Station attiva,
 * profili multipli, URL personalizzati, nomi/tipi/blocchi. Contiene le credenziali,
 * quindi viene sempre cifrato con una password scelta dall'utente.
 */
data class FullBackupData(
    val settings: RouterSettings,
    val profiles: List<StationProfile>,
    val multiStation: Boolean,
    val activeProfileId: String?,
    val customHosts: List<String>,
    val aliases: Map<String, String>,
    val kinds: Map<String, String>,
    val blocked: List<MacRule>,
)

object FullBackupCodec {

    private const val FORMAT = "station-control-backup"
    private const val VERSION = 1
    private const val ITERATIONS = 100_000
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128

    fun encode(data: FullBackupData, password: String): String {
        require(password.length >= 8) {
            AppLocale.t(
                "La password del backup deve avere almeno 8 caratteri",
                "The backup password must be at least 8 characters",
            )
        }
        val payload = toJson(data).toString()
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val encrypted = cipher.doFinal(payload.toByteArray(Charsets.UTF_8))

        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("kdf", "PBKDF2WithHmacSHA256")
            .put("iterations", ITERATIONS)
            .put("salt", b64(salt))
            .put("iv", b64(iv))
            .put("cipher", "AES/GCM/NoPadding")
            .put("ct", b64(encrypted))
            .toString(2)
    }

    fun decode(text: String, password: String): FullBackupData {
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT) {
            AppLocale.t("File di backup non riconosciuto", "Unrecognized backup file")
        }
        require(root.optInt("version", 0) == VERSION) {
            AppLocale.t("Versione del backup non supportata", "Unsupported backup version")
        }
        require(root.optString("cipher") == "AES/GCM/NoPadding") {
            AppLocale.t("Cifratura del backup non supportata", "Unsupported backup encryption")
        }
        val iterations = root.optInt("iterations", 0)
        require(iterations in 10_000..1_000_000) {
            AppLocale.t("Parametri del backup non validi", "Invalid backup parameters")
        }
        val salt = unb64(root.optString("salt"))
        val iv = unb64(root.optString("iv"))
        val encrypted = unb64(root.optString("ct"))
        require(salt.size >= 16 && iv.size == 12 && encrypted.isNotEmpty()) {
            AppLocale.t("File di backup incompleto", "Incomplete backup file")
        }

        val key = deriveKey(password, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val plain = try {
            cipher.doFinal(encrypted)
        } catch (_: Exception) {
            error(AppLocale.t("Password errata o file di backup corrotto", "Wrong password or corrupted backup file"))
        }
        return fromJson(JSONObject(String(plain, Charsets.UTF_8)))
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int = ITERATIONS): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    private fun toJson(data: FullBackupData): JSONObject = JSONObject().apply {
        put("settings", settingsToJson(data.settings))
        put("profiles", JSONArray().apply {
            data.profiles.forEach { profile -> put(profileToJson(profile)) }
        })
        put("multiStation", data.multiStation)
        put("activeProfileId", data.activeProfileId ?: "")
        put("customHosts", JSONArray(data.customHosts))
        put("aliases", JSONObject(data.aliases as Map<*, *>))
        put("kinds", JSONObject(data.kinds as Map<*, *>))
        put("blocked", JSONArray().apply {
            data.blocked.forEach { rule ->
                put(JSONObject().put("name", rule.name).put("mac", rule.mac))
            }
        })
    }

    private fun fromJson(root: JSONObject): FullBackupData = FullBackupData(
        settings = settingsFromJson(root.optJSONObject("settings")),
        profiles = root.optJSONArray("profiles").let { array ->
            if (array == null) emptyList() else buildList {
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { add(profileFromJson(it)) }
                }
            }
        },
        multiStation = root.optBoolean("multiStation", false),
        activeProfileId = root.optString("activeProfileId", "").ifBlank { null },
        customHosts = root.optJSONArray("customHosts").let { array ->
            if (array == null) emptyList() else buildList {
                for (i in 0 until array.length()) {
                    RouterSettings.normalizeHost(array.optString(i, "")).ifBlank { null }?.let { add(it) }
                }
            }
        }.distinct(),
        aliases = mapFromJson(root.optJSONObject("aliases")),
        kinds = mapFromJson(root.optJSONObject("kinds")),
        blocked = root.optJSONArray("blocked").let { array ->
            if (array == null) emptyList() else buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val mac = obj.optString("mac", "").trim()
                    if (mac.isNotBlank()) add(MacRule(obj.optString("name", mac), mac))
                }
            }
        },
    )

    private fun settingsToJson(settings: RouterSettings): JSONObject = JSONObject().apply {
        put("host", settings.host)
        put("remoteHost", settings.remoteHost)
        put("username", settings.username)
        put("password", settings.password)
        put("mode", settings.mode.name)
        put("theme", settings.theme.name)
        put("updateUrl", settings.updateUrl)
        put("biometricEnabled", settings.biometricEnabled)
        put("language", settings.language.name)
    }

    private fun settingsFromJson(obj: JSONObject?): RouterSettings {
        if (obj == null) return RouterSettings()
        return RouterSettings(
            host = obj.optString("host", RouterSettings.DEFAULT_HOST)
                .ifBlank { RouterSettings.DEFAULT_HOST },
            remoteHost = obj.optString("remoteHost", ""),
            username = obj.optString("username", RouterSettings.DEFAULT_USER)
                .ifBlank { RouterSettings.DEFAULT_USER },
            password = obj.optString("password", ""),
            demo = false,
            mode = runCatching {
                ProfileMode.valueOf(obj.optString("mode", ProfileMode.AUTO.name))
            }.getOrDefault(ProfileMode.AUTO),
            theme = runCatching {
                ThemeMode.valueOf(obj.optString("theme", ThemeMode.SYSTEM.name))
            }.getOrDefault(ThemeMode.SYSTEM),
            updateUrl = obj.optString("updateUrl", RouterSettings.DEFAULT_UPDATE_URL)
                .ifBlank { RouterSettings.DEFAULT_UPDATE_URL },
            biometricEnabled = obj.optBoolean("biometricEnabled", true),
            language = runCatching {
                LanguageMode.valueOf(obj.optString("language", LanguageMode.SYSTEM.name))
            }.getOrDefault(LanguageMode.SYSTEM),
        )
    }

    private fun profileToJson(profile: StationProfile): JSONObject = JSONObject().apply {
        put("id", profile.id)
        put("name", profile.name)
        put("host", profile.host)
        put("remoteHost", profile.remoteHost)
        put("username", profile.username)
        put("password", profile.password)
    }

    private fun profileFromJson(obj: JSONObject): StationProfile = StationProfile(
        id = obj.optString("id", "").ifBlank { java.util.UUID.randomUUID().toString() },
        name = obj.optString("name", "Station").ifBlank { "Station" },
        host = RouterSettings.normalizeHost(obj.optString("host", RouterSettings.DEFAULT_HOST))
            .ifBlank { RouterSettings.DEFAULT_HOST },
        remoteHost = obj.optString("remoteHost", ""),
        username = obj.optString("username", RouterSettings.DEFAULT_USER)
            .ifBlank { RouterSettings.DEFAULT_USER },
        password = obj.optString("password", ""),
    )

    private fun mapFromJson(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        return buildMap {
            obj.keys().forEach { key -> put(key, obj.optString(key, "")) }
        }
    }

    private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun unb64(value: String): ByteArray = runCatching { Base64.getDecoder().decode(value) }
        .getOrElse { error(AppLocale.t("File di backup non valido", "Invalid backup file")) }
}

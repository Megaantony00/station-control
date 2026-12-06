package it.remake.station.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Manifest di aggiornamento:
 * {
 *   "versionCode": 60, "versionName": "1.10.0",
 *   "apk": "https://…", "sha256": "…",
 *   "notes": "…",
 *   "releases": [
 *     {"versionCode": 60, "versionName": "1.10.0", "notes": "…"},
 *     {"versionCode": 59, "versionName": "1.9.6", "notes": "…"}
 *   ]
 * }
 *
 * [notes] è già cumulativo: contiene le note di tutte le versioni successive
 * a quella installata, non solo dell'ultima.
 */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String,
)

object UpdateChecker {

    suspend fun check(url: String, currentVersionCode: Int): Result<UpdateInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(url.isNotBlank()) {
                    AppLocale.t("URL aggiornamenti non configurato", "Update URL not configured")
                }
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                parseManifest(text, currentVersionCode)
            }
        }

    internal fun parseManifest(text: String, currentVersionCode: Int): UpdateInfo {
        val obj = JSONObject(text)
        val latestCode = obj.optInt("versionCode", 0)
        val latestName = obj.optString("versionName", "")
        val apkUrl = obj.optString("apk", "")
        val sha256 = obj.optString("sha256", "")
        require(latestCode > 0 && apkUrl.isNotBlank()) {
            AppLocale.t(
                "Manifest non valido: servono versionCode e apk",
                "Invalid manifest: versionCode and apk are required",
            )
        }
        // I manifest vecchi non hanno lo hash: il controllo resta possibile,
        // ma il download richiede comunque uno SHA-256 valido.
        if (sha256.isNotBlank()) {
            require(sha256.matches(Regex("^[a-fA-F0-9]{64}$"))) {
                AppLocale.t(
                    "Manifest non valido: sha256 dell'APK non corretto",
                    "Invalid manifest: wrong APK sha256",
                )
            }
        }

        val cumulative = buildCumulativeNotes(obj.optJSONArray("releases"), currentVersionCode)
        return UpdateInfo(
            versionCode = latestCode,
            versionName = latestName,
            apkUrl = apkUrl,
            sha256 = sha256.lowercase(),
            notes = cumulative.ifBlank { obj.optString("notes", "") },
        )
    }

    private fun buildCumulativeNotes(releases: JSONArray?, currentVersionCode: Int): String {
        if (releases == null) return ""
        val newer = mutableListOf<Pair<Int, String>>()
        for (i in 0 until releases.length()) {
            val release = releases.optJSONObject(i) ?: continue
            val code = release.optInt("versionCode", 0)
            val notes = release.optString("notes", "").trim()
            if (code > currentVersionCode && notes.isNotBlank()) {
                val name = release.optString("versionName", code.toString())
                newer += code to "$name\n$notes"
            }
        }
        return newer.sortedByDescending { it.first }
            .joinToString("\n\n") { it.second }
            .trim()
    }

    internal fun toHex(bytes: ByteArray): String = bytes.joinToString("") { byte ->
        (byte.toInt() and 0xff).toString(16).padStart(2, '0')
    }

    suspend fun download(url: String, dest: File, expectedSha256: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(expectedSha256.matches(Regex("^[a-fA-F0-9]{64}$"))) {
                    AppLocale.t("Hash APK mancante o non valido", "Missing or invalid APK hash")
                }
                dest.parentFile?.mkdirs()
                val digest = MessageDigest.getInstance("SHA-256")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 60_000
                }
                conn.inputStream.use { input ->
                    dest.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                        }
                    }
                }
                val actual = toHex(digest.digest())
                if (!actual.equals(expectedSha256, ignoreCase = true)) {
                    dest.delete()
                    error(
                        AppLocale.t(
                            "Hash APK non valido: il file scaricato è stato eliminato",
                            "Invalid APK hash: the downloaded file was deleted",
                        ),
                    )
                }
                dest
            }
        }
}

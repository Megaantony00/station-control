package it.remake.station.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Manifest di aggiornamento: {"versionCode":48,"versionName":"1.8.0","apk":"https://…","notes":"…"}. */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notes: String,
)

object UpdateChecker {

    suspend fun check(url: String): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            require(url.isNotBlank()) { "URL aggiornamenti non configurato" }
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val obj = JSONObject(text)
            val info = UpdateInfo(
                versionCode = obj.optInt("versionCode", 0),
                versionName = obj.optString("versionName", ""),
                apkUrl = obj.optString("apk", ""),
                notes = obj.optString("notes", ""),
            )
            require(info.versionCode > 0 && info.apkUrl.isNotBlank()) {
                "Manifest non valido: servono versionCode e apk"
            }
            info
        }
    }

    suspend fun download(url: String, dest: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            dest.parentFile?.mkdirs()
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 60_000
            }
            conn.inputStream.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest
        }
    }
}


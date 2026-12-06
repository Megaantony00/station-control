package it.remake.station.data

/** Tipo di dispositivo mostrato nell'elenco: id stabile, etichette, icona. */
data class DeviceType(
    val id: String,
    val label: String,
    val labelEn: String,
    val emoji: String,
)

val DEVICE_TYPES = listOf(
    DeviceType("smartphone", "Smartphone", "Smartphone", "📱"),
    DeviceType("tablet", "Tablet", "Tablet", "📲"),
    DeviceType("computer", "Computer", "Computer", "💻"),
    DeviceType("tv", "TV", "TV", "📺"),
    DeviceType("console", "Console", "Console", "🎮"),
    DeviceType("speaker", "Altoparlante", "Speaker", "🔊"),
    DeviceType("iot", "Dispositivo IoT", "IoT device", "🔌"),
    DeviceType("printer", "Stampante", "Printer", "🖨️"),
    DeviceType("other", "Altro", "Other", "❓"),
)

/** Traduce i nomi del firmware e i valori salvati dalle versioni vecchie in id. */
fun normalizeKind(raw: String?): String? {
    val value = raw?.trim()?.lowercase() ?: return null
    if (value.isEmpty()) return null
    return when (value) {
        "phone", "smartphone", "mobile", "cellulare" -> "smartphone"
        "tablet", "ipad" -> "tablet"
        "pc", "computer", "laptop", "notebook" -> "computer"
        "tv", "television", "smart tv", "smarttv" -> "tv"
        "console", "game", "gaming" -> "console"
        "speaker", "audio", "alexa", "echo", "cassa" -> "speaker"
        "printer", "stampante" -> "printer"
        "iot", "camera", "ipcam", "telecamera", "clima", "climate", "conditioner",
        "condizionatore", "appliance", "elettrodomestico" -> "iot"
        "other", "altro" -> "other"
        else -> value
    }
}

fun typeById(id: String?): DeviceType? = DEVICE_TYPES.firstOrNull { it.id == id }

/** Etichetta da mostrare per un tipo (o per il valore grezzo del firmware). */
fun typeLabel(raw: String?): String? {
    val id = normalizeKind(raw) ?: return null
    val type = typeById(id)
    return if (type != null) {
        AppLocale.t(type.label, type.labelEn)
    } else {
        raw?.trim()?.replaceFirstChar { it.uppercase() }
    }
}

/** Icona da mostrare accanto al nome. */
fun typeEmoji(raw: String?): String {
    val id = normalizeKind(raw) ?: return "•"
    return typeById(id)?.emoji ?: "❓"
}

/** Etichetta della connessione: Ethernet (con eventuale Wi-Fi) oppure Wi-Fi con la banda. */
fun connectionLabel(band: String?, connection: DeviceConnection): String? {
    val cleanBand = band?.trim()
        ?.replace("GHz", " GHz")
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    return when (connection) {
        DeviceConnection.ETHERNET -> {
            if (cleanBand == null) {
                AppLocale.t("Ethernet", "Ethernet")
            } else {
                AppLocale.t("Ethernet + Wi-Fi $cleanBand", "Ethernet + Wi-Fi $cleanBand")
            }
        }
        DeviceConnection.WIFI -> {
            if (cleanBand == null) {
                AppLocale.t("Wi-Fi", "Wi-Fi")
            } else {
                AppLocale.t("Wi-Fi $cleanBand", "Wi-Fi $cleanBand")
            }
        }
        DeviceConnection.UNKNOWN -> null
    }
}


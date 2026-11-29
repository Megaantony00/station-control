package it.remake.station.data

/** Tipo di dispositivo mostrato nell'elenco: id stabile, etichetta italiana, icona. */
data class DeviceType(val id: String, val label: String, val emoji: String)

val DEVICE_TYPES = listOf(
    DeviceType("smartphone", "Smartphone", "📱"),
    DeviceType("tablet", "Tablet", "📲"),
    DeviceType("computer", "Computer", "💻"),
    DeviceType("tv", "TV", "📺"),
    DeviceType("console", "Console", "🎮"),
    DeviceType("speaker", "Altoparlante", "🔊"),
    DeviceType("iot", "Dispositivo IoT", "🔌"),
    DeviceType("printer", "Stampante", "🖨️"),
    DeviceType("other", "Altro", "❓"),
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
    return typeById(id)?.label ?: raw?.trim()?.replaceFirstChar { it.uppercase() }
}

/** Icona da mostrare accanto al nome. */
fun typeEmoji(raw: String?): String {
    val id = normalizeKind(raw) ?: return "•"
    return typeById(id)?.emoji ?: "❓"
}


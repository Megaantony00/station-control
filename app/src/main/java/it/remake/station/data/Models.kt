package it.remake.station.data

enum class DeviceConnection { WIFI, ETHERNET, UNKNOWN }

/** Un dispositivo visto dalla Station nella pagina `overview`. */
data class HomeDevice(
    val online: Boolean,
    val kind: String?,
    val name: String?,
    val mac: String?,
    val ip: String?,
    val ipv6: String?,
    val band: String?,
    val connection: DeviceConnection = DeviceConnection.UNKNOWN,
)

/** Un dispositivo visto da una delle Station configurate. */
data class StationDevice(
    val station: String,
    val device: HomeDevice,
)

/** Stato letto da `/data/overview.json`. */
data class Overview(
    val devices: List<HomeDevice>,
    val deviceCount: Int,
    val downloadRate: String?,
    val uploadRate: String?,
    val wifiSecure: Boolean,
    val wps: Boolean,
    val scheduleEnabled: Boolean,
    val raw: Map<String, String>,
) {
    val onlineDevices: Int get() = devices.count { it.online }
}

/** Risultato di un caricamento completo. */
data class Snapshot(
    val host: String,
    val overview: Overview?,
    val error: String?,
    val loadedAt: Long,
) {
    val ok: Boolean get() = overview != null
}


package it.remake.station.data

/**
 * Unisce le liste delle Station per la vista "Tutta la LAN".
 * Lo stesso IP compare una volta: se un dispositivo è Wi-Fi su una Station e
 * visto via Ethernet sull'altra, vince la voce Wi-Fi (la Station a cui è associato).
 */
internal fun mergeLanDevices(entries: List<StationDevice>): List<StationDevice> {
    return entries
        .groupBy { entry ->
            entry.device.ip?.takeIf { it.isNotBlank() }
                ?: normalizeMac(entry.device.mac)
                ?: entry.device.name
                ?: "?"
        }
        .values
        .mapNotNull { group ->
            group.minWithOrNull(
                compareBy<StationDevice> { rank(it.device) }.thenBy { it.station },
            )
        }
        .sortedWith(
            compareByDescending<StationDevice> { it.device.online }
                .thenBy { it.device.name ?: it.device.ip ?: "" },
        )
}

private fun rank(device: HomeDevice): Int = when {
    device.online && device.connection == DeviceConnection.WIFI -> 0
    device.online && device.connection == DeviceConnection.ETHERNET -> 1
    device.connection == DeviceConnection.WIFI -> 2
    device.connection == DeviceConnection.ETHERNET -> 3
    else -> 4
}

/**
 * Sceglie il profilo la cui Station elenca l'IP locale tra i dispositivi **Wi-Fi**
 * online. Il campo `ethernet` non va usato: una Station collegata in LAN vede come
 * Ethernet anche i client Wi-Fi dell'altra, quindi darebbe falsi positivi.
 */
internal fun profileForLocalIp(
    localIps: Set<String>,
    candidates: List<Pair<StationProfile, List<HomeDevice>>>,
): StationProfile? {
    if (localIps.isEmpty()) return null
    return candidates.firstOrNull { (_, devices) ->
        devices.any {
            it.online && it.connection == DeviceConnection.WIFI && it.ip in localIps
        }
    }?.first
}


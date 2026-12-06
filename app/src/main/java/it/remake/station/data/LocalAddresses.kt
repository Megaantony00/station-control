package it.remake.station.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address

/**
 * Indirizzi IPv4 del dispositivo sulle reti Wi-Fi/Ethernet.
 * Servono a riconoscere quale Station sta servendo il dispositivo: il suo IP
 * compare solo nella lista client di quella Station.
 */
object LocalAddresses {

    @Suppress("DEPRECATION")
    fun ipv4(context: Context): Set<String> {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return emptySet()
        val out = mutableSetOf<String>()
        manager.allNetworks.forEach networks@{ network ->
            val caps = manager.getNetworkCapabilities(network) ?: return@networks
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) {
                return@networks
            }
            val props = manager.getLinkProperties(network) ?: return@networks
            props.linkAddresses.forEach { link ->
                val address = link.address
                if (address is Inet4Address && !address.isLoopbackAddress) {
                    address.hostAddress?.let { out += it }
                }
            }
        }
        return out
    }
}

package it.remake.station.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface

/**
 * Riconosce una VPN Tailscale attiva senza permessi speciali:
 * - deve esserci una rete con trasporto VPN
 * - deve esistere un'interfaccia con indirizzo 100.64.0.0/10 (IPv4 Tailscale)
 *   oppure fd7a:115c:a1e0::/48 (ULA IPv6 Tailscale)
 */
object TailscaleDetector {

    fun isConnected(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val vpnActive = runCatching {
            cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }.getOrDefault(false)
        if (!vpnActive) return false

        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList().any { nif ->
                nif.isUp && nif.interfaceAddresses.any { addr ->
                    when (val ip = addr.address) {
                        is Inet4Address -> isTailscaleV4(ip.address)
                        is Inet6Address -> isTailscaleV6(ip.address)
                        else -> false
                    }
                }
            }
        }.getOrDefault(false)
    }

    private fun isTailscaleV4(bytes: ByteArray): Boolean {
        if (bytes.size < 2) return false
        val a = bytes[0].toInt() and 0xFF
        val b = bytes[1].toInt() and 0xFF
        return a == 100 && b in 64..127
    }

    private fun isTailscaleV6(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val p0 = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
        val p1 = ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)
        return p0 == 0xfd7a && p1 == 0x115c
    }
}


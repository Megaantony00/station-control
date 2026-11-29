package it.remake.station.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** Apre l'app VPN installata. Non attiva la VPN: quello lo fa l'utente. */
object VpnLauncher {

    private val CANDIDATES = listOf(
        "com.tailscale.ipn",
        "com.wireguard.android",
        "org.wireguard.android",
        "com.vpn.ac",
        "net.openvpn.openvpn",
    )

    fun installedPackage(context: Context): String? {
        val pm = context.packageManager
        return CANDIDATES.firstOrNull { pkg ->
            runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null
        }
    }

    fun open(context: Context): Boolean {
        val pkg = installedPackage(context) ?: return false
        val intent: Intent? = context.packageManager.getLaunchIntentForPackage(pkg)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (intent != null) {
            runCatching { context.startActivity(intent) }.isSuccess
        } else {
            false
        }
    }
}


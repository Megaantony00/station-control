package it.remake.station.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import it.remake.station.MainActivity
import it.remake.station.R

/**
 * Resta in ascolto per qualche minuto dopo che l'utente ha aperto l'app VPN.
 * Quando rileva una VPN Tailscale attiva pubblica la notifica "Torna a Station Control".
 */
class VpnWatchService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var callback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannels()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildWaiting(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )

        val cm = getSystemService(ConnectivityManager::class.java)
        callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = check()

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = check()

            private fun check() {
                if (TailscaleDetector.isConnected(this@VpnWatchService)) {
                    notifyReady()
                    stopSelf()
                }
            }
        }

        runCatching {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .build()
            cm?.registerNetworkCallback(request, callback!!)
        }

        // Se dopo 10 minuti non è successo nulla, smette di occupare spazio.
        handler.postDelayed({ stopSelf() }, 10 * 60 * 1000L)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { callback?.let { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) } }
        callback = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun buildWaiting(): Notification =
        NotificationCompat.Builder(this, CHANNEL_WAITING)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("In attesa della VPN Tailscale")
            .setContentText("Quando la VPN è attiva ti avviso per tornare all'app.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    private fun notifyReady() {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_READY)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("VPN Tailscale connessa")
            .setContentText("Tocca per tornare a Station Control.")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .build()
        getSystemService(NotificationManager::class.java)?.notify(READY_ID, notification)
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_WAITING, "Attesa VPN", NotificationManager.IMPORTANCE_LOW),
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_READY, "VPN pronta", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    companion object {
        private const val CHANNEL_WAITING = "vpn_watch"
        private const val CHANNEL_READY = "vpn_ready"
        private const val NOTIFICATION_ID = 41
        private const val READY_ID = 42

        fun start(context: Context) {
            val intent = Intent(context, VpnWatchService::class.java)
            runCatching { context.startForegroundService(intent) }
        }
    }
}


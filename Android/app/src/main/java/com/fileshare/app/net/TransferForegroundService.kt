package com.fileshare.app.net

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.fileshare.app.MainActivity
import com.fileshare.app.data.SettingsRepository
import com.fileshare.app.data.Strings

// Keeps UDP discovery and the TCP file-receive listener alive while the app is open —
// this protects against Android putting the socket to sleep in the background (Doze/App Standby).
// The service is stopped explicitly from MainActivity.onDestroy() when the app is actually
// closed, so it does not linger forever in the background after the window is closed.
class TransferForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "localshare_active"
        private const val NOTIF_ID = 1
    }

    private val binder = LocalBinder()
    lateinit var discovery: DiscoveryManager
        private set
    lateinit var transferServer: TransferServer
        private set

    inner class LocalBinder : Binder() {
        fun getService(): TransferForegroundService = this@TransferForegroundService
    }

    override fun onCreate() {
        super.onCreate()
        val settings = SettingsRepository(this)
        Strings.lang = settings.language
        discovery = DiscoveryManager(this, settings.deviceId, settings.deviceName)
        transferServer = TransferServer(this)

        createChannel()
        startForeground(NOTIF_ID, buildNotification())

        discovery.start()
        transferServer.start(NetworkPorts.TRANSFER_PORT)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        discovery.stop()
        transferServer.stop()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, Strings.get("notifActiveTitle"), NotificationManager.IMPORTANCE_MIN
            )
            channel.description = Strings.get("notifActiveText")
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(Strings.get("notifActiveTitle"))
            .setContentText(Strings.get("notifActiveText"))
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
    }
}

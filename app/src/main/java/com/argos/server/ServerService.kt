package com.argos.server

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder

class ServerService : Service() {
    companion object {
        const val PORT = 8443
        @Volatile var running = false
    }
    private var httpd: ArgosHttpd? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        startForeground(1, notification())
        if (httpd == null) {
            httpd = ArgosHttpd(Store(this), Auth(this), PORT).also { it.start(60_000, false) }
            @Suppress("DEPRECATION")
            wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "argos").also { it.acquire() }
            running = true
        }
        return START_STICKY
    }

    override fun onDestroy() {
        httpd?.stop(); httpd = null
        wifi?.takeIf { it.isHeld }?.release()
        running = false
        super.onDestroy()
    }

    private fun notification(): Notification {
        val b = if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("argos", "ARGOS", NotificationManager.IMPORTANCE_MIN))
            Notification.Builder(this, "argos")
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this).setPriority(Notification.PRIORITY_MIN)
        }
        return b.setContentTitle("ARGOS activo").setSmallIcon(android.R.drawable.ic_menu_gallery).build()
    }
}

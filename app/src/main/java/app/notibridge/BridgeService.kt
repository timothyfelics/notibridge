package app.notibridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Foreground service so the receiver keeps listening when the UI is closed. */
class BridgeService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("svc", "Bridge status", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, "svc")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Notibridge is running")
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
        Bridge.start(this)
        return START_STICKY
    }

    override fun onDestroy() { Bridge.stop() }
}

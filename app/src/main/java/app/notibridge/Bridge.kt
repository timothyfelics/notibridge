package app.notibridge

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

object Bridge {
    @Volatile private var router: Router? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val status = MutableStateFlow("Off")
    val lanPeers = MutableStateFlow(0)

    @Synchronized
    fun start(ctx: Context) {
        val c = ctx.applicationContext
        val p = Prefs(c)
        if (router != null || !p.enabled || p.secret.isBlank()) return
        val key = Crypto.deriveKey(p.secret)
        val manual = p.manualPeers.split(',', ' ', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val transports = buildList<Transport> {
            if (p.useLan) add(LanTransport(c, key, p.deviceId, manual))
            if (p.useBluetooth) add(BluetoothTransport(c))
        }
        if (transports.isEmpty()) {
            status.value = "No connection type enabled"
            return
        }
        val r = Router(
            transports,
            key,
            p.deviceId,
        ) { m -> Notifier.handle(c, p, m) }
        r.start()
        router = r
        status.value = "Running, waiting for devices"
    }

    fun restart(ctx: Context) {
        stop()
        start(ctx)
    }

    @Synchronized
    fun stop() {
        router?.stop()
        router = null
        status.value = "Off"
    }

    /** Sends a sample notification so pairing can be verified without waiting for a real one. */
    fun sendTest(ctx: Context) {
        val now = System.currentTimeMillis()
        send(Msg("post", Prefs(ctx).deviceId, "test-$now", ctx.packageName, "Notibridge",
            "Test notification", "Sent from ${Build.MODEL}", now))
    }

    fun send(m: Msg) {
        val r = router ?: return
        scope.launch {
            val res = r.send(m)
            status.value = if (res.via != null) {
                "Running, sent via ${res.via} to ${res.count} device(s)"
            } else {
                "Running, not delivered. ${res.detail}"
            }
        }
    }
}

/** Shows mirrored notifications locally (system notification and/or pop-up) and applies remote dismissals. */
object Notifier {
    private const val CH = "mirrored"

    fun handle(c: Context, p: Prefs, m: Msg) {
        if (!p.receive) return
        val nm = c.getSystemService(NotificationManager::class.java)
        when (m.type) {
            "post" -> {
                val canPost = nm.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 ||
                    c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
                val mode = p.displayMode
                val popup = when (mode) {
                    DisplayMode.POPUP, DisplayMode.BOTH -> true
                    DisplayMode.AUTO -> !canPost
                    else -> false
                }
                val system = when (mode) {
                    DisplayMode.NOTIFICATION, DisplayMode.BOTH -> true
                    DisplayMode.AUTO -> canPost
                    else -> false
                }
                if (popup) Overlay.show(c, p, m.app, m.title.ifBlank { m.app }, m.text)
                if (system && canPost) {
                    nm.createNotificationChannel(
                        NotificationChannel(CH, "Mirrored notifications", NotificationManager.IMPORTANCE_HIGH)
                    )
                    val n = Notification.Builder(c, CH)
                        .setSmallIcon(R.drawable.ic_stat)
                        .setContentTitle(m.title.ifBlank { m.app })
                        .setContentText(m.text)
                        .setSubText(m.app)
                        .setWhen(m.ts)
                        .setShowWhen(true)
                        .setAutoCancel(true)
                        .build()
                    // The original notification key is used as the tag so removals can be traced back.
                    nm.notify(m.key, m.key.hashCode(), n)
                }
            }
            "dismiss" -> if (p.syncDismiss) {
                nm.cancel(m.key, m.key.hashCode())
                CaptureService.inst?.cancelNotification(m.key)
            }
        }
    }
}

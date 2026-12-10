package app.notibridge

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class CaptureService : NotificationListenerService() {
    companion object { @Volatile var inst: CaptureService? = null }

    override fun onListenerConnected() {
        inst = this
        if (Prefs(this).enabled) Bridge.start(this)
    }

    override fun onListenerDisconnected() { inst = null }

    override fun onNotificationPosted(s: StatusBarNotification) {
        val p = Prefs(this)
        if (!p.send) return
        if (s.packageName == packageName || s.isOngoing) return
        if (!p.appAllowed(s.packageName)) return
        if (s.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val e = s.notification.extras
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val share = p.showText

        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(s.packageName, 0)).toString()
        } catch (x: Exception) { s.packageName }

        Bridge.send(
            Msg(
                "post", p.deviceId, s.key, s.packageName, app,
                if (share) title else app,
                if (share) text else "New notification",
                s.postTime,
            )
        )
    }

    override fun onNotificationRemoved(s: StatusBarNotification) {
        val p = Prefs(this)
        if (!p.syncDismiss) return
        if (s.packageName != packageName && !p.appAllowed(s.packageName)) return
        // A removed mirrored notification carries the original key as its tag.
        val key = if (s.packageName == packageName) s.tag else s.key
        if (key == null) return
        Bridge.send(Msg("dismiss", p.deviceId, key))
    }
}

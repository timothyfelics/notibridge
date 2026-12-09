package app.notibridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val p = Prefs(c)
        if (i.action == Intent.ACTION_BOOT_COMPLETED && p.enabled && p.startOnBoot && p.secret.isNotBlank()) {
            ContextCompat.startForegroundService(c, Intent(c, BridgeService::class.java))
        }
    }
}

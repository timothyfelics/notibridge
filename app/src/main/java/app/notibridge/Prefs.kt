package app.notibridge

import android.content.Context
import java.util.UUID

enum class DisplayMode { AUTO, NOTIFICATION, POPUP, BOTH }

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("notibridge", Context.MODE_PRIVATE)

    private fun flag(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun setFlag(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()

    var secret: String
        get() = sp.getString("secret", "") ?: ""
        set(v) = sp.edit().putString("secret", v).apply()

    /** Master switch for the bridge. */
    var enabled: Boolean get() = flag("enabled", false); set(v) = setFlag("enabled", v)
    /** Share this device's notifications with paired devices. */
    var send: Boolean get() = flag("send", true); set(v) = setFlag("send", v)
    /** Show notifications that arrive from paired devices. */
    var receive: Boolean get() = flag("receive", true); set(v) = setFlag("receive", v)
    /** Dismissing a notification on one device dismisses it on the other. */
    var syncDismiss: Boolean get() = flag("sync", true); set(v) = setFlag("sync", v)
    /** If off, only the app name is shared, never the notification text. */
    var showText: Boolean get() = flag("text", true); set(v) = setFlag("text", v)
    var useLan: Boolean get() = flag("lan", true); set(v) = setFlag("lan", v)
    var useBluetooth: Boolean get() = flag("bt", true); set(v) = setFlag("bt", v)
    var startOnBoot: Boolean get() = flag("boot", true); set(v) = setFlag("boot", v)

    /** Extra device addresses (comma separated) for networks that block automatic discovery. */
    var manualPeers: String
        get() = sp.getString("manual", "") ?: ""
        set(v) = sp.edit().putString("manual", v).apply()

    /** false: share every app except the chosen ones. true: share only the chosen apps. */
    var onlyChosen: Boolean get() = flag("only", false); set(v) = setFlag("only", v)

    var chosen: Set<String>
        get() = sp.getStringSet("chosen", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("chosen", HashSet(v)).apply()

    /** How incoming notifications are shown on this device. */
    var displayMode: DisplayMode
        get() = try { DisplayMode.valueOf(sp.getString("dmode", "AUTO") ?: "AUTO") } catch (e: Exception) { DisplayMode.AUTO }
        set(v) = sp.edit().putString("dmode", v.name).apply()

    /** Pop-up position on a 3x3 grid, 0 = top left ... 8 = bottom right. */
    var popupPos: Int get() = sp.getInt("ppos", 2); set(v) = sp.edit().putInt("ppos", v).apply()
    var popupSeconds: Int get() = sp.getInt("psec", 8); set(v) = sp.edit().putInt("psec", v).apply()

    fun appAllowed(pkg: String): Boolean = if (onlyChosen) pkg in chosen else pkg !in chosen

    val deviceId: String
        get() = sp.getString("id", null) ?: UUID.randomUUID().toString().also {
            sp.edit().putString("id", it).apply()
        }
}

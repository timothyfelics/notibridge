package app.notibridge

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

class MainActivity : ComponentActivity() {
    private val tick = mutableIntStateOf(0)

    private val askPerms =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick.intValue++ }

    override fun onResume() {
        super.onResume()
        tick.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize()) { Root(prefs, tick.intValue) }
            }
        }
    }

    private fun listenerOn() = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)

    private fun postOn() = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun btOn() = Build.VERSION.SDK_INT < 31 ||
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun generatePass(): String {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val r = SecureRandom()
        return (1..4).joinToString("-") { (1..4).map { chars[r.nextInt(chars.length)] }.joinToString("") }
    }

    @Composable
    private fun AppTheme(content: @Composable () -> Unit) {
        val dark = isSystemInDarkTheme()
        val ctx = LocalContext.current
        val scheme = when {
            Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(ctx)
            Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(ctx)
            dark -> darkColorScheme()
            else -> lightColorScheme()
        }
        MaterialTheme(colorScheme = scheme, content = content)
    }

    @Composable
    private fun Root(prefs: Prefs, tick: Int) {
        var page by remember { mutableIntStateOf(0) }
        BackHandler(enabled = page != 0) { page = 0 }
        when (page) {
            1 -> AboutScreen { page = 0 }
            2 -> AppsScreen(prefs) { page = 0 }
            else -> Screen(prefs, tick, { page = 1 }, { page = 2 })
        }
    }

    @Composable
    private fun Screen(prefs: Prefs, tick: Int, onAbout: () -> Unit, onApps: () -> Unit) {
        val ctx = LocalContext.current
        val status by Bridge.status.collectAsState()
        val lanPeers by Bridge.lanPeers.collectAsState()

        var enabled by remember { mutableStateOf(prefs.enabled) }
        var send by remember { mutableStateOf(prefs.send) }
        var receive by remember { mutableStateOf(prefs.receive) }
        var sync by remember { mutableStateOf(prefs.syncDismiss) }
        var showText by remember { mutableStateOf(prefs.showText) }
        var lan by remember { mutableStateOf(prefs.useLan) }
        var bt by remember { mutableStateOf(prefs.useBluetooth) }
        var boot by remember { mutableStateOf(prefs.startOnBoot) }
        var saved by remember { mutableStateOf(prefs.secret) }
        var draft by remember { mutableStateOf(prefs.secret) }
        var manual by remember { mutableStateOf(prefs.manualPeers) }
        var reveal by remember { mutableStateOf(false) }
        val myIps = remember(tick) { localIps() }
        var error by remember { mutableStateOf<String?>(null) }

        val listenerOk = remember(tick) { listenerOn() }
        val postOk = remember(tick) { postOn() }
        val btOk = remember(tick) { btOn() }

        fun restart() { if (prefs.enabled) Bridge.restart(ctx) }
        val serviceIntent = Intent(ctx, BridgeService::class.java)

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Notibridge", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onAbout) { Text("About") }
            }

            // ---- Master switch + status ----
            Section("Bridge") {
                ToggleRow("Bridge on", "Share and receive notifications while this is on", enabled) { on ->
                    if (on && prefs.secret.length < 6) {
                        error = "Set a pairing passphrase (6+ characters) first."
                    } else {
                        error = null
                        enabled = on
                        prefs.enabled = on
                        if (on) {
                            ContextCompat.startForegroundService(ctx, serviceIntent)
                        } else {
                            ctx.stopService(serviceIntent)
                            Bridge.stop()
                        }
                    }
                }
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val live = status != "Off" && !status.startsWith("No connection")
                    Box(
                        Modifier.size(10.dp).background(
                            if (live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            CircleShape,
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(status, style = MaterialTheme.typography.bodyMedium)
                }
                if (myIps.isNotBlank()) {
                    Text(
                        "This device: $myIps",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (enabled && lan) {
                    Text(
                        "Devices found on LAN: $lanPeers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(
                    enabled = enabled,
                    onClick = { Bridge.sendTest(ctx) },
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text("Send test notification") }
            }

            // ---- Pairing ----
            Section("Pairing") {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Shared passphrase") },
                    supportingText = { Text("Must be identical on every device") },
                    singleLine = true,
                    visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions.Default,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = draft.trim() != saved,
                        onClick = {
                            val d = draft.trim()
                            if (d.length < 6) {
                                error = "Passphrase must be at least 6 characters."
                            } else {
                                prefs.secret = d; saved = d; draft = d; error = null
                                restart()
                            }
                        },
                    ) { Text("Apply") }
                    OutlinedButton(onClick = { draft = generatePass(); reveal = true }) { Text("Generate") }
                    TextButton(onClick = { reveal = !reveal }) { Text(if (reveal) "Hide" else "Show") }
                }
            }

            // ---- What to share ----
            Section("This device") {
                ToggleRow("Share my notifications", "Send notifications from this device to paired devices", send) {
                    send = it; prefs.send = it
                }
                ToggleRow("Show notifications from others", "Display notifications that arrive from paired devices", receive) {
                    receive = it; prefs.receive = it
                }
                ToggleRow("Sync dismissals", "Dismissing a notification here dismisses it on the other device too", sync) {
                    sync = it; prefs.syncDismiss = it
                }
                ToggleRow("Include notification text", "Off shares only the app name, never the content", showText) {
                    showText = it; prefs.showText = it
                }
            }

            // ---- Apps ----
            Section("Apps") {
                val n = prefs.chosen.size
                Text(
                    when {
                        prefs.onlyChosen -> "Sharing only $n chosen app(s)"
                        n == 0 -> "Sharing notifications from all apps"
                        else -> "Sharing all apps except $n"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = onApps, modifier = Modifier.padding(top = 8.dp)) { Text("Choose apps") }
            }

            // ---- Connections ----
            Section("Connections") {
                ToggleRow("Wi-Fi / LAN", "Fastest. Devices must be on the same network", lan) {
                    lan = it; prefs.useLan = it; restart()
                }
                ToggleRow("Bluetooth fallback", "Used when no device is reachable over LAN. Pair devices in system settings first", bt) {
                    bt = it; prefs.useBluetooth = it; restart()
                }
                ToggleRow("Start on boot", "Resume automatically after the device restarts", boot) {
                    boot = it; prefs.startOnBoot = it
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = manual,
                        onValueChange = { manual = it; prefs.manualPeers = it },
                        label = { Text("Extra device address (optional)") },
                        supportingText = { Text("e.g. 192.168.1.20. Use if automatic discovery is blocked") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { restart() }) { Text("Apply") }
                }
            }

            // ---- Permissions ----
            Section("Setup checklist") {
                CheckRow("Notification access", listenerOk, "Grant") {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                CheckRow("Show notifications", postOk, "Allow") {
                    if (Build.VERSION.SDK_INT >= 33) askPerms.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
                CheckRow("Bluetooth access", btOk, "Allow") {
                    if (Build.VERSION.SDK_INT >= 31) askPerms.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                }
            }

        }
    }

    private fun localIps(): String = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }
            .map { it.address }
            .filterIsInstance<Inet4Address>()
            .joinToString(", ") { it.hostAddress ?: "" }
    } catch (e: Exception) { "" }

    private fun loadApps(): List<AppInfo> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(i, 0)
            .map { AppInfo(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
            .filter { it.pkg != packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    @Composable
    private fun AppsScreen(prefs: Prefs, onBack: () -> Unit) {
        var only by remember { mutableStateOf(prefs.onlyChosen) }
        var chosen by remember { mutableStateOf(prefs.chosen) }
        var query by remember { mutableStateOf("") }
        val apps by produceState<List<AppInfo>?>(null) {
            value = withContext(Dispatchers.IO) { loadApps() }
        }
        val shown = apps?.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }

        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Choose apps", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack) { Text("Back") }
            }
            Section("Mode") {
                ToggleRow(
                    "Only share the apps I tick",
                    if (only) "On: tick the apps to share" else "Off: all apps are shared, tick the ones to leave out",
                    only,
                ) { only = it; prefs.onlyChosen = it }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search apps") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                if (only) "Apps to share" else "Apps to leave out",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (shown == null) {
                Text("Loading apps...")
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(shown, key = { it.pkg }) { app ->
                        ToggleRow(app.label, app.pkg, app.pkg in chosen) { on ->
                            chosen = if (on) chosen + app.pkg else chosen - app.pkg
                            prefs.chosen = chosen
                        }
                    }
                }
            }
        }
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (e: Exception) { "?" }

    @Suppress("DEPRECATION")
    private fun signingFingerprint(): String = try {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners
        } else {
            packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures
        }
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(sigs!![0].toByteArray())
        d.joinToString(":") { "%02X".format(it) }
    } catch (e: Exception) { "unavailable" }

    @Composable
    private fun AboutScreen(onBack: () -> Unit) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("About", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack) { Text("Back") }
            }
            Section("Notibridge") {
                Text("Version ${versionName()}")
                Spacer(Modifier.height(4.dp))
                Text(
                    "Mirrors notifications between your own phones and Android TV, over your local network " +
                        "with Bluetooth as a fallback.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Section("Privacy") {
                Text(
                    "No servers, no accounts, no analytics, no internet traffic. Notifications travel directly " +
                        "between devices that share your passphrase, encrypted with AES-256-GCM. " +
                        "Nothing is stored beyond your settings.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Section("License") {
                Text(
                    "Free software under the GNU General Public License v3.0 or later. " +
                        "Copyright (C) 2026 RiftOpt.\n\nThis program comes with ABSOLUTELY NO WARRANTY. " +
                        "You may redistribute and modify it under the terms of the GPL; see the LICENSE file in the source.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Section("Signing key (SHA-256)") {
                SelectionContainer {
                    Text(signingFingerprint(), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Every build is signed with the same key, so updates install over older versions. " +
                        "Compare this value with the one in the README to verify your copy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Section("Open-source components") {
                Text(
                    "AndroidX, Jetpack Compose, Material 3, Kotlin and kotlinx.coroutines, " +
                        "all licensed under the Apache License 2.0.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }

    @Composable
    private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }

    @Composable
    private fun ToggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }

    @Composable
    private fun CheckRow(label: String, ok: Boolean, action: String, onAction: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (ok) "✓" else "•",
                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.width(24.dp),
            )
            Text(label, Modifier.weight(1f))
            if (!ok) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

data class AppInfo(val pkg: String, val label: String)

package app.notibridge

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey

/**
 * Discovery: every few seconds each device broadcasts a tiny encrypted "I'm here" packet (UDP).
 * Only devices with the same passphrase can read it. Messages then go over TCP.
 * Addresses typed in by hand are always tried too.
 */
class LanTransport(
    ctx: Context,
    private val key: SecretKey,
    private val me: String,
    private val manual: List<String>,
) : Transport {
    override val name = "LAN"
    override var lastError: String? = null

    companion object {
        const val TCP_PORT = 45455
        const val UDP_PORT = 45454
    }

    private class Peer(val addr: InetSocketAddress, var seen: Long, val sticky: Boolean)

    private val appCtx = ctx.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val peers = ConcurrentHashMap<String, Peer>()
    private var server: ServerSocket? = null
    private var udp: DatagramSocket? = null
    private var lock: WifiManager.MulticastLock? = null
    private var tcpPort = TCP_PORT

    private fun publish() {
        val now = System.currentTimeMillis()
        peers.entries.removeIf { !it.value.sticky && now - it.value.seen > 20_000 }
        Bridge.lanPeers.value = peers.size
    }

    override fun start(onFrame: (ByteArray) -> Unit) {
        try {
            val wifi = appCtx.getSystemService(Context.WIFI_SERVICE) as WifiManager
            lock = wifi.createMulticastLock("notibridge").apply { setReferenceCounted(false); acquire() }
        } catch (_: Exception) {}

        // ---- manual addresses ----
        for (entry in manual) {
            try {
                val host = entry.substringBefore(':')
                val port = entry.substringAfter(':', "").toIntOrNull() ?: TCP_PORT
                peers["manual:$entry"] = Peer(InetSocketAddress(host, port), 0L, true)
            } catch (_: Exception) {}
        }

        // ---- TCP receiver ----
        val ss = try { ServerSocket(TCP_PORT) } catch (e: Exception) { ServerSocket(0) }
        server = ss
        tcpPort = ss.localPort
        scope.launch {
            while (isActive) {
                val s = try { ss.accept() } catch (e: Exception) { break }
                launch {
                    try {
                        val ins = s.getInputStream()
                        while (true) {
                            val f = ins.readFrame() ?: break
                            onFrame(f)
                        }
                    } catch (_: Exception) {
                    } finally {
                        s.close()
                    }
                }
            }
        }

        // ---- UDP: listen for other devices ----
        try {
            val us = DatagramSocket(null)
            us.reuseAddress = true
            us.broadcast = true
            us.bind(InetSocketAddress(UDP_PORT))
            udp = us
            scope.launch {
                val buf = ByteArray(512)
                while (isActive) {
                    val pk = DatagramPacket(buf, buf.size)
                    try { us.receive(pk) } catch (e: Exception) { break }
                    val plain = Crypto.open(key, pk.data.copyOfRange(pk.offset, pk.offset + pk.length)) ?: continue
                    val parts = String(plain).split("|")
                    if (parts.size != 2 || parts[0] == me) continue
                    val port = parts[1].toIntOrNull() ?: continue
                    val ip = pk.address
                    peers["${ip.hostAddress}:$port"] =
                        Peer(InetSocketAddress(ip, port), System.currentTimeMillis(), false)
                    publish()
                }
            }
        } catch (e: Exception) {
            lastError = "cannot listen for devices: ${e.message}"
        }

        // ---- UDP: announce ourselves ----
        scope.launch {
            val ds = try { DatagramSocket().apply { broadcast = true } } catch (e: Exception) { return@launch }
            while (isActive) {
                val payload = Crypto.seal(key, "$me|$tcpPort".toByteArray())
                for (a in broadcastAddresses()) {
                    try { ds.send(DatagramPacket(payload, payload.size, a, UDP_PORT)) } catch (_: Exception) {}
                }
                publish()
                delay(3000)
            }
        }
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val out = mutableSetOf<InetAddress>()
        try { out.add(InetAddress.getByName("255.255.255.255")) } catch (_: Exception) {}
        try {
            for (ni in NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) ia.broadcast?.let { out.add(it) }
            }
        } catch (_: Exception) {}
        return out.toList()
    }

    override suspend fun send(frame: ByteArray): Int = withContext(Dispatchers.IO) {
        publish()
        var ok = 0
        val errors = mutableListOf<String>()
        for ((_, p) in peers) {
            try {
                Socket().use { s ->
                    s.connect(p.addr, 3000)
                    s.getOutputStream().writeFrame(frame)
                    ok++
                }
            } catch (e: Exception) {
                errors += "${p.addr.address?.hostAddress ?: p.addr.hostString}: ${e.message}"
            }
        }
        lastError = when {
            peers.isEmpty() -> "no device found yet (same Wi-Fi? same passphrase?)"
            errors.isNotEmpty() && ok == 0 -> errors.joinToString(", ")
            else -> null
        }
        ok
    }

    override fun stop() {
        try { udp?.close() } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        try { lock?.release() } catch (_: Exception) {}
        scope.cancel()
        Bridge.lanPeers.value = 0
    }
}

package app.notibridge

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Peers find each other via mDNS (NSD) and exchange framed, encrypted messages over TCP. */
class LanTransport(ctx: Context) : Transport {
    override val name = "LAN"

    private val nsd = ctx.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val peers = ConcurrentHashMap<String, InetSocketAddress>()
    private val svcType = "_notibridge._tcp."
    private val myName = "notibridge-" + UUID.randomUUID().toString().take(8)

    private var server: ServerSocket? = null
    private var regL: NsdManager.RegistrationListener? = null
    private var discL: NsdManager.DiscoveryListener? = null

    override fun start(onFrame: (ByteArray) -> Unit) {
        val ss = ServerSocket(0)
        server = ss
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

        val info = NsdServiceInfo().apply {
            serviceName = myName; serviceType = svcType; port = ss.localPort
        }
        regL = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) {}
        }
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, regL)

        discL = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) {}
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onServiceFound(i: NsdServiceInfo) {
                if (i.serviceName != myName) resolve(i)
            }
            override fun onServiceLost(i: NsdServiceInfo) {
                peers.remove(i.serviceName)
                Bridge.lanPeers.value = peers.size
            }
        }
        nsd.discoverServices(svcType, NsdManager.PROTOCOL_DNS_SD, discL)
    }

    @Suppress("DEPRECATION")
    private fun resolve(i: NsdServiceInfo) {
        nsd.resolveService(i, object : NsdManager.ResolveListener {
            override fun onResolveFailed(s: NsdServiceInfo, e: Int) {
                // Older Android allows one resolve at a time; retry when busy.
                if (e == NsdManager.FAILURE_ALREADY_ACTIVE) scope.launch { delay(500); resolve(i) }
            }
            override fun onServiceResolved(s: NsdServiceInfo) {
                peers[s.serviceName] = InetSocketAddress(s.host, s.port)
                Bridge.lanPeers.value = peers.size
            }
        })
    }

    override suspend fun send(frame: ByteArray): Boolean = withContext(Dispatchers.IO) {
        var ok = false
        for ((n, a) in peers) {
            try {
                Socket().use { s ->
                    s.connect(a, 3000)
                    s.getOutputStream().writeFrame(frame)
                    ok = true
                }
            } catch (e: Exception) {
                peers.remove(n)
                Bridge.lanPeers.value = peers.size
            }
        }
        ok
    }

    override fun stop() {
        try { regL?.let { nsd.unregisterService(it) } } catch (_: Exception) {}
        try { discL?.let { nsd.stopServiceDiscovery(it) } } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        scope.cancel()
        Bridge.lanPeers.value = 0
    }
}

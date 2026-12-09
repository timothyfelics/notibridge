package app.notibridge

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Fallback path: RFCOMM between already-paired (bonded) Bluetooth devices. */
@SuppressLint("MissingPermission")
class BluetoothTransport(ctx: Context) : Transport {
    override val name = "Bluetooth"

    private val adapter =
        (ctx.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private val uuid = UUID.fromString("7c1e5d2a-3b8f-4a6e-9d10-5e4b0a9c2f11")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: BluetoothServerSocket? = null

    override fun start(onFrame: (ByteArray) -> Unit) {
        val a = adapter ?: return
        if (!a.isEnabled) return
        server = try { a.listenUsingRfcommWithServiceRecord("Notibridge", uuid) } catch (e: Exception) { return }
        scope.launch {
            while (isActive) {
                val s = (try { server?.accept() } catch (e: Exception) { null }) ?: break
                launch {
                    try {
                        val ins = s.inputStream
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
    }

    override suspend fun send(frame: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val a = adapter
        if (a == null || !a.isEnabled) return@withContext false
        var ok = false
        val devices = try { a.bondedDevices.orEmpty() } catch (e: Exception) { emptySet() }
        for (d in devices) {
            try {
                d.createRfcommSocketToServiceRecord(uuid).use { s ->
                    s.connect()
                    s.outputStream.writeFrame(frame)
                    ok = true
                }
            } catch (e: Exception) {
                // device not running Notibridge or out of range
            }
        }
        ok
    }

    override fun stop() {
        try { server?.close() } catch (_: Exception) {}
        scope.cancel()
    }
}

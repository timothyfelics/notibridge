package app.notibridge

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import javax.crypto.SecretKey

interface Transport {
    val name: String
    fun start(onFrame: (ByteArray) -> Unit)
    /** Why the last send failed, for display. */
    val lastError: String? get() = null
    /** @return how many peers the frame reached. */
    suspend fun send(frame: ByteArray): Int
    fun stop()
}

fun OutputStream.writeFrame(b: ByteArray) {
    val d = java.io.DataOutputStream(this)
    d.writeInt(b.size); d.write(b); d.flush()
}

fun InputStream.readFrame(): ByteArray? {
    val d = DataInputStream(this)
    val n = try { d.readInt() } catch (e: EOFException) { return null }
    if (n <= 0 || n > 65_536) return null
    val b = ByteArray(n)
    d.readFully(b)
    return b
}

/** Tries each transport in order (LAN first); the first one that reaches a peer wins. */
class Router(
    private val transports: List<Transport>,
    private val key: SecretKey,
    private val me: String,
    private val onMsg: (Msg) -> Unit,
) {
    fun start() {
        for (t in transports) {
            t.start { frame ->
                val plain = Crypto.open(key, frame)
                val msg = plain?.let { p -> try { Msg.parse(p) } catch (e: Exception) { null } }
                if (msg != null && msg.from != me) onMsg(msg)
            }
        }
    }

    suspend fun send(msg: Msg): SendResult {
        val frame = Crypto.seal(key, msg.toBytes())
        val notes = mutableListOf<String>()
        for (t in transports) {
            val n = t.send(frame)
            if (n > 0) return SendResult(t.name, n, "")
            notes += "${t.name}: ${t.lastError ?: "no device found"}"
        }
        return SendResult(null, 0, notes.joinToString("; "))
    }

    fun stop() = transports.forEach { it.stop() }
}

data class SendResult(val via: String?, val count: Int, val detail: String)

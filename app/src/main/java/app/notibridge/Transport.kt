package app.notibridge

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import javax.crypto.SecretKey

interface Transport {
    val name: String
    fun start(onFrame: (ByteArray) -> Unit)
    /** @return true if the frame reached at least one peer. */
    suspend fun send(frame: ByteArray): Boolean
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

    suspend fun send(msg: Msg): String? {
        val frame = Crypto.seal(key, msg.toBytes())
        for (t in transports) if (t.send(frame)) return t.name
        return null
    }

    fun stop() = transports.forEach { it.stop() }
}

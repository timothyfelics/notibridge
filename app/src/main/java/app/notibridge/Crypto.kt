package app.notibridge

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM with a key derived from the shared pairing passphrase. Frame = 12-byte IV + ciphertext/tag. */
object Crypto {
    private val rnd = SecureRandom()

    fun deriveKey(secret: String): SecretKey {
        val spec = PBEKeySpec(secret.toCharArray(), "notibridge-v1".toByteArray(), 150_000, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    fun seal(key: SecretKey, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        return iv + c.doFinal(plain)
    }

    /** Returns null if the frame is malformed or the key is wrong (so unpaired senders are silently dropped). */
    fun open(key: SecretKey, data: ByteArray): ByteArray? = try {
        if (data.size < 13) null else {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data.copyOfRange(0, 12)))
            c.doFinal(data, 12, data.size - 12)
        }
    } catch (e: Exception) {
        null
    }
}

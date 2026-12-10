package app.dipash.pipstudio.edit

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The owner's API keys (Pexels, Pixabay, Unsplash), encrypted with a key that lives in the phone's Android Keystore
 * and can't leave it. Never logged, never sent anywhere except to the service the key belongs to.
 */
class Secrets(context: Context) {
    private val file = File(context.filesDir, "keys.bin")
    private val alias = "pipstudio-keys"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }

    private fun readAll(): MutableMap<String, String> = runCatching {
        if (!file.exists()) return mutableMapOf()
        val raw = file.readBytes()
        val iv = raw.copyOfRange(0, 12)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        String(c.doFinal(raw.copyOfRange(12, raw.size))).lines().filter { '=' in it }.associate {
            it.substringBefore('=') to String(Base64.decode(it.substringAfter('='), Base64.NO_WRAP))
        }.toMutableMap()
    }.getOrDefault(mutableMapOf())

    private fun writeAll(map: Map<String, String>) {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val body = map.entries.joinToString("\n") { "${it.key}=" + Base64.encodeToString(it.value.toByteArray(), Base64.NO_WRAP) }
        val enc = c.doFinal(body.toByteArray())
        file.writeBytes(c.iv + enc)
    }

    @Synchronized fun get(name: String): String? = readAll()[name]?.takeIf { it.isNotBlank() }
    @Synchronized fun set(name: String, value: String?) {
        val m = readAll()
        if (value.isNullOrBlank()) m.remove(name) else m[name] = value.trim()
        writeAll(m)
    }
    fun has(name: String) = get(name) != null

    companion object {
        const val PEXELS = "pexels"
        const val PIXABAY = "pixabay"
        const val UNSPLASH = "unsplash"
    }
}

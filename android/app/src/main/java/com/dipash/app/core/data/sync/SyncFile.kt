package com.dipash.app.core.data.sync

import com.dipash.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Continuity sync through one encrypted file in the user's own cloud: a WebDAV or Nextcloud folder, or their Dropbox.
 * It holds the library and watch history and, if the user turns on "Include keys", the key vault (service keys and
 * logins, add-ons and settings; see [Vault]). Encrypted with a passphrase the user picks (PBKDF2-SHA256, 210,000
 * rounds, AES-256-GCM); the cloud only ever sees ciphertext. Each sync reads the file, merges, and writes it back; if
 * another device wrote in between (ETag / revision changed), it starts over once.
 */
class SyncFile(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
    private val backup: () -> Backup,
) {
    val dropbox = Dropbox(http, secrets)
    private val vault = Vault(secrets, backup)

    /** [folder] is null for Dropbox. */
    data class Config(val folder: String?, val user: String, val password: String, val passphrase: String, val keys: Boolean) {
        val where: String get() = folder?.plus(FILE_NAME) ?: "Dropbox › Apps › your app › $FILE_NAME"
    }

    private val _note = MutableStateFlow<String?>(null)
    val note: StateFlow<String?> = _note
    /** True once keys arrived from the vault that this running app hasn't picked up yet. */
    private val _restart = MutableStateFlow(false)
    val restartNeeded: StateFlow<Boolean> = _restart
    private val lock = Mutex()
    @Volatile private var lastSync = 0L

    val config: Config? get() {
        val phrase = secrets.get(K_PHRASE) ?: return null
        val keys = secrets.get(K_KEYS) == "1"
        if (secrets.get(K_KIND) == KIND_DROPBOX) return if (dropbox.connected) Config(null, "", "", phrase, keys) else null
        val folder = secrets.get(K_URL) ?: return null
        return Config(folder, secrets.get(K_USER).orEmpty(), secrets.get(K_PASS).orEmpty(), phrase, keys)
    }

    /** Saves the folder and passphrase, then syncs once to check them. */
    suspend fun setUp(folder: String, user: String, password: String, passphrase: String, keys: Boolean = false): String {
        val url = folder.trim().let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }.trimEnd('/') + "/"
        return trySetUp(passphrase, keys) {
            secrets.put(K_KIND, KIND_WEBDAV); secrets.put(K_URL, url); secrets.put(K_USER, user.trim()); secrets.put(K_PASS, password)
        }
    }

    /** After [Dropbox.finish]: uses Dropbox for the file, then syncs once to check the passphrase. */
    suspend fun setUpDropbox(passphrase: String, keys: Boolean): String = trySetUp(passphrase, keys) { secrets.put(K_KIND, KIND_DROPBOX) }

    private suspend fun trySetUp(passphrase: String, keys: Boolean, store: () -> Unit): String {
        if (passphrase.length < MIN_PASSPHRASE) throw IOException("Use a passphrase of at least $MIN_PASSPHRASE characters")
        val names = listOf(K_KIND, K_URL, K_USER, K_PASS, K_PHRASE, K_KEYS)
        val old = names.associateWith { secrets.get(it) }
        store(); secrets.put(K_PHRASE, passphrase); if (keys) secrets.put(K_KEYS, "1") else secrets.remove(K_KEYS)
        return try { sync() } catch (e: Exception) {
            // Keep the previous working set-up rather than a broken one.
            old.forEach { (k, v) -> if (v != null) secrets.put(k, v) else secrets.remove(k) }
            throw e
        }
    }

    /** Turns "Include keys" on or off, then syncs. */
    suspend fun setKeys(on: Boolean): String {
        if (on) secrets.put(K_KEYS, "1") else secrets.remove(K_KEYS)
        return sync()
    }

    fun clear() {
        listOf(K_KIND, K_URL, K_USER, K_PASS, K_PHRASE, K_KEYS).forEach(secrets::remove)
        dropbox.signOut(); vault.reset(); _note.value = null
    }

    /** When the app opens, at most every 15 minutes. */
    suspend fun syncIfDue() {
        if (config == null || System.currentTimeMillis() - lastSync < EVERY_MS) return
        runCatching { sync() }.onFailure { _note.value = "Sync file: ${it.message}" }
    }

    suspend fun sync(): String = lock.withLock {
        val c = config ?: throw IOException("Set up the sync file first")
        withContext(Dispatchers.IO) {
            var result: String? = null
            for (attempt in 0..1) {
                val (remote, etag) = read(c)
                val remoteObj = remote?.let { decrypt(it, c.passphrase) }?.let { text ->
                    runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw IOException("That isn't a Dipash sync file")
                }
                val merged = remoteObj?.let { backup().restore(it.toString()) }
                val remoteVault = remoteObj?.get("vault") as? JsonObject
                // Devices that don't include keys pass the file's vault through untouched.
                val step = if (c.keys) vault.step(remoteVault) else null
                val outVault = step?.out ?: remoteVault
                val body = json.parseToJsonElement(backup().exportSync()).jsonObject.let { if (outVault != null) JsonObject(it + ("vault" to outVault)) else it }
                if (write(c, encrypt(body.toString().toByteArray(), c.passphrase), etag)) {
                    lastSync = System.currentTimeMillis()
                    if (step?.keysChanged == true) _restart.value = true
                    result = buildString {
                        append(if (merged == null) "Sync file created" else "Synced: ${merged.library} titles, ${merged.history} history entries")
                        if (step?.applied == true) append(if (step.keysChanged) ". New keys arrived; restart Dipash to use them." else ". Add-ons and settings updated.")
                        else if (c.keys) append(", keys included")
                    }
                    break
                }
            }
            (result ?: throw IOException("Another device kept changing the file; try again")).also { _note.value = it }
        }
    }

    private fun read(c: Config): Pair<ByteArray?, String?> = if (c.folder == null) dropbox.read() else davRead(c)
    private fun write(c: Config, bytes: ByteArray, tag: String?): Boolean = if (c.folder == null) dropbox.write(bytes, tag) else davWrite(c, bytes, tag)

    private fun request(c: Config) = Request.Builder().url(c.folder!! + FILE_NAME).apply {
        if (c.user.isNotEmpty()) header("Authorization", Credentials.basic(c.user, c.password))
    }

    private fun davRead(c: Config): Pair<ByteArray?, String?> = http.newCall(request(c).get().build()).execute().use { r ->
        when {
            r.code == 404 -> null to null
            r.code == 401 || r.code == 403 -> throw IOException("Wrong user name or password for the folder")
            !r.isSuccessful -> throw IOException("The folder answered ${r.code}")
            else -> r.body!!.bytes() to r.header("ETag")
        }
    }

    /** False if the file changed since it was read. */
    private fun davWrite(c: Config, bytes: ByteArray, etag: String?): Boolean {
        val req = request(c).put(bytes.toRequestBody("application/octet-stream".toMediaType())).apply {
            if (etag != null) header("If-Match", etag) else header("If-None-Match", "*")
        }.build()
        return http.newCall(req).execute().use { r ->
            when {
                r.code == 412 -> false
                r.code == 401 || r.code == 403 -> throw IOException("Wrong user name or password for the folder")
                r.code == 404 || r.code == 409 -> throw IOException("That folder doesn't exist")
                !r.isSuccessful -> throw IOException("The folder answered ${r.code}")
                else -> true
            }
        }
    }

    companion object {
        const val FILE_NAME = "dipash-sync.bin"
        const val MIN_PASSPHRASE = 8
        const val EVERY_MS = 15 * 60_000L
        private const val K_URL = "syncfile_url"
        private const val K_USER = "syncfile_user"
        private const val K_PASS = "syncfile_pass"
        private const val K_PHRASE = "syncfile_phrase"
        private const val K_KIND = "syncfile_kind"
        private const val K_KEYS = "syncfile_keys"
        private const val KIND_WEBDAV = "webdav"
        private const val KIND_DROPBOX = "dropbox"
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private val MAGIC = "DIPASH-SYNC-1".toByteArray()
        const val ROUNDS = 210_000
        private val rng = SecureRandom()
        private val keyCache = HashMap<String, SecretKeySpec>()

        private fun key(passphrase: String, salt: ByteArray): SecretKeySpec = synchronized(keyCache) {
            val k = passphrase + "\u0000" + salt.joinToString("") { "%02x".format(it) }
            keyCache.getOrPut(k) {
                val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                SecretKeySpec(f.generateSecret(PBEKeySpec(passphrase.toCharArray(), salt, ROUNDS, 256)).encoded, "AES")
            }
        }

        /** MAGIC · salt(16) · iv(12) · AES-GCM(data), the header authenticated too. */
        fun encrypt(data: ByteArray, passphrase: String): ByteArray {
            val salt = ByteArray(16).also(rng::nextBytes)
            val iv = ByteArray(12).also(rng::nextBytes)
            val header = MAGIC + salt + iv
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv)); updateAAD(header) }
            return header + c.doFinal(data)
        }

        fun decrypt(file: ByteArray, passphrase: String): String {
            if (file.size < MAGIC.size + 28 + 16 || !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw IOException("That isn't a Dipash sync file")
            val b = ByteBuffer.wrap(file)
            val salt = file.copyOfRange(MAGIC.size, MAGIC.size + 16)
            val iv = file.copyOfRange(MAGIC.size + 16, MAGIC.size + 28)
            b.position(MAGIC.size + 28)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv)); updateAAD(file.copyOfRange(0, MAGIC.size + 28))
            }
            return try { String(c.doFinal(file, MAGIC.size + 28, file.size - MAGIC.size - 28)) } catch (e: Exception) {
                throw IOException("Wrong passphrase, or the file was changed")
            }
        }
    }
}

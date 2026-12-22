package com.dipash.app.core.data.sync

import com.dipash.app.core.security.SecretStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.security.MessageDigest

/**
 * Which stored secrets move between the user's own devices. Anything not listed (this device's id, the keys that
 * pair it with other devices) never leaves the device.
 */
object PortableSecrets {
    /** Service keys and logins: what the key vault carries and a setup transfer sends. */
    val vault: List<String> = listOf(
        "tb_key", "ad_key", "pm_key",
        "rd_access", "rd_refresh", "rd_client_id", "rd_client_secret", "rd_expires",
        "tmdb_key", "mdblist_key", "os_key",
        "trakt_client_id", "trakt_client_secret", "trakt_access", "trakt_refresh", "trakt_expires", "trakt_user",
        "plex_token", "plex_name", "plex_servers", "plex_client",
        "dav_base", "dav_user", "dav_pass", "dav_locations",
        "smb_host", "smb_share", "smb_user", "smb_pass", "smb_domain", "smb_locations",
        "m3u_playlists",
    ) + listOf("jf", "emby").flatMap { p -> listOf("server", "token", "user", "username", "device").map { "${p}_$it" } }

    /** How a device reaches the sync file itself: sent by a setup transfer, never written into the file. */
    val setupOnly: List<String> = listOf(
        "syncfile_url", "syncfile_user", "syncfile_pass", "syncfile_phrase", "syncfile_kind", "syncfile_keys",
        "dropbox_app_key", "dropbox_refresh",
    )

    fun read(secrets: SecretStore, names: List<String>): Map<String, String> =
        names.sorted().mapNotNull { n -> secrets.get(n)?.let { n to it } }.toMap()
}

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

/**
 * Everything one device needs to be set up like another: library, history, settings, add-ons, playlists and keys.
 * Only ever sent over an encrypted Dipash Connect link to a device the user paired with a code, and only accepted
 * while that device's "Set up from another device" screen is open.
 */
class SetupBundle(private val secrets: SecretStore, private val backup: () -> Backup) {
    companion object { const val SETUP_PICTURES = 4L * 1024 * 1024 }
    suspend fun export(): String {
        // Moments come along with their pictures while they fit easily in one Connect message (8 MB, base64 adds a third).
        val base = json.parseToJsonElement(backup().export(includeAddresses = true, includeSettings = true, pictureBudget = SETUP_PICTURES)).jsonObject
        return JsonObject(base + ("secrets" to secretsObject(PortableSecrets.read(secrets, PortableSecrets.vault + PortableSecrets.setupOnly)))).toString()
    }

    /** Applies [text]; returns a summary. The app must restart afterwards so every service picks up its keys. */
    suspend fun apply(text: String): String {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw IOException("Unreadable setup")
        val keys = (root["secrets"] as? JsonObject).orEmpty()
        val allowed = (PortableSecrets.vault + PortableSecrets.setupOnly).toSet()
        var n = 0
        keys.forEach { (k, v) -> val s = (v as? JsonPrimitive)?.contentOrNull; if (k in allowed && s != null) { secrets.put(k, s); n++ } }
        // Playlists come with the keys (m3u_playlists), so the address list isn't added twice.
        val rest = JsonObject(root - "secrets" - "playlists")
        val r = backup().restore(rest.toString())
        return r.summary().removeSuffix(".") + ", $n keys and logins."
    }
}

internal fun secretsObject(map: Map<String, String>) = buildJsonObject { map.toSortedMap().forEach { (k, v) -> put(k, v) } }

/**
 * The key vault: keys, add-ons and settings inside the sync file, so a new device that opens the file has them all.
 * Whole-set, newest wins: a device that changed something since its last sync stamps the set with the time; a
 * newer set in the file replaces this device's set (so a removed key is removed everywhere).
 */
class Vault(private val secrets: SecretStore, private val backup: () -> Backup, private val clock: () -> Long = System::currentTimeMillis) {
    data class Step(val out: JsonObject, val keysChanged: Boolean, val applied: Boolean)

    /** This device's set: {secrets, addons, settings}. */
    suspend fun current(): JsonObject {
        val full = json.parseToJsonElement(backup().export(includeAddresses = true, includeSettings = true, includeMoments = false)).jsonObject
        return buildJsonObject {
            put("secrets", secretsObject(PortableSecrets.read(secrets, PortableSecrets.vault)))
            put("addons", full["addons"] ?: JsonArray(emptyList()))
            full["settings"]?.let { put("settings", it) }
        }
    }

    /** One sync step against [remote] (the file's "vault", or null). Returns what to write back. */
    suspend fun step(remote: JsonObject?): Step {
        val local = current()
        val h = hash(local)
        val lastHash = secrets.get(K_HASH)
        var at = secrets.get(K_AT)?.toLongOrNull() ?: 0L
        val remoteAt = (remote?.get("at") as? JsonPrimitive)?.longOrNull ?: 0L
        val remoteBody = remote?.let { JsonObject(it - "at") }

        if (lastHash == null) {
            // First sync on this device: keep what's here, add what the file has (the file wins where both have one).
            if (remoteBody == null) { at = clock(); save(h, at); return Step(stamp(local, at), false, false) }
            apply(remoteBody, replace = false)
            val after = current()
            val ha = hash(after)
            at = if (ha == hash(remoteBody)) remoteAt else clock()
            save(ha, at)
            return Step(stamp(after, at), after["secrets"] != local["secrets"], true)
        }
        if (h != lastHash) { at = clock(); save(h, at) }
        if (remoteBody != null && remoteAt > at) {
            apply(remoteBody, replace = true)
            val after = current()
            save(hash(after), remoteAt)
            return Step(stamp(after, remoteAt), after["secrets"] != local["secrets"], true)
        }
        return Step(stamp(local, at), false, false)
    }

    /** Forgets the sync state, e.g. when the sync file is turned off. */
    fun reset() { secrets.remove(K_HASH); secrets.remove(K_AT) }

    private suspend fun apply(body: JsonObject, replace: Boolean) {
        val incoming = (body["secrets"] as? JsonObject).orEmpty()
        PortableSecrets.vault.forEach { name ->
            val v = (incoming[name] as? JsonPrimitive)?.contentOrNull
            when {
                v != null -> if (secrets.get(name) != v) secrets.put(name, v)
                replace && secrets.get(name) != null -> secrets.remove(name)
            }
        }
        (body["addons"] as? JsonArray)?.let { list ->
            val wanted = list.mapNotNull { e -> (e as? JsonObject)?.let { o -> o.str("url")?.let { it to ((o["enabled"] as? JsonPrimitive)?.contentOrNull != "false") } } }
            backup().setAddons(wanted, removeOthers = replace)
        }
        (body["settings"] as? JsonObject)?.let { s ->
            backup().restore(buildJsonObject { put("app", "Dipash"); put("format", Backup.FORMAT); put("settings", s) }.toString())
        }
    }

    private fun stamp(o: JsonObject, at: Long) = JsonObject(o + ("at" to JsonPrimitive(at)))
    private fun save(hash: String, at: Long) { secrets.put(K_HASH, hash); secrets.put(K_AT, at.toString()) }

    companion object {
        private const val K_HASH = "syncfile_vault_hash"
        private const val K_AT = "syncfile_vault_at"
        fun hash(o: JsonObject): String = MessageDigest.getInstance("SHA-256").digest(o.toString().toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

package com.dipash.app.core.data.sync

import android.util.Base64
import com.dipash.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The sync file in the user's own Dropbox, in an app folder that only their own Dropbox app can see.
 * The user registers that app (free) and enters its app key, like Trakt's client id, so Dipash ships no key.
 * Sign-in is OAuth with PKCE and no redirect: Dropbox shows a code, the user pastes it here. Only the refresh token
 * is kept (Keystore-encrypted); access tokens stay in memory.
 */
class Dropbox(private val http: OkHttpClient, private val secrets: SecretStore, private val clock: () -> Long = System::currentTimeMillis) {
    data class SignIn(val appKey: String, val verifier: String, val url: String)

    private val json = Json { ignoreUnknownKeys = true }
    @Volatile private var access: String? = null
    @Volatile private var accessUntil = 0L

    val appKey: String? get() = secrets.get(K_APP)
    val connected: Boolean get() = secrets.get(K_REFRESH) != null

    /** The page where the user allows access; it then shows a code to paste into [finish]. */
    fun start(appKey: String): SignIn {
        val key = appKey.trim()
        if (key.isEmpty() || key.any { it.isWhitespace() }) throw IOException("Enter your Dropbox app key")
        val verifier = ByteArray(48).also(SecureRandom()::nextBytes).let { Base64.encodeToString(it, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }
        val challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val url = "https://www.dropbox.com/oauth2/authorize".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", key).addQueryParameter("response_type", "code")
            .addQueryParameter("code_challenge", challenge).addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("token_access_type", "offline").build().toString()
        return SignIn(key, verifier, url)
    }

    suspend fun finish(s: SignIn, code: String) = withContext(Dispatchers.IO) {
        val body = FormBody.Builder().add("code", code.trim()).add("grant_type", "authorization_code")
            .add("code_verifier", s.verifier).add("client_id", s.appKey).build()
        val o = token(body)
        val refresh = o.str("refresh_token") ?: throw IOException("Dropbox didn't allow offline access")
        secrets.put(K_APP, s.appKey); secrets.put(K_REFRESH, refresh)
        remember(o)
    }

    fun signOut() { secrets.remove(K_REFRESH); access = null; accessUntil = 0 }

    private fun token(body: FormBody): JsonObject {
        val req = Request.Builder().url("https://api.dropboxapi.com/oauth2/token").post(body).build()
        return http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (r.code == 400 || r.code == 401) throw IOException(
                if ("invalid_grant" in text) "That code didn't work or has expired. Start again." else "Dropbox refused the app key"
            )
            if (!r.isSuccessful) throw IOException("Dropbox answered ${r.code}")
            json.parseToJsonElement(text).jsonObject
        }
    }

    private fun remember(o: JsonObject) {
        access = o.str("access_token") ?: throw IOException("Dropbox didn't give a token")
        accessUntil = clock() + ((o["expires_in"] as? JsonPrimitive)?.longOrNull ?: 3600L) * 1000L - 60_000L
    }

    /** A valid access token (blocking). */
    private fun bearer(): String {
        access?.takeIf { clock() < accessUntil }?.let { return it }
        val refresh = secrets.get(K_REFRESH) ?: throw IOException("Sign in to Dropbox first")
        val app = secrets.get(K_APP) ?: throw IOException("Sign in to Dropbox first")
        remember(token(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh).add("client_id", app).build()))
        return access!!
    }

    /** The file and its revision, or nulls if it doesn't exist yet (blocking). */
    fun read(): Pair<ByteArray?, String?> {
        val req = Request.Builder().url("https://content.dropboxapi.com/2/files/download")
            .header("Authorization", "Bearer ${bearer()}").header("Dropbox-API-Arg", """{"path":"$PATH"}""")
            .post(ByteArray(0).toRequestBody(null)).build()
        return http.newCall(req).execute().use { r ->
            when {
                r.code == 409 -> null to null
                r.code == 401 -> { access = null; throw IOException("Dropbox signed this device out. Sign in again.") }
                !r.isSuccessful -> throw IOException("Dropbox answered ${r.code}")
                else -> {
                    val rev = r.header("Dropbox-API-Result")?.let { runCatching { json.parseToJsonElement(it).jsonObject.str("rev") }.getOrNull() }
                    r.body!!.bytes() to rev
                }
            }
        }
    }

    /** False if someone else wrote the file since [rev] was read (blocking). */
    fun write(bytes: ByteArray, rev: String?): Boolean {
        val mode = if (rev != null) """{".tag":"update","update":"$rev"}""" else """"add""""
        val req = Request.Builder().url("https://content.dropboxapi.com/2/files/upload")
            .header("Authorization", "Bearer ${bearer()}")
            .header("Dropbox-API-Arg", """{"path":"$PATH","mode":$mode,"autorename":false,"mute":true}""")
            .post(bytes.toRequestBody("application/octet-stream".toMediaType())).build()
        return http.newCall(req).execute().use { r ->
            val text = if (r.isSuccessful) "" else r.body?.string().orEmpty()
            when {
                r.isSuccessful -> true
                r.code == 409 && "conflict" in text -> false
                r.code == 409 && "insufficient_space" in text -> throw IOException("Your Dropbox is full")
                r.code == 401 -> { access = null; throw IOException("Dropbox signed this device out. Sign in again.") }
                else -> throw IOException("Dropbox answered ${r.code}")
            }
        }
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

    companion object {
        const val PATH = "/dipash-sync.bin"
        private const val K_APP = "dropbox_app_key"
        private const val K_REFRESH = "dropbox_refresh"
    }
}

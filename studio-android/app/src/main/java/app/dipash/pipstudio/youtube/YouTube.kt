package app.dipash.pipstudio.youtube

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.min

/**
 * YouTube Data API v3 from the phone. Sign-in and the YouTube permission go through Google Play services, which
 * keeps the tokens; the app only asks for a short-lived access token when it needs one and never stores it.
 * Needs an OAuth client of type "Android" in the owner's Google Cloud project (package name + signing SHA-1).
 */
object YouTube {
    private val SCOPES = listOf(
        Scope("https://www.googleapis.com/auth/youtube.upload"),
        Scope("https://www.googleapis.com/auth/youtube.readonly"),
    )
    private val http = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    sealed interface Auth {
        data class Token(val accessToken: String) : Auth
        /** The owner must choose an account / allow access: launch this, then call [fromResult]. */
        data class NeedsUser(val intent: PendingIntent) : Auth
    }

    private fun request() = AuthorizationRequest.builder().setRequestedScopes(SCOPES).build()

    private fun toAuth(r: AuthorizationResult): Auth {
        if (r.hasResolution()) return Auth.NeedsUser(r.pendingIntent!!)
        return Auth.Token(r.accessToken ?: error("Google gave no access token."))
    }

    /** Ask for a token. Silent when the owner already allowed access. */
    suspend fun authorize(context: Context): Auth = suspendCancellableCoroutine { cont ->
        Identity.getAuthorizationClient(context).authorize(request())
            .addOnSuccessListener { cont.resume(toAuth(it)) }
            .addOnFailureListener { cont.resumeWithException(IllegalStateException(friendly(it))) }
    }

    fun fromResult(context: Context, data: Intent?): String {
        val r = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        return r.accessToken ?: error("Google gave no access token.")
    }

    private fun friendly(e: Exception): String {
        val m = e.message ?: ""
        return when {
            "10:" in m || "DEVELOPER_ERROR" in m ->
                "Google sign-in isn't set up for this app yet. Create an Android OAuth client in Google Cloud with this app's package name and signing SHA-1 (see Settings)."
            "7:" in m || "NETWORK" in m -> "No internet connection."
            else -> "Google sign-in failed: $m"
        }
    }

    /** The signed-in channel's title, or null. */
    suspend fun channelTitle(token: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true")
            .header("Authorization", "Bearer $token").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error(apiError(r.code, r.body?.string()))
            val items = json.parseToJsonElement(r.body!!.string()).jsonObject["items"]?.jsonArray
            items?.firstOrNull()?.jsonObject?.get("snippet")?.jsonObject?.get("title")?.jsonPrimitive?.content
        }
    }

    data class Meta(
        val title: String, val description: String, val tags: List<String>, val privacy: String,
        val publishAt: String?, val madeForKids: Boolean,
    )

    data class Result(val videoId: String, val privacy: String, val note: String?)

    /** Resumable upload in 8 MB chunks, then the thumbnail. */
    suspend fun upload(token: String, video: File, thumbnail: File?, meta: Meta, progress: (Float, String) -> Unit): Result =
        withContext(Dispatchers.IO) {
            val status = buildJsonObject {
                // a scheduled video must be private until YouTube publishes it
                put("privacyStatus", if (meta.publishAt != null) "private" else meta.privacy)
                meta.publishAt?.let { put("publishAt", it) }
                put("selfDeclaredMadeForKids", meta.madeForKids)
            }
            val body = buildJsonObject {
                put("snippet", buildJsonObject {
                    put("title", meta.title.take(100).ifBlank { "Untitled" })
                    put("description", meta.description.take(5000))
                    put("tags", JsonArray(meta.tags.map { JsonPrimitive(it) }))
                    put("categoryId", "1") // Film & Animation
                })
                put("status", status)
            }
            val total = video.length()
            val start = Request.Builder()
                .url("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
                .header("Authorization", "Bearer $token")
                .header("X-Upload-Content-Type", "video/mp4")
                .header("X-Upload-Content-Length", total.toString())
                .post(body.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            val location = http.newCall(start).execute().use { r ->
                if (!r.isSuccessful) error(apiError(r.code, r.body?.string()))
                r.header("Location") ?: error("YouTube didn't return an upload address.")
            }

            val chunk = 8L * 1024 * 1024
            var sent = 0L
            var responseJson: String? = null
            var retries = 0
            RandomAccessFile(video, "r").use { raf ->
                while (responseJson == null) {
                    val len = min(chunk, total - sent)
                    val from = sent
                    val part = object : RequestBody() {
                        override fun contentType() = "video/mp4".toMediaType()
                        override fun contentLength() = len
                        override fun writeTo(sink: BufferedSink) {
                            val buf = ByteArray(64 * 1024)
                            raf.seek(from)
                            var left = len
                            while (left > 0) {
                                val n = raf.read(buf, 0, min(buf.size.toLong(), left).toInt())
                                if (n < 0) break
                                sink.write(buf, 0, n)
                                left -= n
                            }
                        }
                    }
                    val put = Request.Builder().url(location)
                        .header("Authorization", "Bearer $token")
                        .header("Content-Range", if (total == 0L) "bytes */0" else "bytes $from-${from + len - 1}/$total")
                        .put(part).build()
                    try {
                        http.newCall(put).execute().use { r ->
                            when (r.code) {
                                200, 201 -> responseJson = r.body!!.string()
                                308 -> {
                                    // resume from what YouTube actually has
                                    sent = r.header("Range")?.substringAfter("-")?.toLongOrNull()?.plus(1) ?: (from + len)
                                    retries = 0
                                }
                                in 500..599 -> throw java.io.IOException("YouTube error ${r.code}")
                                else -> error(apiError(r.code, r.body?.string()))
                            }
                        }
                    } catch (e: java.io.IOException) {
                        if (++retries > 5) throw IllegalStateException("Upload interrupted: ${e.message}")
                        Thread.sleep(1000L shl retries)
                        // ask YouTube how much arrived
                        val probe = Request.Builder().url(location).header("Authorization", "Bearer $token")
                            .header("Content-Range", "bytes */$total").put(ByteArray(0).toRequestBody()).build()
                        runCatching {
                            http.newCall(probe).execute().use { r ->
                                if (r.code == 308) sent = r.header("Range")?.substringAfter("-")?.toLongOrNull()?.plus(1) ?: 0L
                                else if (r.code == 200 || r.code == 201) responseJson = r.body!!.string()
                            }
                        }
                    }
                    progress(0.02f + 0.9f * sent / total.coerceAtLeast(1), "Uploading… ${sent * 100 / total.coerceAtLeast(1)}%")
                }
            }
            val v = json.parseToJsonElement(responseJson!!).jsonObject
            val id = v["id"]?.jsonPrimitive?.content ?: error("YouTube didn't return a video id.")
            val privacy = v["status"]?.jsonObject?.get("privacyStatus")?.jsonPrimitive?.content ?: meta.privacy
            var note: String? = null
            if (meta.publishAt == null && privacy != meta.privacy) {
                note = "YouTube made this video $privacy. Videos uploaded through unaudited Google Cloud projects are always private; you can change it in YouTube Studio."
            }
            if (thumbnail != null && thumbnail.exists()) {
                progress(0.95f, "Setting the thumbnail…")
                val t = Request.Builder().url("https://www.googleapis.com/upload/youtube/v3/thumbnails/set?videoId=$id")
                    .header("Authorization", "Bearer $token")
                    .post(thumbnail.asRequestBody("image/jpeg".toMediaType())).build()
                http.newCall(t).execute().use { r ->
                    if (!r.isSuccessful) {
                        val why = apiError(r.code, r.body?.string())
                        note = listOfNotNull(note, "The thumbnail wasn't set: $why (custom thumbnails need a verified channel).").joinToString(" ")
                    }
                }
            }
            progress(1f, "Uploaded")
            Result(id, privacy, note)
        }

    private fun apiError(code: Int, body: String?): String {
        val msg = runCatching {
            json.parseToJsonElement(body ?: "").jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull()
        return when (code) {
            401 -> "Google sign-in expired. Try again."
            403 -> msg ?: "YouTube refused the request (quota or permission)."
            else -> msg ?: "YouTube error $code"
        }
    }

    @Suppress("unused")
    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.content
}

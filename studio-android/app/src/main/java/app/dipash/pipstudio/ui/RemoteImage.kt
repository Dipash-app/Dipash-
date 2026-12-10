package app.dipash.pipstudio.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

private val thumbs = object : LruCache<String, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
private val client = okhttp3.OkHttpClient()

/** A thumbnail from the web (search results) or a project file, loaded once and cached. */
@Composable
fun RemoteImage(url: String?, modifier: Modifier, file: File? = null) {
    val key = file?.absolutePath ?: url ?: ""
    var bmp by remember(key) { mutableStateOf(thumbs.get(key)) }
    LaunchedEffect(key) {
        if (bmp != null || key.isEmpty()) return@LaunchedEffect
        bmp = withContext(Dispatchers.IO) {
            runCatching {
                val b = if (file != null) {
                    if (file.name.endsWith(".mp4")) android.media.MediaMetadataRetriever().run {
                        setDataSource(file.absolutePath); val f = getFrameAtTime(1_000_000); release()
                        f?.let { Bitmap.createScaledBitmap(it, 320, 320 * it.height / it.width, true) }
                    } else BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = 4 })
                } else client.newCall(Request.Builder().url(url!!).header("User-Agent", "PipStudio/0.3 (Android)").build()).execute().use { r ->
                    r.body?.bytes()?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                }
                b?.also { thumbs.put(key, it) }
            }.getOrNull()
        }
    }
    Box(modifier.background(Raised)) {
        bmp?.let { Image(it.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop) }
    }
}

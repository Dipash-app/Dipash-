package app.dipash.pipstudio.draw

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import app.dipash.pipstudio.data.JSON
import kotlinx.serialization.Serializable
import java.io.File
import java.io.InputStream

/** A picture in the built-in library (assets/pictures). */
@Serializable
data class LibraryPicture(val file: String, val label: String, val width: Int = 0, val height: Int = 0) {
    val ref get() = "asset:pictures/$file"
}

/**
 * Loads scene pictures: "asset:pictures/x.jpg" from the built-in Sci-Loops library, or a path inside the project
 * folder for pictures the owner added. Decoded at about the size they're drawn and kept in a small cache.
 */
class Pictures(private val context: Context, private val projectDir: File?) {
    private val cache = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing = HashSet<String>()

    private fun open(ref: String): InputStream? = runCatching {
        if (ref.startsWith("asset:")) context.assets.open(ref.removePrefix("asset:"))
        else projectDir?.let { File(it, ref) }?.takeIf { it.exists() }?.inputStream()
    }.getOrNull()

    /** The picture decoded to at least [minW] × [minH] (or its full size), or null when it can't be read. */
    fun get(ref: String, minW: Int, minH: Int): Bitmap? {
        val key = "$ref@$minW"
        cache.get(key)?.let { return it }
        if (key in missing) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(ref)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) { missing += key; return null }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= minW && bounds.outHeight / (sample * 2) >= minH) sample *= 2
        val bmp = open(ref)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        if (bmp == null) { missing += key; return null }
        cache.put(key, bmp)
        return bmp
    }

    companion object {
        fun library(context: Context): List<LibraryPicture> = runCatching {
            JSON.decodeFromString<List<LibraryPicture>>(context.assets.open("pictures/index.json").bufferedReader().readText())
        }.getOrDefault(emptyList())
    }
}

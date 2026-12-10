package app.dipash.pipstudio.edit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.util.LruCache
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Frames of a video clip in order, for export: one decoder per clip, running forwards (seeking only when asked to
 * go back or far ahead), each frame converted to a bitmap about the size it's drawn. Loops when the clip is shorter
 * than its shot.
 */
class ClipDecoder(private val file: File, private val maxW: Int) {
    private var ex: MediaExtractor? = null
    private var codec: MediaCodec? = null
    private var track = -1
    private var durationUs = 0L
    private var lastUs = -1L
    private var eos = false
    private var inputDone = false
    private var bitmap: Bitmap? = null
    private var argb = IntArray(0)
    private val info = MediaCodec.BufferInfo()

    private fun open(atUs: Long) {
        close()
        val e = MediaExtractor().apply { setDataSource(file.absolutePath) }
        track = (0 until e.trackCount).first { e.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
        e.selectTrack(track)
        val f = e.getTrackFormat(track)
        durationUs = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L
        e.seekTo(atUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
        c.configure(f, null, null, 0)
        c.start()
        ex = e; codec = c; eos = false; inputDone = false; lastUs = -1
    }

    /** The frame showing at [tSec] seconds into the clip. */
    fun frameAt(tSec: Double): Bitmap? = runCatching {
        if (codec == null) open(0)
        var want = (tSec * 1e6).toLong()
        if (durationUs > 0 && want >= durationUs) want %= durationUs
        if (want < lastUs - 50_000 || want > lastUs + 3_000_000 || eos) open(want)
        val c = codec!!; val e = ex!!
        while (lastUs < want && !eos) {
            if (!inputDone) {
                val i = c.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val n = e.readSampleData(c.getInputBuffer(i)!!, 0)
                    if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                    else { c.queueInputBuffer(i, 0, n, e.sampleTime, 0); e.advance() }
                }
            }
            val o = c.dequeueOutputBuffer(info, 5_000)
            if (o >= 0) {
                val last = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                val image = if (info.size > 0) c.getOutputImage(o) else null
                if (image != null) {
                    // convert only frames we might show (the last one at or before the wanted time)
                    if (info.presentationTimeUs >= want - 40_000 || last) bitmap = toBitmap(image)
                    image.close()
                }
                lastUs = info.presentationTimeUs
                c.releaseOutputBuffer(o, false)
                if (last) eos = true
            }
        }
        bitmap
    }.getOrNull()

    /** YUV 4:2:0 (any plane layout) to ARGB, sampled down to about [maxW] wide. */
    private fun toBitmap(img: android.media.Image): Bitmap {
        val step = max(1, img.width / maxW)
        val w = img.width / step; val h = img.height / step
        if (bitmap?.width != w || bitmap?.height != h) bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (argb.size != w * h) argb = IntArray(w * h)
        val p = img.planes
        val yB = p[0].buffer; val uB = p[1].buffer; val vB = p[2].buffer
        val yR = p[0].rowStride; val yP = p[0].pixelStride
        val uR = p[1].rowStride; val uP = p[1].pixelStride; val vR = p[2].rowStride; val vP = p[2].pixelStride
        var k = 0
        for (yy in 0 until h) {
            val sy = yy * step
            for (xx in 0 until w) {
                val sx = xx * step
                val y = (yB.get(sy * yR + sx * yP).toInt() and 0xFF) - 16
                val u = (uB.get((sy / 2) * uR + (sx / 2) * uP).toInt() and 0xFF) - 128
                val v = (vB.get((sy / 2) * vR + (sx / 2) * vP).toInt() and 0xFF) - 128
                val c = 298 * y
                val r = ((c + 409 * v + 128) shr 8).coerceIn(0, 255)
                val g = ((c - 100 * u - 208 * v + 128) shr 8).coerceIn(0, 255)
                val b = ((c + 516 * u + 128) shr 8).coerceIn(0, 255)
                argb[k++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        bitmap!!.setPixels(argb, 0, w, 0, 0, w, h)
        return bitmap!!
    }

    fun close() {
        runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { ex?.release() }
        codec = null; ex = null
    }
}

/** Pictures and clip frames for drawing, sized for the frame and cached. */
class Media(private val projectDir: File, private val frameW: Int, private val forExport: Boolean) {
    private val images = object : LruCache<String, Bitmap>(96 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val decoders = HashMap<String, ClipDecoder>()
    private val retrievers = HashMap<String, MediaMetadataRetriever>()
    private val previewFrames = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun image(rel: String): Bitmap? {
        images.get(rel)?.let { return it }
        val f = File(projectDir, rel)
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        var s = 1
        // keep some room for the slow zoom (up to ~1.3×)
        while (o.outWidth / (s * 2) >= frameW * 1.3) s *= 2
        val b = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
        images.put(rel, b)
        return b
    }

    fun clipFrame(rel: String, t: Double): Bitmap? {
        val f = File(projectDir, rel)
        if (!f.exists()) return null
        if (forExport) return decoders.getOrPut(rel) { ClipDecoder(f, min(1280, frameW)) }.frameAt(t)
        // preview: about 5 frames a second is enough to judge a clip
        val q = (t * 5).toInt()
        val key = "$rel@$q"
        previewFrames.get(key)?.let { return it }
        val r = retrievers.getOrPut(rel) { MediaMetadataRetriever().apply { setDataSource(f.absolutePath) } }
        val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000
        var us = (q / 5.0 * 1e6).toLong()
        if (dur > 0) us %= dur
        val b = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, frameW / 2, frameW / 2 * 9 / 16)
            else r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull() ?: return null
        previewFrames.put(key, b)
        return b
    }

    fun close() {
        decoders.values.forEach { it.close() }; decoders.clear()
        retrievers.values.forEach { runCatching { it.release() } }; retrievers.clear()
    }
}

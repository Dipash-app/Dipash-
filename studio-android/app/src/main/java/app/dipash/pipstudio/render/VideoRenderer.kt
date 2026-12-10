package app.dipash.pipstudio.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import app.dipash.pipstudio.audio.AudioDecoder
import app.dipash.pipstudio.draw.EpisodeData
import app.dipash.pipstudio.draw.EpisodeFrame
import app.dipash.pipstudio.draw.FPS
import app.dipash.pipstudio.draw.Ink
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.min

/**
 * Renders an episode to MP4: every frame is drawn on a Canvas, converted to YUV and fed to the phone's H.264
 * encoder with an exact timestamp; the owner's audio is decoded and encoded to AAC alongside. Runs on the calling
 * thread; check [cancelled] to stop early.
 */
/** Anything that can draw every frame of a video. */
interface FrameSource {
    val width: Int
    val height: Int
    val duration: Double
    fun draw(ink: Ink, t: Double)
    fun close() {}
}

/** Pip's animated episodes. */
class EpisodeSource(private val d: EpisodeData) : FrameSource {
    override val width get() = d.width
    override val height get() = d.height
    override val duration get() = d.duration
    override fun draw(ink: Ink, t: Double) = EpisodeFrame.draw(ink, d, t)
}

class VideoRenderer(
    private val data: FrameSource,
    private val audioFile: File?,
    private val out: File,
    private val cancelled: () -> Boolean,
    private val progress: (Float, String) -> Unit,
) {
    private val width = data.width
    private val height = data.height
    private val totalFrames = ceil(data.duration * FPS).toInt().coerceAtLeast(1)
    private val durationUs = totalFrames * 1_000_000L / FPS

    private class Sample(val data: ByteArray, val ptsUs: Long, val flags: Int)

    fun render() {
        progress(0f, "Preparing your audio…")
        val (audioFormat, audioSamples) = if (audioFile != null) encodeAudio(audioFile) else null to emptyList()
        if (cancelled()) throw InterruptedException()

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            // about 0.12 bits per pixel per frame: 8 Mbps at 1080p, 3.5 Mbps at 720p
            setInteger(MediaFormat.KEY_BIT_RATE, (width.toLong() * height * FPS * 0.13).toInt().coerceIn(1_000_000, 10_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val codecName = MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(format)
            ?: error("This phone can't encode ${width}×$height video. Try 720p.")
        val encoder = MediaCodec.createByCodecName(codecName)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        out.parentFile?.mkdirs()
        val tmp = File(out.parentFile, out.name + ".part")
        val muxer = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var videoTrack = -1
        var audioTrack = -1
        var muxing = false
        var audioIndex = 0
        val pending = ArrayList<Sample>() // video samples produced before the muxer started (rare)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val ink = Ink(canvas)
        val argb = IntArray(width * height)
        val pool = Executors.newFixedThreadPool(min(4, Runtime.getRuntime().availableProcessors()))
        val info = MediaCodec.BufferInfo()
        var frame = 0
        var inputDone = false
        val started = System.nanoTime()
        var ok = false

        fun writeAudioUpTo(ptsUs: Long) {
            if (audioTrack < 0) return
            while (audioIndex < audioSamples.size && audioSamples[audioIndex].ptsUs <= ptsUs) {
                val s = audioSamples[audioIndex++]
                if (s.ptsUs > durationUs) continue
                val bi = MediaCodec.BufferInfo().apply { set(0, s.data.size, s.ptsUs, s.flags) }
                muxer.writeSampleData(audioTrack, ByteBuffer.wrap(s.data), bi)
            }
        }

        fun drain(endOfStream: Boolean) {
            while (true) {
                val o = encoder.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
                when {
                    o == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        videoTrack = muxer.addTrack(encoder.outputFormat)
                        if (audioFormat != null) audioTrack = muxer.addTrack(audioFormat)
                        muxer.start(); muxing = true
                        for (s in pending) {
                            muxer.writeSampleData(videoTrack, ByteBuffer.wrap(s.data), MediaCodec.BufferInfo().apply { set(0, s.data.size, s.ptsUs, s.flags) })
                        }
                        pending.clear()
                    }
                    o >= 0 -> {
                        val buf = encoder.getOutputBuffer(o)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0) {
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            if (muxing) {
                                muxer.writeSampleData(videoTrack, buf, info)
                                writeAudioUpTo(info.presentationTimeUs)
                            } else {
                                val bytes = ByteArray(info.size); buf.get(bytes)
                                pending += Sample(bytes, info.presentationTimeUs, info.flags)
                            }
                        }
                        encoder.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        try {
            while (!inputDone) {
                if (cancelled()) throw InterruptedException()
                val i = encoder.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    if (frame >= totalFrames) {
                        encoder.queueInputBuffer(i, 0, 0, durationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        val t = frame.toDouble() / FPS
                        data.draw(ink, t)
                        bitmap.getPixels(argb, 0, width, 0, 0, width, height)
                        val image = encoder.getInputImage(i) ?: error("The encoder gave no input image.")
                        Yuv.fill(image, argb, width, height, pool)
                        encoder.queueInputBuffer(i, 0, width * height * 3 / 2, frame * 1_000_000L / FPS, 0)
                        frame++
                        if (frame % 15 == 0) {
                            val elapsed = (System.nanoTime() - started) / 1e9
                            val left = elapsed / frame * (totalFrames - frame)
                            progress(0.05f + 0.93f * frame / totalFrames, "Frame $frame of $totalFrames · about ${left.toInt()} s left")
                        }
                    }
                }
                drain(false)
            }
            drain(true)
            if (muxing) writeAudioUpTo(Long.MAX_VALUE)
            ok = true
        } finally {
            pool.shutdownNow()
            runCatching { data.close() }
            runCatching { encoder.stop() }
            encoder.release()
            runCatching { if (muxing) muxer.stop() }
            runCatching { muxer.release() }
            bitmap.recycle()
            if (ok && muxing) tmp.renameTo(out) else tmp.delete()
        }
        progress(1f, "Done")
    }

    /** Decode the owner's audio and encode it to AAC at the decoder's output rate (mono or stereo). */
    private fun encodeAudio(file: File): Pair<MediaFormat?, List<Sample>> {
        val samples = ArrayList<Sample>()
        var outFormat: MediaFormat? = null
        val info = MediaCodec.BufferInfo()
        var enc: MediaCodec? = null
        var rate = 0
        var channels = 0
        var framesIn = 0L // per channel
        var maxFrames = Long.MAX_VALUE

        fun drain(wait: Boolean) {
            val e = enc ?: return
            while (true) {
                val o = e.dequeueOutputBuffer(info, if (wait) 10_000 else 0)
                when {
                    o == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!wait) return
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> outFormat = e.outputFormat
                    o >= 0 -> {
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                            val b = e.getOutputBuffer(o)!!
                            b.position(info.offset); b.limit(info.offset + info.size)
                            val bytes = ByteArray(info.size); b.get(bytes)
                            samples += Sample(bytes, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                        }
                        e.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        fun open(r: Int, ch: Int) {
            rate = r; channels = ch.coerceIn(1, 2)
            maxFrames = durationUs * rate / 1_000_000
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, if (channels == 2) 160_000 else 96_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also {
                it.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                it.start()
            }
        }

        fun queue(pcm: ShortArray, count: Int) {
            val e = enc!!
            var off = 0
            while (off < count) {
                if (cancelled()) throw InterruptedException()
                val i = e.dequeueInputBuffer(10_000)
                if (i < 0) { drain(false); continue }
                val buf = e.getInputBuffer(i)!!
                buf.clear()
                val n = min(count - off, buf.capacity() / 2 / channels * channels)
                buf.asShortBuffer().put(pcm, off, n)
                e.queueInputBuffer(i, 0, n * 2, framesIn * 1_000_000L / rate, 0)
                framesIn += n / channels
                off += n
                drain(false)
            }
        }

        var mixed = ShortArray(0)
        try {
            AudioDecoder.decode(file, cancelled) { pcm, count, r, ch ->
                if (enc == null) open(r.coerceIn(8000, 48000), ch)
                if (framesIn >= maxFrames || r != rate) return@decode
                val frames = count / ch
                if (mixed.size < frames * channels) mixed = ShortArray(frames * channels)
                for (f in 0 until frames) {
                    if (channels == 1) {
                        var s = 0; for (c in 0 until ch) s += pcm[f * ch + c]; mixed[f] = (s / ch).toShort()
                    } else {
                        mixed[f * 2] = pcm[f * ch]; mixed[f * 2 + 1] = pcm[f * ch + if (ch > 1) 1 else 0]
                    }
                }
                val keep = min(frames.toLong(), maxFrames - framesIn).toInt()
                queue(mixed, keep * channels)
            }
            val e = enc ?: return null to emptyList()
            while (true) {
                val i = e.dequeueInputBuffer(10_000)
                if (i >= 0) { e.queueInputBuffer(i, 0, 0, framesIn * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM); break }
                drain(false)
            }
            drain(true)
        } finally {
            enc?.let { runCatching { it.stop() }; it.release() }
        }
        return outFormat to samples
    }

    companion object {
        /** Can this phone encode H.264 at this size? */
        fun supports(width: Int, height: Int): Boolean {
            val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            }
            return MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(f) != null
        }
    }
}

/** ARGB → YUV 4:2:0 into whatever plane layout the encoder's Image uses (planar or semi-planar). */
object Yuv {
    fun fill(image: android.media.Image, argb: IntArray, w: Int, h: Int, pool: java.util.concurrent.ExecutorService) {
        val planes = image.planes
        val y = planes[0]; val u = planes[1]; val v = planes[2]
        val yBuf = y.buffer; val uBuf = u.buffer; val vBuf = v.buffer
        val yRow = y.rowStride; val yPix = y.pixelStride
        val uRow = u.rowStride; val uPix = u.pixelStride
        val vRow = v.rowStride; val vPix = v.pixelStride
        val bands = 4
        val tasks = (0 until bands).map { b ->
            Callable {
                val y0 = (h / 2 * b / bands) * 2
                val y1 = if (b == bands - 1) h else (h / 2 * (b + 1) / bands) * 2
                for (row in y0 until y1) {
                    val base = row * w
                    val yo = row * yRow
                    val chroma = row % 2 == 0
                    val cr = (row / 2)
                    for (col in 0 until w) {
                        val c = argb[base + col]
                        val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val bl = c and 0xFF
                        // BT.601 limited range, the default for H.264 SD/HD on Android encoders
                        yBuf.put(yo + col * yPix, (((66 * r + 129 * g + 25 * bl + 128) shr 8) + 16).toByte())
                        if (chroma && col % 2 == 0) {
                            val cb = ((-38 * r - 74 * g + 112 * bl + 128) shr 8) + 128
                            val crv = ((112 * r - 94 * g - 18 * bl + 128) shr 8) + 128
                            uBuf.put(cr * uRow + (col / 2) * uPix, cb.toByte())
                            vBuf.put(cr * vRow + (col / 2) * vPix, crv.toByte())
                        }
                    }
                }
            }
        }
        pool.invokeAll(tasks).forEach { it.get() }
    }
}

package app.dipash.pipstudio

import app.dipash.pipstudio.audio.Biquad
import app.dipash.pipstudio.edit.Voice
import app.dipash.pipstudio.edit.VoiceSegment
import app.dipash.pipstudio.edit.VoiceSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** The narration is built from files on disk in blocks; it must sound the same as building it all in memory. */
class VoiceBuildTest {
    private val rate = Voice.RATE

    /** A fake take: speech-like bursts with pauses, hiss and rumble, 16-bit. */
    private fun take(sec: Double, seed: Int): ShortArray {
        val rnd = Random(seed)
        return ShortArray((sec * rate).toInt()) { i ->
            val t = i.toDouble() / rate
            val talking = (t % 2.0) < 1.3
            val v = (if (talking) 0.3 * sin(2 * PI * 180 * t) * sin(2 * PI * 3 * t) else 0.0) +
                0.01 * (rnd.nextDouble() - 0.5) + 0.05 * sin(2 * PI * 30 * t)
            (v.coerceIn(-1.0, 1.0) * 32767).toInt().toShort()
        }
    }

    /** Write a take where the build looks for the decoded copy (so no Android decoder is needed in a test). */
    private fun cache(dir: File, name: String, x: ShortArray) {
        val f = File(dir, ".voice-cache/$name.pcm").apply { parentFile!!.mkdirs() }
        val b = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in x) b.putShort(v)
        f.writeBytes(b.array())
    }

    private fun readWav(f: File): ShortArray {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(f.readBytes(), 0, 4))
        val n = b.getInt(40) / 2
        return ShortArray(n) { b.getShort(44 + it * 2) }
    }

    /* the previous, all-in-memory build, kept here as the reference */
    private fun highPass(cut: Double): Biquad {
        val w = 2 * PI * cut / rate
        val alpha = sin(w) / (2 * sqrt(0.5)); val c = cos(w); val a0 = 1 + alpha
        return Biquad((1 + c) / 2 / a0, -(1 + c) / a0, (1 + c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
    }
    private fun reference(takes: Map<String, ShortArray>, segs: List<VoiceSegment>, st: VoiceSettings): FloatArray {
        val joined = ArrayList<Float>()
        val fade = rate / 100
        for (s in segs) {
            val src = takes.getValue(s.file)
            val a = (s.inSec * rate).toInt().coerceIn(0, src.size); val b = (s.outSec * rate).toInt().coerceIn(a, src.size)
            val n = b - a
            for (i in 0 until n) joined += src[a + i] / 32768f * min(1f, min(i, n - 1 - i).toFloat() / fade)
        }
        val x = joined.toFloatArray()
        if (st.reduceNoise) {
            val h1 = highPass(80.0); val h2 = highPass(80.0)
            for (i in x.indices) x[i] = h2.run(h1.run(x[i]))
            val hop = rate / 100; val frames = x.size / hop
            if (frames >= 10) {
                val rms = FloatArray(frames) { f -> var s = 0.0; for (k in f * hop until (f + 1) * hop) s += x[k] * x[k]; sqrt(s / hop).toFloat() }
                val floor = rms.sortedArray()[(frames * 0.1).toInt()].coerceAtLeast(1e-5f); val open = floor * 4
                var g = 1f
                for (f in 0 until frames) {
                    val target = if (rms[f] >= open) 1f else (0.25f + 0.75f * ((rms[f] - floor) / (open - floor)).coerceIn(0f, 1f))
                    for (k in f * hop until (f + 1) * hop) { g += (target - g) * (if (target > g) 0.02f else 0.002f); x[k] *= g }
                }
            }
        }
        if (st.normalise) {
            val hop = rate / 50; val frames = x.size / hop
            val rms = FloatArray(frames) { f -> var s = 0.0; for (k in f * hop until (f + 1) * hop) s += x[k] * x[k]; sqrt(s / hop).toFloat() }
            val voiced = rms.sortedArray().let { it.copyOfRange((it.size * 0.6).toInt(), it.size) }
            var gain = 10f.pow(-18f / 20) / voiced.average().toFloat().coerceAtLeast(1e-4f)
            var peak = 0f; for (v in x) peak = max(peak, abs(v))
            gain = min(gain, 10f.pow(-1f / 20) / peak.coerceAtLeast(1e-4f))
            for (i in x.indices) x[i] *= gain
        }
        return x
    }

    private fun check(st: VoiceSettings) {
        val dir = Files.createTempDirectory("vb").toFile()
        val takes = mapOf("voice/a.m4a" to take(9.0, 1), "voice/b.m4a" to take(4.0, 2))
        takes.forEach { (k, v) -> cache(dir, k.replace('/', '_'), v) }
        val segs = listOf(VoiceSegment("voice/a.m4a", 0.2, 3.1), VoiceSegment("voice/a.m4a", 3.6, 8.7), VoiceSegment("voice/b.m4a", 0.0, 4.0))
        val out = File(dir, "narration.wav")
        Voice.build(dir, segs, st, out)
        val got = readWav(out)
        val want = reference(takes, segs, st)
        assertEquals(want.size, got.size)
        var worst = 0
        for (i in want.indices) worst = max(worst, abs((want[i].coerceIn(-1f, 1f) * 32767).toInt() - got[i]))
        assertTrue("largest difference $worst", worst <= 2)
        // the work file is gone, and the decoded takes are kept for next time
        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".f32") || it.name.endsWith(".part") })
        assertEquals(2, File(dir, ".voice-cache").listFiles()!!.size)
        dir.deleteRecursively()
    }

    @Test fun sameAsInMemoryWithAllClean() = check(VoiceSettings(reduceNoise = true, normalise = true))
    @Test fun sameAsInMemoryPlain() = check(VoiceSettings(reduceNoise = false, normalise = false))
    @Test fun sameAsInMemoryLevelOnly() = check(VoiceSettings(reduceNoise = false, normalise = true))

    @Test fun unusedDecodedTakesAreForgotten() {
        val dir = Files.createTempDirectory("vb").toFile()
        cache(dir, "voice_a.m4a", take(2.0, 1)); cache(dir, "voice_old.m4a", take(2.0, 3))
        Voice.build(dir, listOf(VoiceSegment("voice/a.m4a", 0.0, 2.0)), VoiceSettings(), File(dir, "narration.wav"))
        assertEquals(listOf("voice_a.m4a.pcm"), File(dir, ".voice-cache").list()!!.toList())
        dir.deleteRecursively()
    }
}

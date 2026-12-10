package app.dipash.pipstudio

import app.dipash.pipstudio.audio.Aligner
import app.dipash.pipstudio.audio.Features
import app.dipash.pipstudio.audio.Reference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class AlignerTest {

    @Test fun fftMatchesDft() {
        val n = 16
        val x = DoubleArray(n) { sin(it * 0.7) + 0.3 * cos(it * 2.1) }
        val re = x.copyOf(); val im = DoubleArray(n)
        Features.fft(re, im)
        for (k in 0 until n) {
            var r = 0.0; var i = 0.0
            for (t in 0 until n) { r += x[t] * cos(2 * Math.PI * k * t / n); i -= x[t] * sin(2 * Math.PI * k * t / n) }
            assertEquals(r, re[k], 1e-9); assertEquals(i, im[k], 1e-9)
        }
    }

    @Test fun estimateCoversSpeech() {
        val sr = 16000
        val audio = FloatArray(sr * 4)
        for (i in sr until sr * 3) audio[i] = (0.3 * sin(i * 0.05)).toFloat()
        val t = Aligner.estimate(audio, listOf("Hello", "there,", "friend."))
        assertEquals(3, t.size)
        assertTrue(t.first().start in 0.8..1.1)
        assertTrue(t.last().end in 2.9..3.2)
        assertTrue(t.zipWithNext().all { (a, b) -> b.start >= a.end })
    }

    /** Accuracy on synthetic speech with known word timings (fixture made by studio/test/make_test_audio.py).
     *  Runs when ALIGN_FIXTURE points at the folder. */
    @Test fun accuracyOnSyntheticSpeech() {
        val dir = System.getenv("ALIGN_FIXTURE")?.let(::File)
        assumeTrue(dir != null && File(dir, "real.f32").exists())
        fun floats(f: File): FloatArray {
            val bb = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            return FloatArray(bb.remaining()).also { bb.get(it) }
        }
        val real = floats(File(dir, "real.f32"))
        val ref = floats(File(dir, "ref.f32"))
        val bounds = Regex("\\[(\\d+), (\\d+)]").findAll(File(dir, "bounds.json").readText())
            .map { it.groupValues[1].toInt() until it.groupValues[2].toInt() }.toList()
        val truth = Regex("\"start\": ([\\d.]+), \"end\": ([\\d.]+)").findAll(File(dir, "truth.json").readText())
            .map { it.groupValues[1].toDouble() to it.groupValues[2].toDouble() }.toList()
        val t0 = System.nanoTime()
        val got = Aligner.align(real, Reference(ref, bounds))
        val ms = (System.nanoTime() - t0) / 1e6
        val errs = got.zip(truth).map { (g, t) -> abs(g.start - t.first) }.sorted()
        val median = errs[errs.size / 2]; val mean = errs.average()
        println("aligner: ${got.size} words, median %.0f ms, mean %.0f ms, max %.0f ms, took %.0f ms".format(median * 1000, mean * 1000, errs.last() * 1000, ms))
        assertTrue("median $median", median < 0.06)
        assertTrue("mean $mean", mean < 0.12)
    }
}

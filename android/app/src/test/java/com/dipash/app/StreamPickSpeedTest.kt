package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.model.TitleType
import com.dipash.app.feature.streams.StreamMatch
import com.dipash.app.feature.streams.StreamPicker
import com.dipash.app.feature.streams.StreamTarget
import org.junit.Test

/**
 * Owner on 2.13.0 TV: "it hangs on watch now". One-tap Play looks through every stream each time an add-on answers;
 * reading each stream's text again every time cost 319 ms per look at 600 streams on the build machine (seconds on a
 * TV box), on the main thread. Each stream's facts are now read once and kept (11 ms per look), and the looking is
 * done off the main thread.
 */
class StreamPickSpeedTest {
    @Test fun eachStreamIsReadOnce() {
        val s = AddonStream("Torrentio", "[TB+] Torrentio\n1080p", "Film.2022.1080p.WEB-DL\n💾 2.1 GB", null, "abc", 0, null, null, null, emptyMap(), emptyList())
        org.junit.Assert.assertSame(s.info(), s.info())
    }

    @Test fun lookingThroughSixHundredStreamsIsQuick() {
        val q = listOf("2160p", "1080p", "720p", "480p")
        fun s(a: String, i: Int) = AddonStream(a, "[TB+] $a\n${q[i % 4]}", "The.Dropout.S01E0${i % 8 + 1}.${q[i % 4]}.WEB-DL.DDP5.1.H.264-GRP\n👤 ${i * 3} 💾 ${1 + i % 9}.${i % 10} GB ⚙️ ThePirateBay\n🇬🇧 / 🇮🇳",
            null, "%040x".format(i.toBigInteger()), i % 3, "The.Dropout.S01E01.mkv", null, null, emptyMap(), emptyList())
        val groups = listOf("Torrentio", "Comet", "MediaFusion").map { a -> AddonStreams(a, false, (0 until 200).map { s(a, it) }) }
        val t = StreamTarget.forMovie(com.dipash.app.core.model.Title("tt15207734", TitleType.Movie, "The Dropout", year = "2022"))
        val e = StreamMatch.expected(t)
        val cached = groups.flatMap { it.streams }.mapNotNull { it.infoHash }.filterIndexed { i, _ -> i % 2 == 0 }.toSet()
        repeat(5) { StreamPicker.best(StreamMatch.screen(groups, e), cached, true, false, "TB") }
        val n = 20
        val t0 = System.nanoTime()
        repeat(n) { StreamPicker.ideal(StreamMatch.screen(groups, e), cached, true, false, "TB"); StreamPicker.best(StreamMatch.screen(groups, e), cached, true, false, "TB") }
        val ms = (System.nanoTime() - t0) / 1e6 / n
        println("One look through 600 streams: %.1f ms".format(ms))
        // Generous (11 ms measured; 319 ms before): only a return to re-reading every stream fails this.
        org.junit.Assert.assertTrue("one look took $ms ms", ms < 120)
    }
}

package com.dipash.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.feature.streams.StreamFilter
import com.dipash.app.feature.streams.StreamMatch
import com.dipash.app.feature.streams.StreamPicker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Stream filters: whole words in the release text (not the title), put-first order, size cap, and where they apply. */
@RunWith(AndroidJUnit4::class)
class StreamFilterTest {
    private fun s(name: String, desc: String) = AddonStream("A", name, desc, "https://x/${desc.hashCode()}", null, null, null, null, null, emptyMap(), emptyList())
    private fun g(vararg st: AddonStream) = listOf(AddonStreams("A", false, st.toList()))

    @Test fun wholeWordsInTheReleaseNotTheTitle() {
        val f = StreamFilter(hide = listOf("Hindi", "CAM"))
        // The film is called "Hindi Medium": its own title words never count.
        assertNull(f.hides(s("[TB⚡] 1080p", "Hindi.Medium.2017.1080p.WEB.x264.mkv"), "Hindi Medium"))
        assertEquals("Hindi", f.hides(s("[TB⚡] 1080p", "Hindi.Medium.2017.1080p.HINDI.x264.mkv"), "Hindi Medium"))
        // Whole words only: "CAMERA" or "Camden" aren't CAM.
        assertNull(f.hides(s("[TB⚡] 1080p", "Camden.Town.2019.1080p.CAMERA.CREW.mkv"), "Camden Town"))
        assertEquals("CAM", f.hides(s("[TB⚡] 720p", "Film.2024.720p.CAM.x264.mkv"), "Film"))
        // Phrases of whole words work too.
        assertNotNull(StreamFilter(hide = listOf("dual audio")).hides(s("[TB⚡] 1080p", "Film 2024 1080p Dual-Audio"), "Film"))
        assertEquals(listOf("CAM", "HDTS"), StreamFilter.parseWords(" CAM, HDTS ,cam,, "))
    }

    @Test fun putFirstBeatsTheUsualOrderAndOneTapWaitsForIt() {
        val groups = g(
            s("[TB⚡] 1080p", "Film.2024.1080p.WEB.x264.mkv"),
            s("[RD⚡] 720p", "Film.2024.720p.HINDI.mkv"),
        )
        val rules = StreamPicker.Rules(filter = StreamFilter(prefer = listOf("Hindi")), title = "Film")
        // Without filters TorBox 1080p English is taken at once; with "Hindi" first, the Hindi file wins.
        assertEquals("Film.2024.1080p.WEB.x264.mkv", StreamPicker.ideal(groups, null, true, false)!!.stream.description)
        assertNull(StreamPicker.ideal(groups, null, true, false, rules = rules))
        assertEquals("Film.2024.720p.HINDI.mkv", StreamPicker.best(groups, null, true, false, rules = rules)!!.stream.description)
        assertEquals("Film.2024.720p.HINDI.mkv", StreamPicker.top(2, groups, null, true, false, rules = rules).first().stream.description)
        // With no preferred file at all, the usual choice still plays.
        val none = g(s("[TB⚡] 1080p", "Film.2024.1080p.WEB.x264.mkv"))
        assertEquals("Film.2024.1080p.WEB.x264.mkv", StreamPicker.best(none, null, true, false, rules = rules)!!.stream.description)
    }

    @Test fun hiddenAndOversizeNeverPlayAndTheReasonIsGiven() {
        val groups = g(
            s("[TB⚡] 1080p", "Film.2024.1080p.HDTS.mkv 💾 1.4 GB"),
            s("[TB⚡] 1080p", "Film.2024.1080p.BluRay.mkv 💾 9.0 GB"),
            s("[TB⚡] 720p", "Film.2024.720p.BluRay.mkv 💾 3.1 GB"),
        )
        val rules = StreamPicker.Rules(filter = StreamFilter(hide = listOf("HDTS"), maxGb = 4.0), title = "Film")
        assertEquals("Film.2024.720p.BluRay.mkv 💾 3.1 GB", StreamPicker.best(groups, null, true, false, rules = rules)!!.stream.description)
        val (kept, hidden) = rules.filter.apply(groups, "Film")
        assertEquals(2, hidden)
        assertEquals(1, kept.single().streams.size)
        val strict = rules.copy(filter = StreamFilter(maxGb = 2.0, hide = listOf("HDTS")))
        assertNull(StreamPicker.best(groups, null, true, false, rules = strict))
        val match = StreamMatch.Expected("Film", 2024, null, movie = true)
        assertTrue(StreamPicker.whyNothing(groups, match, true, true, strict)!!.startsWith("Your stream filters hide every file"))
    }

    @Test fun putFirstMatchesLanguageFlagsAndOrdersTheList() {
        val f = StreamFilter(prefer = listOf("Hindi"))
        val flagged = s("[TB⚡] 1080p", "Film.2024.1080p.mkv\n🇮🇳")
        val plain = s("[TB⚡] 1080p", "Film.2024.1080p.x264.mkv")
        if ("hi" in flagged.info().languages) assertEquals(0, f.preferRank(flagged, "Film"))
        assertEquals(1, f.preferRank(plain, "Film"))
        val (kept, _) = f.apply(g(plain, s("[TB⚡] 720p", "Film.2024.720p.Hindi.mkv")), "Film")
        assertEquals("Film.2024.720p.Hindi.mkv", kept.single().streams.first().description)
    }

    /** Key window: a season pack's size in the text is the whole pack's, so a size limit must not hide its episodes for it. */
    @Test fun aSeasonPacksSizeCountsAsUnknown() {
        val f = StreamFilter(maxGb = 4.0)
        fun ep(desc: String, videoSize: Long? = null) = AddonStream("A", "[TB⚡] 1080p", desc, "https://x/${desc.hashCode()}", null, null, null, null, null, emptyMap(), emptyList(), videoSize)
        val pack = ep("Show.S01.1080p.WEB.x264-GRP\nShow.S01E04.1080p.mkv 💾 38 GB")
        assertNull(StreamFilter.fileGb(pack)); assertNull(f.hides(pack, "Show"))
        assertNull(StreamFilter.fileGb(ep("Show Complete Series 1080p 💾 120 GB")))
        assertNull(StreamFilter.fileGb(ep("Show.Season.2.1080p 💾 40 GB")))
        assertNull(StreamFilter.fileGb(ep("Show.S01-S03.1080p 💾 90 GB")))
        // A single episode's size counts, and so does the add-on's exact file size even inside a pack.
        assertEquals(6.2, StreamFilter.fileGb(ep("Show.S01E04.1080p.WEB 💾 6.2 GB"))!!, 0.01)
        assertEquals("over 4 GB", f.hides(ep("Show.S01E04.1080p.WEB 💾 6.2 GB"), "Show"))
        assertEquals("over 4 GB", f.hides(ep("Show.S01.1080p 💾 38 GB", videoSize = 5L * 1_073_741_824), "Show"))
        assertNull(f.hides(ep("Show.S01.1080p 💾 38 GB", videoSize = 2L * 1_073_741_824), "Show"))
    }

    /** Key window: one-tap's 10 GB rule read a season pack's size too, skipping a good episode; a known small file still wins. */
    @Test fun oneTapNoLongerSkipsAPackListedEpisodeButPrefersAKnownSmallFile() {
        val pack = s("[TB⚡] 1080p", "Show.S01.1080p.WEB.x264-GRP\nShow.S01E04.1080p.mkv 💾 38 GB")
        val known = s("[TB⚡] 720p", "Show.S01E04.720p.WEB.x264 💾 3.0 GB")
        val huge = s("[TB⚡] 1080p", "Show.S01E04.1080p.REMUX.x264 💾 31 GB")
        // The only choice: played (it used to be skipped as "over 10 GB").
        assertEquals(pack.description, StreamPicker.best(g(pack, huge), null, true, false)!!.stream.description)
        // A file known to be within the limit comes first, even at a lower step (720p), and is the one taken at once.
        assertEquals(known.description, StreamPicker.best(g(pack, known), null, true, false)!!.stream.description)
        assertNull(StreamPicker.ideal(g(pack), null, true, false)) // never grabbed at once: its size is unknown
        // Key window: a pack line with the episode's own size (2.5 GB) is within 10 GB either way: as before, the
        // instant pick, and ahead of a known 720p.
        val packLine = s("[TB⚡] 1080p", "Show.S01.1080p.WEB-GRP\nShow.S01E04.mkv 💾 2.5 GB")
        assertEquals(packLine.description, StreamPicker.ideal(g(known, packLine), null, true, false)!!.stream.description)
        assertEquals(packLine.description, StreamPicker.best(g(known, packLine), null, true, false)!!.stream.description)
        // The user's largest size works the same way: 2.5 GB pack-listed and 38 GB pack-listed kept, a 6 GB episode hidden.
        val f = StreamFilter(maxGb = 4.0)
        assertNull(f.hides(packLine, "Show")); assertNull(f.hides(pack, "Show"))
        assertEquals("over 4 GB", f.hides(s("[TB⚡] 1080p", "Show.S01E04.1080p.WEB 💾 6 GB"), "Show"))
    }

    @Test fun keptOnThisDeviceOnly() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(ctx)
        val mine = StreamFilter(hide = listOf("CAM", "HDTS"), prefer = listOf("Hindi"), maxGb = 4.0)
        settings.setStreamFilter(mine)
        assertEquals(mine, settings.settings.first().streamFilter)
        val backup = Backup(LibraryRepository(db.library()), PlaybackRepository(db.playback()), null.let { settings }, null, null)
        val text = backup.export(includeAddresses = true)
        assertFalse(text.contains("HDTS")) // not in backups, the sync file or setup transfers (they share this export)
        // Restoring another device's settings leaves the filters alone.
        backup.restore("""{"app":"Dipash","format":1,"settings":{"theme":"Obsidian"}}""")
        assertEquals(mine, settings.settings.first().streamFilter)
        settings.setStreamFilter(StreamFilter())
        assertTrue(settings.settings.first().streamFilter.isEmpty)
        db.close()
    }
}

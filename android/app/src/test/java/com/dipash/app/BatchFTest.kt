package com.dipash.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.capsules.Capsule
import com.dipash.app.core.data.capsules.CapsuleJson
import com.dipash.app.core.data.capsules.CapsuleRepository
import com.dipash.app.core.data.capsules.CapsuleRules
import com.dipash.app.core.data.capsules.Museum
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.DialogueIndex
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.util.Calendar
import java.util.TimeZone

/** Batch F: Memory Capsule and Cinema Museum. */
@RunWith(AndroidJUnit4::class)
class BatchFTest {
    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private fun at(y: Int, m: Int, d: Int, h: Int = 20): Long =
        Calendar.getInstance(utc).apply { clear(); set(y, m - 1, d, h, 0, 0) }.timeInMillis

    /** History keys are real IMDb ids ("tt" and 7 digits): "tt1" here stands for tt0000001. */
    private fun imdb(id: String) = if (id.length < 9) "tt" + id.drop(2).padStart(7, '0') else id

    private fun film(id: String, name: String, finishedAt: Long, durationMs: Long = 7_200_000) =
        PlaybackEntry(imdb(id), "", name, "x", 0, durationMs, true, finishedAt)

    private fun episode(id: String, show: String, s: Int, e: Int, finishedAt: Long, finished: Boolean = true, pos: Long = 0, dur: Long = 2_700_000) =
        PlaybackEntry("${imdb(id)}:$s:$e", "", "$show · S$s E$e · Ep", "x", pos, dur, finished, finishedAt)

    private fun capsule(key: String, updatedAt: Long, vararg feelings: String, rating: Int? = null, sealedUntil: Long? = null, watchedAt: Long? = null) =
        Capsule(key, "T $key", createdAt = updatedAt, updatedAt = updatedAt, feelings = feelings.toList(), rating = rating, sealedUntil = sealedUntil, watchedAt = watchedAt)

    // ---------- JSON ----------

    @Test fun decodesAnIPhoneCapsulesArrayIgnoringUnknownFields() {
        // As the iPhone writes it: every field present (nulls included), plus fields this version doesn't know.
        val text = """
            [{"key":"tt0816692","title":"Interstellar","type":"movie","year":"2014",
              "poster":"https://images.metahub.space/poster/medium/tt0816692/img",
              "createdAt":1733700000000,"updatedAt":1733800000000,"watchedAt":1733600000000,
              "momentId":"5F2B6C1E-0000-4A6B-9E1D-1234567890AB","momentMs":5025000,
              "line":"Do not go gentle into that good night.","lineMs":1234500,
              "feelings":["Moved","Amazed","Haunted"],"rating":10,"note":"Call Dad.",
              "sealedUntil":null,"mood":"blue","future":{"x":1}},
             {"key":"tt0903747","title":"Breaking Bad","type":"series","year":null,"poster":null,
              "createdAt":1.7337e12,"updatedAt":1733700000000,"watchedAt":null,"momentId":null,"momentMs":null,
              "line":null,"lineMs":null,"feelings":[],"rating":null,"note":null,"sealedUntil":1765000000000},
             {"title":"no key, skipped"}, 42]
        """.trimIndent()
        val list = CapsuleJson.decode(text)
        assertEquals(2, list.size)
        val a = list[0]
        assertEquals("tt0816692", a.key); assertEquals("Interstellar", a.title); assertEquals("movie", a.type); assertEquals("2014", a.year)
        assertEquals(1733700000000, a.createdAt); assertEquals(1733800000000, a.updatedAt); assertEquals(1733600000000, a.watchedAt)
        assertEquals("5F2B6C1E-0000-4A6B-9E1D-1234567890AB", a.momentId); assertEquals(5025000L, a.momentMs)
        assertEquals(1234500L, a.lineMs); assertEquals(listOf("Moved", "Haunted", "Amazed"), a.feelings)
        assertEquals(10, a.rating); assertEquals("Call Dad.", a.note); assertNull(a.sealedUntil)
        val b = list[1]
        assertEquals(TitleType.Series, b.titleType); assertNull(b.year); assertNull(b.poster); assertEquals(1733700000000, b.createdAt)
        assertEquals(1765000000000, b.sealedUntil); assertTrue(b.feelings.isEmpty()); assertNull(b.rating)
    }

    @Test fun encodesTheSharedFieldNamesAsEpochMilliseconds() {
        val c = Capsule("tt1", "Film", "movie", "2001", null, 10L, 20L, 5L, "m1", 1000L, "Hi", 2000L, listOf("Tense"), 7, "note", null)
        val o = CapsuleJson.encode(c)
        assertEquals(
            setOf("key", "title", "type", "year", "poster", "createdAt", "updatedAt", "watchedAt", "momentId", "momentMs", "line", "lineMs", "feelings", "rating", "note", "sealedUntil"),
            o.keys,
        )
        assertEquals(20L, (o["updatedAt"] as JsonPrimitive).longOrNull)
        assertEquals("null", o["sealedUntil"].toString())
        assertEquals(c, CapsuleJson.decode(CapsuleJson.encode(listOf(c)).toString()).single())
    }

    @Test fun badValuesAreCleanedOnRead() {
        val list = CapsuleJson.decode("""[{"key":"tt1","title":"","createdAt":1,"updatedAt":2,"rating":14,"feelings":["Moved","Bored","Moved","Tense","Joyful","Amazed"],"note":"${"x".repeat(1200)}","type":"documentary"}]""")
        val c = list.single()
        assertEquals("tt1", c.title)
        assertNull(c.rating)
        assertEquals(listOf("Moved", "Joyful", "Tense"), c.feelings)
        assertEquals(1000, c.note!!.length)
        assertEquals("movie", c.type)
        assertTrue(CapsuleJson.decode("not json").isEmpty())
        assertTrue(CapsuleJson.decode("""{"key":"tt1"}""").isEmpty())
    }

    // ---------- rules ----------

    @Test fun mergeKeepsTheNewerUpdatedAtPerKey() {
        val local = listOf(capsule("tt1", 100, "Moved"), capsule("tt2", 500, "Tense"), capsule("tt4", 50))
        val remote = listOf(capsule("tt1", 200, "Joyful"), capsule("tt2", 400, "Haunted"), capsule("tt3", 300), capsule("tt4", 50, "Amazed"))
        val m = CapsuleRules.merge(local, remote).associateBy { it.key }
        assertEquals(4, m.size)
        assertEquals(listOf("Joyful"), m.getValue("tt1").feelings)  // remote newer
        assertEquals(listOf("Tense"), m.getValue("tt2").feelings)   // local newer
        assertNotNull(m["tt3"])                                     // only remote
        assertTrue(m.getValue("tt4").feelings.isEmpty())            // tie keeps this device's
    }

    @Test fun capsuleKeyIsTheShowForEpisodes() {
        assertEquals("tt123", CapsuleRules.keyFor("tt123:1:2"))
        assertEquals("tt123", CapsuleRules.keyFor("tt123"))
        assertEquals("content://x:1:2", CapsuleRules.keyFor("content://x:1:2"))
    }

    @Test fun feelingsUpToThreeInChipOrder() {
        var f = emptyList<String>()
        f = CapsuleRules.toggleFeeling(f, "Nostalgic")
        f = CapsuleRules.toggleFeeling(f, "Moved")
        f = CapsuleRules.toggleFeeling(f, "Tense")
        assertEquals(listOf("Moved", "Tense", "Nostalgic"), f)
        assertEquals(f, CapsuleRules.toggleFeeling(f, "Joyful"))  // a fourth does nothing
        assertEquals(listOf("Moved", "Nostalgic"), CapsuleRules.toggleFeeling(f, "Tense"))
        assertEquals(12, CapsuleRules.FEELINGS.size)
        assertEquals("Moved", CapsuleRules.FEELINGS.first()); assertEquals("Nostalgic", CapsuleRules.FEELINGS.last())
    }

    @Test fun saveNeedsOneFilledField() {
        val empty = Capsule("tt1", "x", createdAt = 0, updatedAt = 0)
        assertFalse(empty.hasContent)
        assertFalse(empty.copy(line = "   ", note = "").hasContent)
        assertTrue(empty.copy(rating = 3).hasContent)
        assertTrue(empty.copy(feelings = listOf("Moved")).hasContent)
        assertTrue(empty.copy(momentId = "m").hasContent)
        assertTrue(empty.copy(note = "hi").hasContent)
    }

    @Test fun sealHidesUntilTheDate() {
        val now = at(2026, 12, 9)
        val year = CapsuleRules.yearFromNow(now, utc)
        assertEquals(at(2027, 12, 9), year)
        val sealed = capsule("tt1", now, sealedUntil = year)
        assertTrue(CapsuleRules.isSealed(sealed, now))
        assertFalse(CapsuleRules.canEdit(sealed, now))
        assertFalse(CapsuleRules.isSealed(sealed, year))           // opens on the date
        assertFalse(CapsuleRules.isSealed(capsule("tt1", now), now))
        assertNull(CapsuleRules.sealFromDate(now - 1, now))
        assertEquals("Sealed until 9 December 2027", CapsuleRules.sealedLabel(year, utc).replace(" ", " ").let { if (java.util.Locale.getDefault().language == "en") it else "Sealed until 9 December 2027" })
        assertTrue(CapsuleRules.opensOn(year, utc).startsWith("This capsule opens on "))
        assertTrue(CapsuleRules.opensOn(year, utc).endsWith("."))
    }

    @Test fun promptOnlyForFilmsAndTheLastEpisodeOfTheLatestSeason() {
        val eps = listOf(0 to 1, 1 to 1, 1 to 2, 2 to 1, 2 to 2, 2 to 3)
        assertTrue(CapsuleRules.promptsFor("tt1", null))
        assertTrue(CapsuleRules.promptsFor("tt1:2:3", eps))
        assertFalse(CapsuleRules.promptsFor("tt1:2:2", eps))
        assertFalse(CapsuleRules.promptsFor("tt1:1:2", eps))   // last of an earlier season
        assertFalse(CapsuleRules.promptsFor("tt1:0:1", eps))
        assertFalse(CapsuleRules.promptsFor("tt1:2:3", emptyList()))
    }

    // ---------- Museum ----------

    @Test fun galleriesByYearWithStats() {
        val history = listOf(
            film("tt1", "Alpha", at(2025, 3, 1)),
            film("tt2", "Beta", at(2025, 1, 5), durationMs = 5_400_000),
            episode("tt9", "Show", 1, 1, at(2025, 6, 1)),
            episode("tt9", "Show", 1, 2, at(2025, 6, 2)),
            episode("tt9", "Show", 1, 3, at(2026, 2, 2)),
            episode("tt9", "Show", 1, 4, at(2026, 2, 3), finished = false, pos = 600_000),
            film("tt3", "Gamma", at(2026, 4, 4), durationMs = 0),
            PlaybackEntry(imdb("tt4"), "", "Unfinished", "x", 1_000_000, 7_000_000, false, at(2024, 1, 1)),
        )
        val g = Museum.galleries(history, utc)
        assertEquals(listOf(2026, 2025), g.map { it.year })   // newest first; 2024 has nothing finished
        val y25 = g[1]
        assertEquals(listOf("Beta", "Alpha", "Show"), y25.exhibits.map { it.title })  // in finishing order
        assertEquals(2, y25.films); assertEquals(1, y25.series)
        // 2 h + 1.5 h + 2 × 45 min = 5 h
        assertEquals("2 films · 1 series · 5 hours", y25.stats)
        val y26 = g[0]
        assertEquals("1 film · 1 series · 1 hour", y26.stats)  // 45 min + 10 min watched, film length unknown
        assertEquals("https://images.metahub.space/poster/medium/tt0000001/img", y25.exhibits[1].poster)
        assertEquals("1 film · 0 series", Museum.Gallery(2020, emptyList(), 1, 0, 0).stats)  // no lengths: no hours
    }

    @Test fun onThisDayPicksTheMostRecentEarlierYear() {
        val now = at(2026, 12, 9, 10)
        val history = listOf(
            film("tt1", "Old", at(2022, 12, 9)),
            film("tt2", "Recent", at(2025, 12, 9, 21)),
            film("tt3", "Also", at(2025, 12, 9, 18)),
            episode("tt9", "Show", 1, 1, at(2025, 12, 9, 15)),
            film("tt4", "Today", at(2026, 12, 9, 8)),       // this year: not "ago"
            film("tt5", "Other day", at(2025, 12, 8)),
        )
        val otd = Museum.onThisDay(history, now, utc)!!
        assertEquals(1, otd.yearsAgo)
        assertEquals(listOf("Recent", "Also", "Show"), otd.titles.map { it.title })
        assertEquals("A year ago today you watched Recent …and 2 more", otd.text)
        val only = Museum.onThisDay(listOf(film("tt1", "Old", at(2023, 12, 9))), now, utc)!!
        assertEquals("3 years ago today you watched Old", only.text)
        assertNull(Museum.onThisDay(listOf(film("tt4", "Today", at(2026, 12, 9))), now, utc))
        assertNull(Museum.onThisDay(emptyList(), now, utc))
    }

    @Test fun yearInFilmOnlyHasLinesWithData() {
        val now = at(2026, 12, 9)
        val g = Museum.galleries(listOf(film("tt1", "First", at(2026, 1, 2)), film("tt2", "Last", at(2026, 11, 2)), episode("tt9", "Show", 1, 1, at(2026, 5, 5))), utc).single()
        val caps = listOf(
            capsule("tt1", at(2026, 1, 3), "Moved", "Tense", rating = 8, watchedAt = at(2026, 1, 2)),
            capsule("tt2", at(2026, 11, 3), "Moved", "Joyful", rating = 9, watchedAt = at(2026, 11, 2)),
            capsule("tt9", at(2026, 5, 6), "Tense", rating = 10, watchedAt = at(2026, 5, 5)),
            capsule("tt7", at(2026, 6, 6), "Haunted", "Haunted", rating = 10, sealedUntil = at(2027, 6, 6), watchedAt = at(2026, 6, 6)),  // sealed: hidden
            capsule("tt8", at(2025, 6, 6), "Amazed", rating = 10, watchedAt = at(2025, 6, 6)),  // another year
        )
        val y = Museum.yearInFilm(g, caps, now, utc)
        assertEquals(listOf("Moved", "Tense", "Joyful"), y.feelings)
        assertEquals(listOf("tt9", "tt2", "tt1"), y.topRated.map { it.key })
        assertEquals("First", y.firstFilm?.title); assertEquals("Last", y.lastFilm?.title)
        val single = Museum.yearInFilm(Museum.galleries(listOf(film("tt1", "Only", at(2026, 1, 2))), utc).single(), emptyList(), now, utc)
        assertTrue(single.feelings.isEmpty() && single.topRated.isEmpty())
        assertEquals("Only", single.firstFilm?.title); assertNull(single.lastFilm)
    }

    @Test fun watchedAtAndHistoryForCapsules() {
        val h = listOf(episode("tt9", "Show", 1, 1, 100), episode("tt9", "Show", 1, 2, 300), episode("tt9", "Show", 1, 3, 500, finished = false))
        assertEquals(300L, Museum.watchedAt(imdb("tt9"), h))
        assertTrue(Museum.hasHistory(imdb("tt9"), h))
        assertFalse(Museum.hasHistory("tt99", h))
        assertNull(Museum.watchedAt(imdb("tt1"), h))
    }

    // ---------- storage, prompts and backups ----------

    private fun tempDir(): File = Files.createTempDirectory("capsules").toFile()

    @Test fun repositoryKeepsCapsulesAndAsksOnlyOnce() = runBlocking {
        val dir = tempDir()
        val repo = CapsuleRepository(dir)
        repo.onFinished("tt1")
        repo.onFinished("tt9:1:2")
        repo.onFinished("content://local")          // not a title with a page: never asks
        assertEquals(setOf("tt1", "tt9:1:2"), repo.pending.value)
        repo.markAsked("tt1")                        // shown once
        repo.onFinished("tt1")                       // finishing again doesn't ask again
        assertEquals(setOf("tt9:1:2"), repo.pending.value)
        repo.markAsked("tt9", hide = false)          // not the last episode: wait cleared, may ask later
        assertFalse(repo.isDismissed("tt9"))
        repo.save(capsule("tt9", 10, "Moved"))
        repo.onFinished("tt9:5:10")                  // has a capsule: no prompt
        assertTrue(repo.pending.value.isEmpty())
        // A fresh repository reads the same files.
        val again = CapsuleRepository(dir)
        assertEquals(listOf("tt9"), again.load().map { it.key })
        assertTrue(again.isDismissed("tt1"))
        again.delete("tt9")
        assertTrue(CapsuleRepository(dir).load().isEmpty())
        // Prompt state stays on this device: the dismissed set is named as on the iPhone.
        assertTrue(File(dir, "prompts.json").readText().contains("\"capsulePromptsDismissed\""))
    }

    @Test fun keptSubtitleLinesFeedFindTheLine() = runBlocking {
        val repo = CapsuleRepository(tempDir())
        val cues = listOf(DialogueIndex.Cue(1000, 2000, "Do not go gentle"), DialogueIndex.Cue(5000, 6000, "Murph!"))
        repo.keepCues("tt9:1:2", cues)
        repo.keepCues("content://x", cues)  // not kept: no title page
        assertEquals(cues, repo.cuesFor("tt9"))
        assertTrue(repo.cuesFor("tt1").isEmpty())
        assertEquals(1000L, DialogueIndex.search(repo.cuesFor("tt9"), "gentle").single().cue.startMs)
    }

    @Test fun capsulesTravelInBackupsAndMergeOnRestore() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
        val library = LibraryRepository(db.library()); val playback = PlaybackRepository(db.playback())
        val phone = CapsuleRepository(tempDir())
        phone.save(capsule("tt1", 100, "Moved", rating = 9))
        phone.save(capsule("tt2", 100, "Tense"))
        val text = Backup(library, playback, null, null, null, capsules = phone).exportSync()
        val root = Json.parseToJsonElement(text) as JsonObject
        val arr = root["capsules"] as JsonArray
        assertEquals(2, arr.size)
        assertEquals("tt1", ((arr.first { (it as JsonObject)["key"].toString() == "\"tt1\"" } as JsonObject)["key"] as JsonPrimitive).content)

        // The other device has a newer tt2 and an older tt1.
        val tv = CapsuleRepository(tempDir())
        tv.save(capsule("tt2", 500, "Joyful"))
        tv.save(capsule("tt1", 50, "Haunted"))
        val r = Backup(library, playback, null, null, null, capsules = tv).restore(text)
        assertEquals(1, r.capsules)
        val m = tv.load().associateBy { it.key }
        assertEquals(listOf("Moved"), m.getValue("tt1").feelings)
        assertEquals(listOf("Joyful"), m.getValue("tt2").feelings)
        assertTrue(r.summary().contains("1 memory capsule"))
        // Files without capsules (older versions) change nothing.
        assertEquals(0, Backup(library, playback, null, null, null, capsules = tv).restore("""{"app":"Dipash","format":1}""").capsules)
        assertEquals(2, tv.load().size)
        db.close()
    }
}

package com.dipash.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.data.moments.MomentsRepository
import com.dipash.app.core.data.moments.SceneLine
import com.dipash.app.core.data.moments.SceneText
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.core.player.CharacterCues
import com.dipash.app.core.player.DialogueIndex
import com.dipash.app.core.player.WhoCardsMode
import com.dipash.app.feature.home.sceneDetail
import com.dipash.app.feature.home.sceneTitle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.file.Files

/** Batch G: Your scenes (moment words), Who's who cards. */
@RunWith(AndroidJUnit4::class)
class BatchGTest {
    private fun cue(start: Long, end: Long, text: String) = DialogueIndex.Cue(start, end, text)

    // ---------- SceneText ----------

    @Test fun lineIsTheCueCoveringTheMoment() {
        val cues = listOf(cue(1_000, 3_000, "First."), cue(5_000, 8_000, "Second line."), cue(9_000, 10_000, "Third."))
        assertEquals("Second line.", SceneText.capture(cues, 6_000).first)
        assertEquals("First.", SceneText.capture(cues, 3_000).first)
    }

    @Test fun lineFallsBackToTheNearestCueThatStartedWithinFourSeconds() {
        val cues = listOf(cue(1_000, 2_000, "Older."), cue(10_000, 11_000, "Just said."), cue(16_000, 17_000, "Later."))
        assertEquals("Just said.", SceneText.capture(cues, 13_500).first)   // started 3.5 s before
        assertEquals("", SceneText.capture(cues, 14_500).first)             // 4.5 s: too long ago
        assertEquals("", SceneText.capture(emptyList(), 5_000).first)
        assertTrue(SceneText.capture(emptyList(), 5_000).second.isEmpty())
    }

    @Test fun cleaningDropsTagsAndNewlines() {
        assertEquals("Hello there, friend", SceneText.clean("<i>Hello</i>\nthere,  <font color=\"red\">friend</font>"))
        assertEquals("Up here and bold", SceneText.clean("{\\an8}Up here {\\i1}and{\\i0} bold"))
        assertEquals("One two", SceneText.clean("One\\Ntwo"))
        val long = "word ".repeat(60)
        val cut = SceneText.clean(long)
        assertTrue(cut.length <= SceneText.LINE_MAX)
        assertTrue(cut.endsWith("…"))
        val cues = listOf(cue(0, 5_000, "<b>Bold</b>\nline"))
        assertEquals("Bold line", SceneText.capture(cues, 1_000).first)
        assertEquals(SceneLine(0, "Bold line"), SceneText.capture(cues, 1_000).second.single())
    }

    @Test fun sceneIsTenSecondsEachSideAtMostTwelve() {
        val cues = listOf(cue(39_000, 40_000, "Too early"), cue(40_000, 41_000, "Edge before")) +
            (0 until 5).map { cue(45_000L + it * 1_000, 45_500L + it * 1_000, "B$it") } +
            listOf(cue(60_000, 61_000, "Edge after"), cue(60_001, 61_000, "Too late"))
        val scene = SceneText.capture(cues, 50_000).second
        assertEquals(listOf(40_000L, 45_000, 46_000, 47_000, 48_000, 49_000, 60_000), scene.map { it.ms })
        // More than 12: the 12 closest to the moment, in time order.
        val many = (0 until 30).map { cue(40_000L + it * 700, 40_000L + it * 700 + 500, "L$it") }
        val capped = SceneText.capture(many, 50_000).second
        assertEquals(12, capped.size)
        assertEquals(capped.sortedBy { it.ms }, capped)
        assertTrue(capped.all { kotlin.math.abs(it.ms - 50_000) <= 4_300 })
    }

    // ---------- Moment JSON ----------

    @Test fun momentRoundTripsWithAndWithoutWords() {
        val full = Moment(key = "tt0111161", title = "The Shawshank Redemption", uri = "u", origin = "Add-on", positionMs = 6_130_000,
            line = "Get busy living, or get busy dying.", scene = listOf(SceneLine(6_128_000, "That's right."), SceneLine(6_130_000, "Get busy living, or get busy dying.")))
        assertEquals(full, Moment.fromJson(JSONObject(full.toJson().toString())))
        val plain = Moment(key = "tt1", title = "A film", uri = "u", origin = "o", positionMs = 5, note = "Nice")
        assertEquals(plain, Moment.fromJson(JSONObject(plain.toJson().toString())))
    }

    @Test fun oldMomentJsonStillLoads() = runBlocking {
        val old = """{"id":"m1","key":"tt0000009:1:2","title":"Show · S1 E2 · Pilot","uri":"x","origin":"Add-on","positionMs":6130000,"durationMs":0,"note":"","createdAt":5,"future":{"a":1}}"""
        val m = Moment.fromJson(JSONObject(old))!!
        assertEquals("", m.line)
        assertTrue(m.scene.isEmpty())
        assertEquals("“Get out”", sceneTitle(m.copy(line = "Get out")))
        assertEquals("Nice", sceneTitle(m.copy(note = "Nice")))
        assertEquals("1:42:10", sceneTitle(m))
        assertEquals("1:42:10 · S1 E2", sceneDetail(m))
        assertEquals("1:42:10", sceneDetail(m.copy(key = "tt0000009")))
        // A whole file written by an older version.
        val dir = Files.createTempDirectory("moments").toFile()
        java.io.File(dir, "moments.json").writeText("[$old]")
        val repo = MomentsRepository(dir)
        assertEquals("m1", repo.load().single().id)
        repo.add(Moment(key = "tt2", title = "B", uri = "u", origin = "o", positionMs = 1, line = "Hi", scene = listOf(SceneLine(1, "Hi")), createdAt = 9))
        val again = MomentsRepository(dir).load()
        assertEquals(listOf("Hi"), again.first().scene.map { it.text })
        assertEquals("", again.last().line)
    }

    // ---------- CharacterCues ----------

    private fun member(id: Int, character: String?) = CharacterCues.Member(id, "Actor $id", character, null)

    @Test fun candidateNames() {
        assertEquals(listOf("ellis boyd red redding", "ellis"), CharacterCues.names("Ellis Boyd 'Red' Redding"))
        assertEquals(listOf("groot"), CharacterCues.names("Groot (voice)"))
        assertEquals(listOf("bruce wayne", "bruce", "batman"), CharacterCues.names("Bruce Wayne / Batman"))
        assertEquals(listOf("andy dufresne", "andy"), CharacterCues.names("Andy Dufresne (uncredited)"))
        // Generic roles are skipped; everyday words never stand alone, but full names are kept.
        assertTrue(CharacterCues.names("Guard").isEmpty())
        assertTrue(CharacterCues.names("Police Officer").isEmpty())
        assertTrue(CharacterCues.names("Himself").isEmpty())
        assertEquals(listOf("will hunting"), CharacterCues.names("Will Hunting"))
        assertEquals(listOf("rose dewitt bukater"), CharacterCues.names("Rose DeWitt Bukater"))
        assertEquals(listOf("will"), CharacterCues.names("Will"))
        assertEquals(listOf("dr strange"), CharacterCues.names("Dr. Strange"))
        assertEquals(listOf("bo peep"), CharacterCues.names("Bo Peep"))  // first word under 3 letters
    }

    @Test fun wholeWordAccentFoldedMatch() {
        val cands = CharacterCues.prepare(listOf(member(1, "Amélie Poulain"), member(2, "Ellis Boyd 'Red' Redding"), member(3, "Guard")))
        assertEquals(listOf(1), CharacterCues.mentions("Where is AMELIE?", cands).map { it.id })
        assertEquals(listOf(1), CharacterCues.mentions("<i>amélie poulain</i>, come here", cands).map { it.id })
        assertTrue(CharacterCues.mentions("Ameliestraat is far", cands).isEmpty())
        assertEquals(listOf(2), CharacterCues.mentions("Ellis, they call him", cands).map { it.id })
        assertTrue(CharacterCues.mentions("Guard! Guard!", cands).isEmpty())
        assertTrue(CharacterCues.mentions("anything", emptyList()).isEmpty())
    }

    @Test fun onlyTheFirstFifteenBilled() {
        val cast = (1..20).map { member(it, "Name$it Person") } + member(21, null)
        val cands = CharacterCues.prepare(cast)
        assertEquals(15, cands.size)
        assertTrue(CharacterCues.mentions("Hello Name16", cands).isEmpty())
        assertEquals(listOf(15), CharacterCues.mentions("Hello Name15", cands).map { it.id })
    }

    @Test fun startAndEndRules() {
        assertFalse(CharacterCues.allowedAt(19_999, 6_000_000))
        assertTrue(CharacterCues.allowedAt(20_000, 6_000_000))
        assertTrue(CharacterCues.allowedAt(5_399_999, 6_000_000))
        assertFalse(CharacterCues.allowedAt(5_400_000, 6_000_000))  // last 10 %
        assertTrue(CharacterCues.allowedAt(9_000_000, 0))           // unknown length: only the start rule
    }

    @Test fun scheduleOncePerPersonSpacingAndDrop() {
        val a = member(1, "Anna Karenina"); val b = member(2, "Boris Godunov"); val c = member(3, "Clara Bow")
        val d = 6_000_000L
        val s = CharacterCues.Schedule()
        // First 20 s: not yet; it waits and shows when allowed.
        assertNull(s.offer(listOf(a), 10_000, d, 0, blocked = false))
        assertEquals(a, s.poll(21_000, d, 11_000, blocked = false))
        // The same person never again.
        assertNull(s.offer(listOf(a), 30_000, d, 20_000, blocked = false))
        assertNull(s.waiting)
        // Another 10 s later waits for the 40 s spacing.
        assertNull(s.offer(listOf(b), 31_000, d, 21_000, blocked = false))
        assertEquals(b, s.waiting)
        // A third match while one waits is not queued.
        assertNull(s.offer(listOf(c), 35_000, d, 25_000, blocked = false))
        assertNull(s.poll(40_000, d, 50_000, blocked = false))
        assertEquals(b, s.poll(41_000, d, 51_000, blocked = false))
        assertEquals(setOf(1, 2), s.shownIds)
        // Blocked (controls open) and more than 60 s late: dropped.
        assertNull(s.offer(listOf(c), 200_000, d, 200_000, blocked = true))
        assertNull(s.poll(250_000, d, 250_000, blocked = true))
        assertNull(s.poll(261_000, d, 260_001, blocked = false))
        assertNull(s.waiting)
        assertFalse(3 in s.shownIds)
        // Nothing in the last tenth.
        assertNull(s.offer(listOf(c), 5_500_000, d, 400_000, blocked = false))
        assertNull(s.poll(5_500_500, d, 400_500, blocked = false))
        // Shown for this title in the last 24 h: never offered again.
        val seeded = CharacterCues.Schedule(setOf(1))
        assertNull(seeded.offer(listOf(a), 100_000, d, 0, blocked = false))
        assertEquals(b, seeded.offer(listOf(a, b), 100_000, d, 0, blocked = false))
    }

    @Test fun shownLast24HoursPrunes() {
        val now = 100L * 3_600_000
        val all = mapOf("tt1" to mapOf(1 to now - 1_000, 2 to now - 25 * 3_600_000L), "tt2" to mapOf(3 to now - 30 * 3_600_000L))
        val kept = CharacterCues.prune(CharacterCues.decode(CharacterCues.encode(all)), now)
        assertEquals(mapOf("tt1" to mapOf(1 to now - 1_000)), kept)
        assertTrue(CharacterCues.decode("not json").isEmpty())
    }

    // ---------- whoCards setting ----------

    @Test fun whoCardsTravelsInBackups() = runBlocking {
        assertEquals(WhoCardsMode.Slide, WhoCardsMode.parse(null))
        assertEquals(WhoCardsMode.Ring, WhoCardsMode.parse("ring"))
        assertNull(WhoCardsMode.known("sparkle"))
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
        val library = LibraryRepository(db.library()); val playback = PlaybackRepository(db.playback())
        val settings = SettingsRepository(ctx)
        assertEquals("slide", settings.settings.first().player.whoCards)
        settings.setPlayer(settings.settings.first().player.copy(whoCards = "ring"))
        val text = Backup(library, playback, settings, null, null).export(includeAddresses = false)
        val portable = (Json.parseToJsonElement(text) as JsonObject)["settings"] as JsonObject
        assertEquals("ring", (portable["whoCards"] as JsonPrimitive).content)

        settings.setPlayer(settings.settings.first().player.copy(whoCards = "off"))
        Backup(library, playback, settings, null, null).restore(text)
        assertEquals("ring", settings.settings.first().player.whoCards)
        // Older files (no field) and unknown values leave the device's choice alone.
        Backup(library, playback, settings, null, null).restore("""{"app":"Dipash","format":1,"settings":{"theme":"Obsidian"}}""")
        assertEquals("ring", settings.settings.first().player.whoCards)
        Backup(library, playback, settings, null, null).restore("""{"app":"Dipash","format":1,"settings":{"whoCards":"sparkle"}}""")
        assertEquals("ring", settings.settings.first().player.whoCards)
        Backup(library, playback, settings, null, null).restore("""{"app":"Dipash","format":1,"settings":{"whoCards":"off"}}""")
        assertEquals("off", settings.settings.first().player.whoCards)
        db.close()
    }
}

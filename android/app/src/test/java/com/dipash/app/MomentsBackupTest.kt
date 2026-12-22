package com.dipash.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.data.moments.MomentsRepository
import com.dipash.app.core.data.moments.SceneLine
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.sync.Backup
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import com.dipash.app.core.security.MemorySecretStore

/** Key window, Memories 1: saved moments travel in backups and Send my setup, merge on restore, and carry no links. */
@RunWith(AndroidJUnit4::class)
class MomentsBackupTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
    private val dirs = ArrayList<File>()
    @After fun close() { db.close(); dirs.forEach { it.deleteRecursively() } }

    private fun repo() = MomentsRepository(File(ctx.cacheDir, "m${System.nanoTime()}").also { dirs += it })
    private fun backup(m: MomentsRepository) = Backup(LibraryRepository(db.library()), PlaybackRepository(db.playback()), null, null, null, moments = m)
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(30_000) { (it % 251).toByte() }

    private val heat = Moment(key = "tt0113277", title = "Heat", uri = "https://debrid.example/dl/TOKEN123/heat.mkv", origin = "Torrentio",
        positionMs = 5_400_000, durationMs = 10_200_000, note = "The diner", line = "I do what I do best.", year = "1995",
        release = "Heat.1995.1080p.BluRay", scene = listOf(SceneLine(5_395_000, "You know,"), SceneLine(5_400_000, "I do what I do best.")))
    private val dark = Moment(key = "tt5753856:1:2", title = "Dark · S1 E2 · Lies", uri = "magnet:?xt=urn:btih:abc", origin = "Comet", positionMs = 600_000)
    private val local = Moment(key = "content://media/video/7?token=SECRET", title = "Home video", uri = "content://media/video/7?token=SECRET", origin = "Local file", positionMs = 1_000)

    @Test fun momentsTravelWithEverythingButTheirLinks() = runBlocking {
        val here = repo()
        listOf(heat, dark, local).forEach { here.add(it) }
        here.picture(heat.id).writeBytes(jpeg)
        val text = backup(here).export(includeAddresses = false, pictureBudget = Long.MAX_VALUE)
        // No stream link, add-on name, magnet, or moment of a local file (its address can carry a key).
        listOf("TOKEN123", "debrid.example", "magnet:", "Torrentio", "Comet", "content://", "SECRET").forEach { assertFalse(it, text.contains(it)) }
        val moments = JSONObject(text).getJSONArray("moments")
        assertEquals(2, moments.length())

        val there = repo()
        val r = backup(there).restore(text)
        assertEquals(2, r.moments)
        assertTrue(r.summary().contains("2 saved moments"))
        val back = there.load().first { it.id == heat.id }
        assertEquals(listOf("Heat", "The diner", "I do what I do best.", "1995", "Heat.1995.1080p.BluRay"), listOf(back.title, back.note, back.line, back.year, back.release))
        assertEquals(heat.positionMs, back.positionMs); assertEquals(heat.scene, back.scene)
        assertEquals("", back.uri) // played again from its title
        assertTrue(there.picture(heat.id).readBytes().contentEquals(jpeg))
        assertFalse(there.picture(dark.id).exists())
    }

    @Test fun restoringMergesAndNeverRemovesOrDuplicates() = runBlocking {
        val here = repo(); here.add(heat); here.add(dark)
        val text = backup(here).export(includeAddresses = false)
        val there = repo()
        val mine = Moment(key = "tt0110912", title = "Pulp Fiction", uri = "", origin = "x", positionMs = 42_000, note = "Mine")
        there.add(mine)
        // The same Heat moment saved separately on this device (another id, one second away) with its own note.
        there.add(heat.copy(id = "local-heat", positionMs = heat.positionMs + 1_000, note = "Kept"))
        assertEquals(1, backup(there).restore(text).moments) // only Dark is new
        assertEquals(0, backup(there).restore(text).moments) // a second restore adds nothing
        val all = there.load()
        assertEquals(setOf("Pulp Fiction", "Heat", "Dark · S1 E2 · Lies"), all.map { it.title }.toSet())
        assertEquals(3, all.size)
        assertEquals("Kept", all.first { it.title == "Heat" }.note)
    }

    @Test fun oldBackupsAndDamagedEntriesStillRestore() = runBlocking {
        val there = repo()
        // An older backup has no "moments" at all.
        val old = """{"app":"Dipash","format":1,"library":[],"history":[{"key":"tt0113277","title":"Heat","positionMs":1,"durationMs":2,"finished":false,"updatedAt":3}]}"""
        val r = backup(there).restore(old)
        assertEquals(1, r.history); assertEquals(0, r.moments); assertTrue(there.load().isEmpty())
        // A damaged picture, a broken entry and one with a local address: the good moment still comes.
        val good = JSONObject(heat.toJson().toString()).put("picture", "!!!not base64!!!")
        val notJpeg = JSONObject(dark.toJson().toString()).put("picture", java.util.Base64.getEncoder().encodeToString("<html>".toByteArray()))
        val bad = """{"id":"x","title":"No key or position"}"""
        val file = """{"app":"Dipash","format":1,"moments":[$good,$bad,${local.toJson()},$notJpeg,42]}"""
        assertEquals(2, backup(there).restore(file).moments)
        assertFalse(there.picture(heat.id).exists()); assertFalse(there.picture(dark.id).exists())
    }

    @Test fun picturesAreOptionalAndTheirSizeIsKnown() = runBlocking {
        val here = repo(); here.add(heat); here.add(dark); here.add(local)
        here.picture(heat.id).writeBytes(jpeg); here.picture(local.id).writeBytes(jpeg) // the local one never travels
        val b = backup(here)
        assertEquals(jpeg.size.toLong(), b.momentPictureBytes())
        val without = b.export(includeAddresses = false)
        assertFalse(without.contains("\"picture\""))
        val with = b.export(includeAddresses = false, pictureBudget = Long.MAX_VALUE)
        assertTrue(with.length - without.length in jpeg.size..jpeg.size * 2)
        // The sync file never carries moments; the Vault's copy doesn't either.
        assertFalse(b.exportSync().contains("\"moments\""))
        assertNull(JSONObject(b.export(true, true, includeMoments = false)).optJSONArray("moments"))
        assertEquals("40 KB", com.dipash.app.feature.settings.backupSize(40_000)); assertEquals("1.2 MB", com.dipash.app.feature.settings.backupSize(1_234_567))
    }

    /** Key window: an id from a file is used in a file name; "../" or "/" must never write or delete outside the folder. */
    @Test fun idsFromAFileCanNotReachOutsideTheMomentsFolder() = runBlocking {
        val there = repo()
        val dir = there.picture("x").parentFile!!.canonicalFile
        val outside = File(dir.parentFile, "victim.jpg").apply { writeBytes(jpeg) }
        val pic = java.util.Base64.getEncoder().encodeToString(jpeg)
        val evil = listOf("../victim", "../../etc/x", "/tmp/abs", "a/b", "ok-id-1").mapIndexed { i, id ->
            JSONObject(heat.copy(id = id, positionMs = 1_000_000L * (i + 1)).toJson().toString()).put("picture", pic)
        }
        assertEquals(5, backup(there).restore("""{"app":"Dipash","format":1,"moments":$evil}""").moments)
        val all = there.load()
        assertTrue(all.any { it.id == "ok-id-1" })
        all.filter { it.id != "ok-id-1" }.forEach { m ->
            assertFalse(m.id.contains('/') || m.id.contains(".."))
            assertEquals(dir, there.picture(m.id).canonicalFile.parentFile)
            assertTrue(there.picture(m.id).exists())
        }
        // Even asked directly, picture() stays inside, so delete() can't remove a file elsewhere.
        listOf("../victim", "/tmp/abs", "..").forEach { assertEquals(dir, there.picture(it).canonicalFile.parentFile) }
        there.delete("../victim")
        assertTrue(outside.readBytes().contentEquals(jpeg))
        outside.delete(); Unit
    }

    /** Key window: 200 moments with pictures (about 8 MB) restore fully; a file over the cap gets a clear message. */
    @Test fun aLargeBackupRestoresAndAnOversizedFileIsRefusedClearly() = runBlocking {
        val here = repo()
        repeat(200) { i -> val m = here.add(heat.copy(id = "m-$i", key = "tt${1000000 + i}", positionMs = i * 10_000L)); here.picture(m.id).writeBytes(jpeg) }
        val text = backup(here).export(includeAddresses = false, pictureBudget = Long.MAX_VALUE)
        assertTrue(text.length > 7_500_000)
        val read = Backup.read(java.io.ByteArrayInputStream(text.toByteArray()))
        val there = repo()
        assertEquals(200, backup(there).restore(read).moments)
        assertEquals(200, (0 until 200).count { there.picture("m-$it").exists() })
        val huge = object : java.io.InputStream() { var n = 0L; override fun read() = if (n++ <= Backup.MAX_FILE) 'a'.code else -1 }
        val e = runCatching { Backup.read(huge) }.exceptionOrNull()
        assertTrue(e?.message.orEmpty().contains("too large to be a Dipash backup"))
    }

    @Test fun theBackupDialogSaysWhatIsLeftOut() = runBlocking {
        val here = repo(); here.add(heat); here.add(local); here.add(local.copy(id = "l2", key = "http://playlist/x", positionMs = 9_000))
        assertEquals(2, backup(here).momentsLeftOut())
        assertEquals("2 moments from your own files or playlists can't be included: their addresses can contain your keys.", com.dipash.app.feature.settings.momentsLeftOutText(2))
        assertTrue(com.dipash.app.feature.settings.momentsLeftOutText(1).startsWith("1 moment from"))
    }

    @Test fun sendMySetupCarriesMomentsAndPicturesWithinABudget() = runBlocking {
        val here = repo(); here.add(heat); here.picture(heat.id).writeBytes(jpeg)
        val setup = com.dipash.app.core.data.sync.SetupBundle(MemorySecretStore()) { backup(here) }
        val text = setup.export()
        assertTrue(JSONObject(text).getJSONArray("moments").getJSONObject(0).has("picture"))
        val there = repo()
        com.dipash.app.core.data.sync.SetupBundle(MemorySecretStore()) { backup(there) }.apply(text)
        assertEquals("The diner", there.load().single().note)
        assertTrue(there.picture(heat.id).exists())
    }
}

package com.dipash.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.moments.Moment
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.components.LocalSafeStory
import com.dipash.app.core.design.components.LocalTv
import com.dipash.app.feature.memories.MomentCardSheetContent
import com.dipash.app.feature.memories.MomentCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onRoot

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MomentCardShareTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    private val film = Moment(id = "m1", key = "tt0000001", title = "A Quiet Harbour", uri = "https://debrid.example/dl/SECRETTOKEN/A.Quiet.Harbour.2023.2160p.mkv",
        origin = "Torrentio", positionMs = 5_464_000, note = "The pier at dusk", line = "I keep thinking about that summer.", release = "A.Quiet.Harbour.2023.2160p.WEB-DL")
    private val episode = Moment(id = "m2", key = "tt0000002:1:10", title = "Twelve Gates · S1 E10 · The Crossing", uri = "https://x/y", origin = "Add-on", positionMs = 2_493_000, line = "Most of life is letting go.")

    // ---------- what's on a card ----------

    @Test fun aCardCarriesOnlyTheWordsTheUserKeeps() {
        val d = MomentCards.data(film, safeStory = false, withWords = true)
        assertEquals("A Quiet Harbour", d.title); assertEquals("1:31:04", d.time)
        assertEquals("I keep thinking about that summer.", d.line); assertEquals("The pier at dusk", d.note)
        val text = d.toString()
        listOf("SECRETTOKEN", "debrid", "mkv", "2160p", "WEB-DL", "Torrentio").forEach { assertFalse("no $it on a card", text.contains(it)) }
        val off = MomentCards.data(film, safeStory = false, withWords = false)
        assertNull(off.line); assertNull(off.note)
        assertEquals("S1 E10 · The Crossing", MomentCards.data(episode, false, true).episode)
        assertEquals("41:33", MomentCards.data(episode, false, true).time)
    }

    @Test fun safeStoryModeHidesTheEpisodeNameAndStartsWithoutWords() {
        assertFalse(MomentCards.wordsByDefault(episode, safeStory = true))
        assertTrue(MomentCards.wordsByDefault(episode, safeStory = false))
        assertTrue("a film has no later episodes to spoil", MomentCards.wordsByDefault(film, safeStory = true))
        assertEquals("S1 E10", MomentCards.data(episode, safeStory = true, withWords = false).episode)
    }

    // ---------- the file and the share ----------

    private fun bitmap(w: Int = 720, h: Int = 1280) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(20, 20, 30)) }

    @Test fun theFileIsAPlainPngWithAFixedNameAndNoText() {
        MomentCards.cleanUp(ctx, all = true)
        File(MomentCards.dir(ctx).also { it.mkdirs() }, "old-card.png").writeText("x")
        val f = MomentCards.save(ctx, bitmap())
        assertEquals(MomentCards.FILE, f.name)
        assertEquals("the last card replaces older ones", listOf(MomentCards.FILE), MomentCards.dir(ctx).list()!!.toList())
        val bytes = f.readBytes()
        assertTrue(bytes.take(8) == listOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).map { it.toByte() })
        val ascii = String(bytes, Charsets.ISO_8859_1)
        listOf("tEXt", "iTXt", "zTXt", "eXIf").forEach { assertFalse("no $it chunk", ascii.contains(it)) }
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, o)
        assertEquals(1080, o.outWidth); assertEquals(1920, o.outHeight)
    }

    @Test fun oldCardsAreCleanedUp() {
        val f = MomentCards.save(ctx, bitmap())
        MomentCards.cleanUp(ctx, now = f.lastModified() + 10_000)
        assertTrue(f.exists())
        MomentCards.cleanUp(ctx, now = f.lastModified() + MomentCards.KEEP_MS + 1)
        assertFalse(f.exists())
    }

    @Test fun theShareIsThePictureAloneWithATemporaryReadGrant() {
        val f = MomentCards.save(ctx, bitmap())
        val chooser = MomentCards.shareIntent(ctx, f)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action); assertEquals("image/png", send.type)
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme); assertEquals("${ctx.packageName}.frames", uri.authority)
        assertTrue(uri.toString().endsWith("/" + MomentCards.FILE))
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertNull("no text with the picture", send.getStringExtra(Intent.EXTRA_TEXT))
        assertNull(send.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(uri, send.clipData!!.getItemAt(0).uri)
    }

    // ---------- the sheet ----------

    private fun frame(): File = File(ctx.cacheDir, "frame-test.jpg").also { f ->
        f.outputStream().use { bitmap(480, 270).apply { eraseColor(android.graphics.Color.rgb(200, 120, 60)) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    @Test fun phoneShowsAPreviewAndSharesOnlyWhenShareIsTapped() {
        val shared = mutableListOf<File>()
        compose.setContent { DipashTheme { MomentCardSheetContent(film, frame(), {}, poster = null, canShare = true, onShare = { shared += it }) } }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("momentCard").assertExists() }.isSuccess }
        compose.waitForIdle()
        assertTrue("nothing leaves before Share", shared.isEmpty())
        compose.onNodeWithTag("shape:Square").performClick()
        compose.onNodeWithTag("cardWords").assertIsOn().performClick().assertIsOff()
        compose.onNodeWithText("I keep thinking about that summer.", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("cardShare").performClick()
        compose.waitUntil(5_000) { shared.isNotEmpty() }
        assertEquals(MomentCards.FILE, shared.single().name)
        shared.single().copyTo(File("build/outputs/roborazzi/memories_card_shared_square.png"), overwrite = true)
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(shared.single().path, o)
        assertEquals("the square card", o.outWidth, o.outHeight)
    }

    @Test fun tvShowsTheCardWithNoShareButton() {
        compose.setContent { DipashTheme(tv = true) { CompositionLocalProvider(LocalTv provides true) { MomentCardSheetContent(film, null, {}, poster = null, canShare = true) } } }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("momentCard").assertExists() }.isSuccess }
        compose.onNodeWithTag("cardShare").assertDoesNotExist()
        compose.onNodeWithText("Close").assertExists()
    }

    @Test fun withNothingToShareToThereIsNoShareButton() {
        compose.setContent { DipashTheme { MomentCardSheetContent(film, null, {}, poster = null, canShare = false) } }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("momentCard").assertExists() }.isSuccess }
        compose.onNodeWithTag("cardShare").assertDoesNotExist()
    }

    @Test fun withoutAFrameOrPosterTheTimeIsThePicture() {
        compose.setContent { DipashTheme { MomentCardSheetContent(film, File(ctx.cacheDir, "missing.jpg"), {}, poster = null, canShare = true) } }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("momentCard").assertExists() }.isSuccess }
        compose.onNodeWithText("1:31:04").assertExists()
    }

    @Test fun safeStoryCardStartsWithoutWordsOrEpisodeName() {
        compose.setContent { DipashTheme { CompositionLocalProvider(LocalSafeStory provides true) { MomentCardSheetContent(episode, null, {}, poster = null, canShare = true) } } }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("momentCard").assertExists() }.isSuccess }
        compose.onNodeWithTag("cardWords").assertIsOff()
        compose.onNodeWithText("The Crossing", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Most of life", substring = true).assertDoesNotExist()
    }

    // ---------- previews ----------

    private fun sheetShot(name: String, m: Moment, frame: File?, tv: Boolean = false, safe: Boolean = false, journal: Boolean = false) {
        compose.setContent {
            DipashTheme(tv = tv, journal = journal, journalPalette = com.dipash.app.core.data.settings.JournalPalette.Paper) {
                CompositionLocalProvider(LocalTv provides tv, LocalSafeStory provides safe) { MomentCardSheetContent(m, frame, {}, poster = null, canShare = true) }
            }
        }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("momentCard").assertExists() }.isSuccess }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/memories_sheet_$name.png")
    }

    @org.robolectric.annotation.Config(qualifiers = "w411dp-h860dp-xhdpi") @Test fun sheetPhoneTall() = sheetShot("phone_tall", film, frame())
    @org.robolectric.annotation.Config(qualifiers = "w411dp-h860dp-xhdpi") @Test fun sheetPhoneNoPicture() = sheetShot("phone_nopicture_journal", episode, null, journal = true)
    @org.robolectric.annotation.Config(qualifiers = "w411dp-h860dp-xhdpi") @Test fun sheetPhoneSafeStory() = sheetShot("phone_safestory", episode, frame(), safe = true)
    @org.robolectric.annotation.Config(qualifiers = "w960dp-h540dp-mdpi") @Test fun sheetTv() = sheetShot("tv", film, frame(), tv = true)

    // ---------- review round 2 ----------

    @Test fun fileNamesBecomeReadableTitles() {
        assertEquals("Some Film" to "2023", MomentCards.readable("Some.Film.2023.2160p.WEB-DL.mkv"))
        assertEquals("My Holiday Video" to null, MomentCards.readable("/storage/emulated/0/Movies/My_Holiday_Video.mp4"))
        assertEquals("Film Name" to "2019", MomentCards.readable("[YTS] Film Name (2019) [1080p].mkv"))
        assertEquals("Show" to null, MomentCards.readable("Show.S01E02.1080p.x265.mkv"))
        assertEquals("1917" to null, MomentCards.readable("1917.mkv"))
        assertEquals("A moment" to null, MomentCards.readable(".mkv"))
        val own = Moment(id = "f1", key = "file:///storage/emulated/0/Download/Some.Film.2023.2160p.WEB-DL.mkv", title = "Some.Film.2023.2160p.WEB-DL.mkv",
            uri = "file:///storage/emulated/0/Download/Some.Film.2023.2160p.WEB-DL.mkv", origin = "Local file", positionMs = 61_000)
        val d = MomentCards.data(own, safeStory = false, withWords = true)
        assertEquals("Some Film", d.title); assertEquals("2023", d.year)
        listOf("mkv", "2160p", "WEB", "Download", "storage", ".").forEach { assertFalse("no $it in ${d.title}", d.title.contains(it)) }
    }

    @Test fun theYearComesFromWhatThePhoneAlreadyKnows() {
        assertEquals("2023", MomentCards.data(film.copy(year = "2023"), false, true).year)
        assertEquals("2021", MomentCards.data(film, false, true, knownYear = "2021").year)
        assertNull(MomentCards.data(film, false, true).year)
    }

    @Test fun aFailedShareSaysSo() {
        compose.setContent { DipashTheme { MomentCardSheetContent(film, null, {}, poster = null, canShare = true, onShare = { throw android.content.ActivityNotFoundException("none") }) } }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("momentCard").assertExists() }.isSuccess }
        compose.onNodeWithTag("cardFailed").assertDoesNotExist()
        compose.onNodeWithTag("cardShare").performClick()
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("cardFailed").assertExists() }.isSuccess }
        compose.onNodeWithText("Couldn't make the card. Try again.").assertExists()
    }

    private fun exported(square: Boolean): Bitmap {
        val shared = mutableListOf<File>()
        compose.setContent { DipashTheme { MomentCardSheetContent(film, frame(), {}, poster = null, canShare = true, onShare = { shared += it }) } }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("momentCard").assertExists() }.isSuccess }
        if (square) compose.onNodeWithTag("shape:Square").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("cardShare").performClick()
        compose.waitUntil(5_000) { shared.isNotEmpty() }
        return android.graphics.BitmapFactory.decodeFile(shared.single().path)
    }

    private fun close(a: Int, b: Int) = listOf(16, 8, 0).all { sh -> kotlin.math.abs((a shr sh and 0xFF) - (b shr sh and 0xFF)) <= 12 }

    private fun assertCleanEdges(b: Bitmap) {
        // The outermost pixels match the card just inside them: no sliver of the sheet along any edge.
        for (x in listOf(40, b.width / 2, b.width - 40)) {
            assertTrue("top edge at $x", close(b.getPixel(x, 0), b.getPixel(x, 4)))
            assertTrue("bottom edge at $x", close(b.getPixel(x, b.height - 1), b.getPixel(x, b.height - 5)))
        }
        for (y in listOf(40, b.height / 2, b.height - 40)) {
            assertTrue("left edge at $y", close(b.getPixel(0, y), b.getPixel(4, y)))
            assertTrue("right edge at $y", close(b.getPixel(b.width - 1, y), b.getPixel(b.width - 5, y)))
        }
    }

    @Test fun theTallFileHasCleanEdges() = assertCleanEdges(exported(square = false).also { assertEquals(1920, it.height) })
    @Test fun theSquareFileHasCleanEdges() = assertCleanEdges(exported(square = true).also { assertEquals(1080, it.height) })
}

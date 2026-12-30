package com.dipash.app

import android.content.Context
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.FirstStart
import com.dipash.app.core.data.settings.LookMirror
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.LocalJournal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Cinema Journal on for new installs (phones and tablets); updaters, TVs, restores and the first frame unchanged. */
@RunWith(AndroidJUnit4::class)
class NewInstallJournalTest {
    @get:Rule val compose = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val tmp: File = Files.createTempDirectory("newinstall").toFile()
    private val jobs = mutableListOf<Job>()

    @After fun tearDown() {
        runBlocking { jobs.forEach { it.cancelAndJoin() } }
        tmp.deleteRecursively()
        ctx.getSharedPreferences("dipash_look", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** A settings store in its own file; [name] again after [close] is the same store after a restart. */
    private fun store(name: String = "settings"): DataStore<Preferences> {
        val job = Job().also { jobs += it }
        return PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(tmp, "$name.preferences_pb") }
    }
    private fun close() = runBlocking { jobs.forEach { it.cancelAndJoin() }; jobs.clear() }

    private val phoneNew = FirstStart(isTv = { false }, usedBefore = { false })
    private val tvNew = FirstStart(isTv = { true }, usedBefore = { false })
    private val journalKey = booleanPreferencesKey("journal_design")

    private fun repo(s: DataStore<Preferences>, fs: FirstStart = phoneNew) = SettingsRepository(ctx, fs, s)

    @Test fun newInstallStartsWithTheJournal() = runBlocking {
        val s = store()
        assertTrue(repo(s).settings.first().journal)
        assertEquals("written down, not a default", true, s.data.first()[journalKey])
    }

    @Test fun anUpdateWithTheKeyMissingStaysClassic() = runBlocking {
        // Someone who changed another setting and never touched the switch.
        val s = store()
        s.edit { it[stringPreferencesKey("theme")] = "Midnight" }
        assertFalse(repo(s).settings.first().journal)
        assertNull("nothing written for the Journal", s.data.first()[journalKey])
    }

    @Test fun anUpdateWithNoSettingsAtAllStaysClassic() = runBlocking {
        // Never changed a setting: the look copy (or the library after an update) gives the earlier install away.
        val s = store()
        assertFalse(repo(s, FirstStart(isTv = { false }, usedBefore = { true })).settings.first().journal)
        close()
        // And the answer is kept: asked again with no signs, it's still not a new install.
        assertFalse(repo(store(), phoneNew).settings.first().journal)
    }

    @Test fun anUpdateWithTheJournalOnOrOffIsUnchanged() = runBlocking {
        val on = store("on"); on.edit { it[journalKey] = true }
        val off = store("off"); off.edit { it[journalKey] = false }
        assertTrue(repo(on).settings.first().journal)
        assertFalse(repo(off).settings.first().journal)
    }

    @Test fun turnedOffOnANewInstallStaysOffAfterARestart() = runBlocking {
        val r = repo(store())
        assertTrue(r.settings.first().journal)
        r.setJournal(false)
        assertFalse(r.settings.first().journal)
        close()
        // A restart (and an update) reads the same file again; the signs of a new install don't matter any more.
        assertFalse(repo(store(), phoneNew).settings.first().journal)
    }

    @Test fun aNewTvIsUnchanged() = runBlocking {
        val s = store()
        assertFalse(repo(s, tvNew).settings.first().journal)
        assertNull(s.data.first()[journalKey])
    }

    @Test fun aRestoreWithoutTheJournalKeyDoesNotTurnItOn() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ctx, DipashDatabase::class.java).allowMainThreadQueries().build()
        try {
            // A file from a phone with the Journal on: the Journal stays on that device (it never travels).
            val fromJournalPhone = store("from"); fromJournalPhone.edit { it[journalKey] = true; it[stringPreferencesKey("theme")] = "Lumiere" }
            val file = Backup(LibraryRepository(db.library()), PlaybackRepository(db.playback()), repo(fromJournalPhone), null, null).export(includeAddresses = false)
            assertFalse("the Journal isn't in the file", file.contains("journal", ignoreCase = true))
            // An updater who never touched the switch (key missing): still classic after the restore.
            val updater = store("updater"); updater.edit { it[stringPreferencesKey("accent")] = "Signature" }
            val u = repo(updater)
            Backup(LibraryRepository(db.library()), PlaybackRepository(db.playback()), u, null, null).restore(file)
            assertFalse(u.settings.first().journal)
            assertNull(updater.data.first()[journalKey])
            // A new install that turned it off: still off.
            val turnedOff = repo(store("off")); turnedOff.settings.first(); turnedOff.setJournal(false)
            Backup(LibraryRepository(db.library()), PlaybackRepository(db.playback()), turnedOff, null, null).restore(file)
            assertFalse(turnedOff.settings.first().journal)
        } finally { db.close() }
    }

    @Test fun theFirstDrawnFrameOnANewInstallIsTheJournal() {
        val r = repo(store())
        val frames = mutableListOf<Boolean>()
        compose.setContent {
            // As MainActivity: nothing copied yet, so the first look is null.
            FirstLookGate(LookMirror.initialOrNull(ctx), r.settings) { s ->
                DipashTheme(s.themeMode, s.accent, journal = s.journal, journalPalette = s.journalPalette, look = s.look) {
                    val journal = LocalJournal.current
                    SideEffect { frames += journal }
                }
            }
        }
        compose.waitUntil(5_000) { frames.isNotEmpty() }
        compose.waitForIdle()
        assertTrue("every frame drawn is the Journal: $frames", frames.all { it })
    }

    @Test fun aKnownLookDrawsAtOnce() {
        // Everyone else: the look copy draws the first frame straight away, as before.
        LookMirror.remember(ctx, AppSettings(journal = false))
        val first = LookMirror.initialOrNull(ctx)
        assertEquals(false, first?.journal)
        val frames = mutableListOf<Boolean>()
        compose.mainClock.autoAdvance = false
        compose.setContent { FirstLookGate(first, kotlinx.coroutines.flow.emptyFlow()) { s -> SideEffect { frames += s.journal } } }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(listOf(false), frames)
    }

    @Test fun theDeviceSignsOfAnEarlierInstall() {
        assertNull("nothing copied yet", LookMirror.initialOrNull(ctx))
        val fs = FirstStart.of(ctx)
        assertFalse("a phone", fs.isTv())
        assertFalse("a fresh install with nothing on it", fs.usedBefore())
        LookMirror.remember(ctx, AppSettings())
        assertTrue("the look copy from an earlier start", fs.usedBefore())
        assertTrue(LookMirror.hasAny(ctx))
    }

    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    @Test fun aTvIsSeenAsATv() = assertTrue(FirstStart.of(ctx).isTv())
}

package com.dipash.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.core.data.sync.Dropbox
import com.dipash.app.core.data.sync.PortableSecrets
import com.dipash.app.core.data.sync.SetupBundle
import com.dipash.app.core.data.sync.SyncFile
import com.dipash.app.core.data.sync.Vault
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.security.MemorySecretStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Release220Test {
    private fun repos(): Pair<LibraryRepository, PlaybackRepository> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DipashDatabase::class.java).allowMainThreadQueries().build()
        return LibraryRepository(db.library()) to PlaybackRepository(db.playback())
    }

    private fun backup(): Backup { val (l, p) = repos(); return Backup(l, p, null, null, null) }

    @Test fun setupBundleCarriesKeysAndLibraryButNotThisDevicesPairing() = runBlocking {
        val (libA, pbA) = repos()
        val a = MemorySecretStore().apply {
            put("tb_key", "tb-secret"); put("rd_access", "rd-secret"); put("tmdb_key", "tmdb-secret"); put("jf_token", "jf")
            put("syncfile_url", "https://dav.example/Dipash/"); put("syncfile_phrase", "long passphrase")
            put("connect_peers", "[]"); put("unrelated", "x")
        }
        libA.toggleWatchlist(Title("tt0133093", TitleType.Movie, "The Matrix"))
        val text = SetupBundle(a) { Backup(libA, pbA, null, null, null) }.export()
        assertFalse(text.contains("connect_peers")); assertFalse(text.contains("unrelated"))

        val (libB, pbB) = repos()
        val b = MemorySecretStore().apply { put("connect_peers", "mine") }
        val summary = SetupBundle(b) { Backup(libB, pbB, null, null, null) }.apply(text)
        assertTrue(summary, summary.contains("keys and logins"))
        assertEquals("tb-secret", b.get("tb_key")); assertEquals("rd-secret", b.get("rd_access")); assertEquals("jf", b.get("jf_token"))
        assertEquals("long passphrase", b.get("syncfile_phrase"))
        assertEquals("mine", b.get("connect_peers"))
        assertNull(b.get("unrelated"))
        assertEquals(listOf("tt0133093"), libB.watchlist.first().map { it.id })
    }

    @Test fun setupOnlyKeysNeverEnterTheVault() {
        assertTrue(PortableSecrets.setupOnly.none { it in PortableSecrets.vault })
        assertFalse("connect_peers" in PortableSecrets.vault)
        assertFalse("id" in PortableSecrets.vault)
    }

    @Test fun vaultFirstSyncKeepsLocalAndAddsRemoteThenNewestWins() = runBlocking {
        var now = 1_000L
        val a = MemorySecretStore().apply { put("tb_key", "A-tb"); put("tmdb_key", "A-tmdb") }
        val va = Vault(a, ::backup) { now }
        val first = va.step(null)
        assertEquals(1_000L, (first.out["at"] as kotlinx.serialization.json.JsonPrimitive).content.toLong())

        // A new device with only its own MDBList key: it gets A's keys and keeps its own.
        now = 2_000L
        val b = MemorySecretStore().apply { put("mdblist_key", "B-mdb") }
        val vb = Vault(b, ::backup) { now }
        val stepB = vb.step(first.out)
        assertTrue(stepB.keysChanged)
        assertEquals("A-tb", b.get("tb_key")); assertEquals("B-mdb", b.get("mdblist_key"))

        // A syncs again: B's set is newer, so A gets the MDBList key too.
        now = 3_000L
        val again = va.step(stepB.out)
        assertTrue(again.keysChanged)
        assertEquals("B-mdb", a.get("mdblist_key"))

        // A removes TMDB and changes TorBox; B, unchanged, takes it all, the removal included.
        now = 4_000L
        a.remove("tmdb_key"); a.put("tb_key", "A-tb-2")
        val changed = va.step(again.out)
        assertFalse(changed.applied)
        now = 5_000L
        vb.step(changed.out)
        assertEquals("A-tb-2", b.get("tb_key")); assertNull(b.get("tmdb_key"))

        // Nothing changed anywhere: nothing applied.
        assertFalse(vb.step(changed.out).applied)
    }

    @Test fun syncFileCarriesTheVaultOnlyWhenKeysAreIncluded() = runBlocking {
        val server = MockWebServer()
        var stored: ByteArray? = null
        var etag = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse = when (r.method) {
                "GET" -> stored?.let { MockResponse().setBody(Buffer().write(it)).setHeader("ETag", "\"$etag\"") } ?: MockResponse().setResponseCode(404)
                "PUT" -> { stored = r.body.readByteArray(); etag++; MockResponse().setResponseCode(201) }
                else -> MockResponse().setResponseCode(405)
            }
        }
        server.start()
        val folder = server.url("/dav/Dipash").toString()
        val phrase = "long passphrase"
        fun content() = Json.parseToJsonElement(SyncFile.decrypt(stored!!, phrase)).jsonObject

        val a = MemorySecretStore().apply { put("tb_key", "A-tb") }
        val fileA = SyncFile(OkHttpClient(), a, ::backup)
        fileA.setUp(folder, "", "", phrase, keys = false)
        assertNull(content()["vault"])
        fileA.setKeys(true)
        val vault = content()["vault"] as JsonObject
        assertTrue(vault.toString().contains("A-tb"))
        // The folder's own password and the passphrase never go into the file.
        assertFalse(String(SyncFile.decrypt(stored!!, phrase).toByteArray()).contains(phrase))

        // A device without "Include keys" keeps the vault in the file untouched.
        val c = MemorySecretStore()
        SyncFile(OkHttpClient(), c, ::backup).setUp(folder, "", "", phrase, keys = false)
        assertNull(c.get("tb_key"))
        assertEquals(vault, content()["vault"])

        // A new device with keys on gets them, and is told to restart.
        val b = MemorySecretStore()
        val fileB = SyncFile(OkHttpClient(), b, ::backup)
        val note = fileB.setUp(folder, "", "", phrase, keys = true)
        assertEquals("A-tb", b.get("tb_key"))
        assertTrue(note, note.contains("restart"))
        assertTrue(fileB.restartNeeded.value)
        server.shutdown()
    }

    @Test fun dropboxSignInUsesPkceWithoutRedirect() {
        val s = Dropbox(OkHttpClient(), MemorySecretStore()).start(" abc123 ")
        val url = s.url.toHttpUrl()
        assertEquals("www.dropbox.com", url.host)
        assertEquals("abc123", url.queryParameter("client_id"))
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        assertEquals("offline", url.queryParameter("token_access_type"))
        assertNull(url.queryParameter("redirect_uri"))
        val expected = android.util.Base64.encodeToString(
            java.security.MessageDigest.getInstance("SHA-256").digest(s.verifier.toByteArray()),
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING,
        )
        assertEquals(expected, url.queryParameter("code_challenge"))
        assertTrue(s.verifier.length in 43..128)
    }

    @Test fun backupStillNeverWritesKeys() = runBlocking {
        val text = backup().export(includeAddresses = true)
        assertFalse(text.contains("secrets"))
    }
}

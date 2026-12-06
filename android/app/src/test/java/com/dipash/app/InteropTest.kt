package com.dipash.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.connect.ConnectClient
import com.dipash.app.core.connect.ConnectHandler
import com.dipash.app.core.connect.ConnectIdentity
import com.dipash.app.core.connect.ConnectServer
import com.dipash.app.core.connect.PairedPeer
import com.dipash.app.core.connect.PairingState
import com.dipash.app.core.connect.PeerStore
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.data.sync.Backup
import com.dipash.app.core.data.sync.SetupBundle
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.security.MemorySecretStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress

/**
 * Dipash for Android's real Connect code against the iPhone's (run on Linux): set DIPASH_INTEROP_DIR and start the
 * iOS CoreTests with "interop <dir>" at the same time. Skipped otherwise.
 */
@RunWith(AndroidJUnit4::class)
class InteropTest {
    @Test fun androidAndIphoneSetUpEachOther() = runBlocking {
        val dir = System.getenv("DIPASH_INTEROP_DIR") ?: return@runBlocking
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DipashDatabase::class.java).allowMainThreadQueries().build()
        val lib = LibraryRepository(db.library()); val pb = PlaybackRepository(db.playback())
        val received = MemorySecretStore()
        var setupSummary: String? = null
        val states = mutableListOf<PairingState>()
        val me = ConnectIdentity("android-phone", "Android Phone")
        val peers = PeerStore(MemorySecretStore())
        val handler = object : ConnectHandler {
            override fun handle(from: PairedPeer, request: JSONObject): JSONObject = when (request.optString("t")) {
                "setup" -> { setupSummary = runBlocking { SetupBundle(received) { Backup(lib, pb, null, null, null) }.apply(request.getString("data")) }; JSONObject().put("t", "ok") }
                "sync" -> JSONObject().put("t", "sync").put("data", runBlocking { Backup(lib, pb, null, null, null).exportSync() })
                else -> JSONObject().put("t", "error")
            }
            override fun pairing(state: PairingState) { states += state; println("  android responder: $state") }
        }
        val server = ConnectServer({ me }, peers, handler, InetAddress.getLoopbackAddress())
        val port = server.start()
        server.openPairing()
        File(dir, "android.port").writeText(port.toString())

        // The iPhone pairs and sends its setup.
        val until = System.currentTimeMillis() + 120_000
        while (setupSummary == null && System.currentTimeMillis() < until) Thread.sleep(200)
        println("  android got: $setupSummary")
        assertEquals("from-swift", received.get("tb_key"))
        assertEquals(listOf("tt0133093"), lib.watchlist.first().map { it.id })
        assertTrue(states.any { it is PairingState.Paired })

        // Now Android pairs with the iPhone and sends a setup.
        val swiftPort = File(dir, "swift.port").readText().trim().toInt()
        val pending = ConnectClient.beginPairing(me, InetAddress.getLoopbackAddress(), swiftPort)
        val code = ConnectClient.PendingPairing::class.java.getDeclaredField("code").apply { isAccessible = true }.get(pending) as String
        val mine = PeerStore(MemorySecretStore())
        assertTrue("iPhone accepted Android's pairing", pending.confirm(code, mine))
        val session = ConnectClient.open(me, mine.get(pending.peerId)!!, InetAddress.getLoopbackAddress(), swiftPort)
        val db2 = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DipashDatabase::class.java).allowMainThreadQueries().build()
        val lib2 = LibraryRepository(db2.library())
        lib2.toggleWatchlist(Title("tt0111161", TitleType.Movie, "The Shawshank Redemption"))
        val sending = MemorySecretStore().apply { put("tb_key", "from-android"); put("rd_access", "rd") }
        val bundle = SetupBundle(sending) { Backup(lib2, PlaybackRepository(db2.playback()), null, null, null) }.export()
        assertEquals("ok", session.request(JSONObject().put("t", "setup").put("data", bundle)).optString("t"))
        assertEquals("sync", session.request(JSONObject().put("t", "sync").put("data", Backup(lib2, PlaybackRepository(db2.playback()), null, null, null).exportSync())).optString("t"))
        session.close()
        server.stop()
    }
}

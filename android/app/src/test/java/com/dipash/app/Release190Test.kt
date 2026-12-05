package com.dipash.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class Release190Test {
    @Test fun theAppIsDipash() {
        val app = ApplicationProvider.getApplicationContext<DipashApp>()
        assertEquals("com.dipash.app", app.packageName)
        assertEquals("Dipash", app.getString(R.string.app_name))
    }

    @Test fun aCinemoraBackupRestoresIntoDipash() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<DipashApp>()
        val old = """{"app":"Cinemora","format":1,"exportedAt":0,"library":[{"id":"tt0111161","type":"movie","name":"The Shawshank Redemption","watchlist":true,"favourite":false,"updatedAt":1}],"history":[]}"""
        val r = app.container.backup.restore(old)
        assertEquals(1, r.library)
        assertTrue(app.container.library.all().any { it.id == "tt0111161" && it.watchlist })
    }
}

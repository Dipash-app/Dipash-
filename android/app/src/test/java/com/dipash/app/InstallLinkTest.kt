package com.dipash.app

import com.dipash.app.core.data.addons.InstallLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstallLinkTest {
    @Test fun links() {
        assertEquals("https://torrentio.strem.fun/sort=qualitysize/manifest.json", InstallLink.manifestUrl("stremio://torrentio.strem.fun/sort=qualitysize/manifest.json"))
        assertEquals("https://comet.example.com/eyJ0/manifest.json", InstallLink.manifestUrl("stremio://comet.example.com/eyJ0"))
        assertEquals("https://a.example.com/c/1/manifest.json", InstallLink.manifestUrl("dipash://install?url=https%3A%2F%2Fa.example.com%2Fc%2F1%2Fmanifest.json"))
        assertEquals("https://a.example.com/manifest.json", InstallLink.manifestUrl("dipash://addon?url=stremio%3A%2F%2Fa.example.com%2Fmanifest.json"))
        assertEquals("https://a.example.com/x/manifest.json", InstallLink.manifestUrl("dipash://install/a.example.com/x/manifest.json"))
        assertEquals("https://a.example.com/manifest.json", InstallLink.manifestUrl("STREMIO://a.example.com/manifest.json#top"))
        assertNull(InstallLink.manifestUrl("dipash://settings"))
        assertNull(InstallLink.manifestUrl("dipash://install?url=javascript%3Aalert(1)"))
        assertNull(InstallLink.manifestUrl("https://a.example.com/manifest.json"))
        assertNull(InstallLink.manifestUrl("stremio://"))
        assertNull(InstallLink.manifestUrl("stremio://nohost/manifest.json"))
        assertNull(InstallLink.manifestUrl(null))
        assertEquals("a.example.com", InstallLink.host("https://a.example.com/c/1/manifest.json"))
    }
}

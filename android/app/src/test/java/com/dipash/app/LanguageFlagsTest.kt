package com.dipash.app

import com.dipash.app.core.data.addons.StreamInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner, 2.13.3: "I need to select man, it plays tamil" (Ramayana 2026; Comet's flag line read as English and Hindi). */
class LanguageFlagsTest {
    private val cometName = "Comet | TB\n[TB⚡] Comet 1080p"
    private val tamil = "📄 www.1TamilMV.de - Ramayana (2026) Tamil TRUE WEB-DL - 1080p - AVC - (DD+5.1 ATMOS - 768Kbps and AAC) - 6.5GB - ESub.mkv " +
        "📹 avc | 🔊 Atmos • TrueHD • Dolby Digital Plus • AAC • 5.1 ⭐ WEB-DL | 🏷️ ESub 💾 6.5 GB 🔎 StremThru 🌎/🇬🇧/🇮🇳"

    @Test fun namedTamilBeatsTheFlagLine() {
        val pref = listOf("en", "hi")
        val t = StreamInfo.parse(cometName, tamil, null, "Comet")
        assertEquals(setOf("ta"), t.languages)
        val english = StreamInfo.parse(cometName, "Ramayana.2026.1080p.WEB-DL.DDP5.1.H.264.mkv", null, "Comet")
        val hindi = StreamInfo.parse(cometName, "Ramayana (2026) Hindi WEB-DL 1080p ESub.mkv\n🇮🇳", null, "Comet")
        assertEquals(setOf("hi"), hindi.languages)
        assertTrue(english.languageRank(pref) < t.languageRank(pref))
        assertTrue(hindi.languageRank(pref) < t.languageRank(pref))
    }

    @Test fun flagsStillCountWhenNoLanguageIsNamed() {
        assertEquals(setOf("en", "fr"), StreamInfo.parse("x", "Film.2024.1080p.MULTi.mkv\n🇬🇧/🇫🇷", null, "Comet").languages)
    }

    @Test fun englishSubtitlesAreNotEnglishAudio() {
        assertEquals(setOf("ta"), StreamInfo.parse("x", "Film 2024 Tamil 1080p Eng Subs.mkv", null, "Comet").languages)
    }
}

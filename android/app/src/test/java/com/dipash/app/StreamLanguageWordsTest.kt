package com.dipash.app

import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.addons.StreamInfo
import com.dipash.app.feature.streams.StreamPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner, 2.13.3 TV: "I need to select man, it plays tamil". Comet's text for Ramayana (2026) names Tamil in the file
 * name, and its flag line "🌎/🇬🇧/🇮🇳" was read as English and Hindi, so the Tamil file ranked first for [en, hi].
 */
class StreamLanguageWordsTest {
    private val cometName = "Comet | TB\n[TB⚡] Comet 1080p"
    private val tamil = "📄 www.1TamilMV.de - Ramayana (2026) Tamil TRUE WEB-DL - 1080p - AVC - (DD+5.1 ATMOS - 768Kbps and AAC) - 6.5GB - ESub.mkv " +
        "📹 avc | 🔊 Atmos • TrueHD • Dolby Digital Plus • AAC • 5.1 ⭐ WEB-DL | 🏷️ ESub 💾 6.5 GB 🔎 StremThru 🌎/🇬🇧/🇮🇳"
    private val english = "📄 Ramayana.2026.1080p.WEB-DL.DDP5.1.H.264.mkv 💾 5.9 GB 🔎 StremThru 🇬🇧"
    private val hindi = "📄 Ramayana (2026) Hindi WEB-DL 1080p AVC DD+5.1 ESub.mkv 💾 6.1 GB 🔎 StremThru 🌎/🇮🇳"

    private fun s(desc: String) = AddonStream("Comet", cometName, desc, "https://example.invalid/${desc.hashCode()}.mkv", null, null, null, null, null, emptyMap(), emptyList())

    @Test fun theFileNameWinsOverTheFlagLine() {
        assertEquals(setOf("ta"), StreamInfo.parse(cometName, tamil).languages)
        assertEquals(setOf("hi"), StreamInfo.parse(cometName, hindi).languages)
    }

    @Test fun theTamilFileRanksBehindEnglishAndHindiForEnglishThenHindi() {
        val pref = listOf("en", "hi")
        val t = StreamInfo.parse(cometName, tamil).languageRank(pref)
        assertTrue(t > StreamInfo.parse(cometName, english).languageRank(pref))
        assertTrue(t > StreamInfo.parse(cometName, hindi).languageRank(pref))
    }

    @Test fun oneTapPlaysTheEnglishFileNotTheTamilOne() {
        val g = listOf(AddonStreams("Comet", false, listOf(s(tamil), s(hindi), s(english))))
        assertEquals(english, StreamPicker.best(g, null, true, false)!!.stream.description)
    }

    @Test fun languagesNamedForSubtitlesAreNotTheSound() {
        assertEquals(setOf("hi"), StreamInfo.parse("x", "Movie.2023.1080p.Hindi.DD5.1.Eng.Subs.mkv").languages)
        assertEquals(setOf("ta"), StreamInfo.parse("x", "Movie (2023) Tamil 1080p English Subtitles.mkv").languages)
        assertEquals(setOf("ta"), StreamInfo.parse("x", "Movie (2023) Tamil 1080p ESub.mkv 🇬🇧").languages)
    }

    @Test fun flagsStillCountWhenNoLanguageIsNamedInWords() {
        assertEquals(setOf("fr"), StreamInfo.parse("x", "Movie.2023.1080p.WEB.mkv 🇫🇷").languages)
        // The globe alone says nothing.
        assertEquals(emptySet<String>(), StreamInfo.parse("x", "Movie.2023.1080p.WEB.mkv 🌎").languages)
    }
}

package com.dipash.app

import com.dipash.app.core.player.AskContext
import com.dipash.app.core.player.DialogueIndex
import com.dipash.app.core.player.DialogueIndex.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DialogueTest {
    private val srt = """
        1
        00:00:01,000 --> 00:00:03,500
        <i>Don't</i> go to the café,
        Jérôme!

        2
        00:01:02,250 --> 00:01:04,000
        We meet at the old bridge.

        3
        01:02:03,400 --> 01:02:05,000
        {\an8}The bridge is gone.
    """.trimIndent()

    @Test fun parsesSrtWithTagsAndLineBreaks() {
        val cues = DialogueIndex.parse(srt)
        assertEquals(3, cues.size)
        assertEquals(Cue(1_000, 3_500, "Don't go to the café, Jérôme!"), cues[0])
        assertEquals(62_250L, cues[1].startMs)
        assertEquals(3_723_400L, cues[2].startMs)
        assertEquals("The bridge is gone.", cues[2].text)
    }

    @Test fun parsesWebVtt() {
        val vtt = "﻿WEBVTT\r\n\r\nNOTE a comment\r\n\r\nintro\r\n00:05.000 --> 00:07.250 align:start\r\n<v Anna>Hello there\r\n\r\n01:00:00.000 --> 01:00:01.000\r\nBye\r\n"
        val cues = DialogueIndex.parse(vtt)
        assertEquals(listOf(Cue(5_000, 7_250, "Hello there"), Cue(3_600_000, 3_601_000, "Bye")), cues)
    }

    @Test fun parsesAssWithItsFormatLine() {
        val ass = """
            [Script Info]
            Title: x

            [V4+ Styles]
            Format: Name, Fontname, Fontsize
            Style: Default,Arial,20

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:10.50,0:00:12.00,Default,,0,0,0,,{\i1}Wait,{\i0} what?\NNo.
            Dialogue: 0,0:00:02.00,0:00:03.00,Default,,0,0,0,,First
        """.trimIndent()
        val cues = DialogueIndex.parse(ass)
        assertEquals(listOf(Cue(2_000, 3_000, "First"), Cue(10_500, 12_000, "Wait, what? No.")), cues)
    }

    @Test fun notASubtitleGivesNothing() {
        assertTrue(DialogueIndex.parse("<html><body>Not found</body></html>").isEmpty())
    }

    @Test fun normalisesCaseAccentsAndPunctuation() {
        assertEquals("dont go to the cafe jerome", DialogueIndex.normalize("Don't go to the CAFÉ, Jérôme!"))
        assertEquals("its 5 oclock", DialogueIndex.normalize("  It’s 5 o'clock...  "))
    }

    @Test fun searchFindsAllWordsInAnyOrderIgnoringAccents() {
        val cues = DialogueIndex.parse(srt)
        val hits = DialogueIndex.search(cues, "jerome cafe")
        assertEquals(1, hits.size)
        assertEquals(1_000L, hits[0].cue.startMs)
        // "dont" matches "Don't"; the highlight covers the original letters, apostrophe included.
        val h = DialogueIndex.search(cues, "DONT")[0]
        assertEquals("Don't", h.cue.text.substring(h.ranges[0].first, h.ranges[0].last + 1))
        assertTrue(DialogueIndex.search(cues, "bridge zebra").isEmpty())
    }

    @Test fun searchNeedsTwoLettersAndKeepsTimeOrder() {
        val cues = DialogueIndex.parse(srt)
        assertTrue(DialogueIndex.search(cues, "b").isEmpty())
        assertTrue(DialogueIndex.search(cues, " ?! ").isEmpty())
        assertEquals(listOf(62_250L, 3_723_400L), DialogueIndex.search(cues.reversed(), "bridge").map { it.cue.startMs })
    }

    @Test fun searchMarksLinesAheadAndRespectsLimit() {
        val cues = DialogueIndex.parse(srt)
        val hits = DialogueIndex.search(cues, "bridge", nowMs = 100_000)
        assertFalse(hits[0].ahead)
        assertTrue(hits[1].ahead)
        val many = (0 until 200).map { Cue(it * 1000L, it * 1000L + 500, "line number $it") }
        assertEquals(50, DialogueIndex.search(many, "line number").size)
        assertEquals(3, DialogueIndex.search(many, "line", limit = 3).size)
    }

    @Test fun highlightRangesAreMerged() {
        val h = DialogueIndex.search(listOf(Cue(0, 1, "Hello world")), "hello hell")[0]
        assertEquals(listOf(0..4), h.ranges)
    }

    // ---------- AskContext ----------

    private fun cues(n: Int, len: Int = 90) = (0 until n).map { i -> Cue(i * 2_000L, i * 2_000L + 1_500, "Line $i ".padEnd(len, 'x')) }

    @Test fun beforeNeverIncludesLaterLines() {
        val c = cues(10)
        val seen = AskContext.before(c.reversed(), 9_000)
        assertEquals(listOf(0L, 2_000L, 4_000L, 6_000L, 8_000L), seen.map { it.startMs })
        assertTrue(AskContext.before(c, -1).isEmpty())
    }

    @Test fun chunksKeepLinesWholeAndStable() {
        val c = cues(200) // 200 × 90 chars
        val chunks = AskContext.chunks(c)
        assertTrue(chunks.all { it.length <= AskContext.CHUNK_CHARS })
        assertEquals(c.joinToString("\n") { it.text }, chunks.joinToString("\n"))
        assertTrue(chunks.all { ch -> ch.split('\n').all { it.length == 90 } })
        // More film seen: the earlier chunks don't change.
        val longer = AskContext.chunks(cues(300))
        assertEquals(chunks.dropLast(1), longer.take(chunks.size - 1))
        // One huge line is cut to fit.
        assertEquals(AskContext.CHUNK_CHARS, AskContext.chunks(listOf(Cue(0, 1, "y".repeat(9_000))))[0].length)
    }

    @Test fun recentWindowIsTheLastFewThousandCharacters() {
        val c = cues(100)
        val recent = AskContext.recent(c)
        assertTrue(recent.length <= AskContext.RECENT_CHARS)
        assertTrue(recent.endsWith(c.last().text))
        assertEquals(AskContext.recentCount(c), recent.split('\n').size)
        assertEquals(1, AskContext.recentCount(listOf(Cue(0, 1, "z".repeat(10_000)))))
    }

    @Test fun planSplitsEarlierAndRecentWithoutOverlapOrSpoilers() {
        val c = cues(400)
        val now = 300 * 2_000L
        val plan = AskContext.plan(c, now)
        val all = (plan.earlier + plan.recent).joinToString("\n")
        assertEquals(AskContext.text(AskContext.before(c, now)), all)
        assertFalse(all.contains("Line 301 "))
        assertTrue(plan.earlier.isNotEmpty())
        // Early in the film: everything is recent.
        val early = AskContext.plan(c, 10_000)
        assertTrue(early.earlier.isEmpty())
        assertEquals(6, early.recent.split('\n').size)
    }

    @Test fun promptHasInstructionsSummariesDialogueAndQuestion() {
        val p = AskContext.prompt(listOf("Anna meets Ben."), "Where is the key?", "Who is Ben?")
        assertTrue(p.startsWith(AskContext.INSTRUCTIONS))
        assertTrue(p.contains("The dialogue so far doesn't say."))
        assertTrue(p.contains("1. Anna meets Ben."))
        assertTrue(p.indexOf("Where is the key?") < p.indexOf("Question: Who is Ben?"))
        assertTrue(AskContext.summaryPrompt("abc").startsWith("Summarise this film dialogue in 3–5 sentences"))
    }

    @Test fun tokenBudget() {
        assertEquals(12_950, AskContext.budgetChars(4_000))
        assertTrue(AskContext.fits("a".repeat(12_000), 4_000))
        assertFalse(AskContext.fits("a".repeat(14_000), 4_000))
        assertEquals(AskContext.CHUNK_CHARS to AskContext.RECENT_CHARS, AskContext.sizesFor(4_000))
        val (chunk, recent) = AskContext.sizesFor(2_000)
        assertTrue(chunk < AskContext.CHUNK_CHARS && recent < AskContext.RECENT_CHARS)
        // A default-size plan with a dozen summaries still fits a 4,000-token model.
        val p = AskContext.prompt(List(12) { "s".repeat(500) }, "r".repeat(AskContext.RECENT_CHARS), "Who's who?")
        assertTrue(AskContext.fits(p, 4_000))
    }
}

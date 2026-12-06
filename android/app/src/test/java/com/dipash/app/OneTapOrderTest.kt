package com.dipash.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.addons.StreamInfo
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.feature.settings.SettingsContent
import com.dipash.app.feature.streams.StreamPicker
import com.dipash.app.feature.streams.StreamPicker.Rules
import com.dipash.app.feature.streams.StreamPicker.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** One-tap order: the user's own order of services and qualities, and the REMUX / 4K / WEB-on-Real-Debrid rules. */
@RunWith(AndroidJUnit4::class)
class OneTapOrderTest {
    @get:Rule val compose = createComposeRule()

    private fun s(name: String, desc: String) =
        AddonStream("A", name, desc, "https://x/${desc.hashCode()}", null, null, null, null, null, emptyMap(), emptyList())
    private fun g(vararg streams: AddonStream) = listOf(AddonStreams("A", false, streams.toList()))
    private fun info(desc: String) = StreamInfo.parse("A", desc)

    private val tb1080 = s("[TB⚡] 1080p", "Film.1080p.BluRay.x264 💾 8.1 GB")
    private val tb720 = s("[TB⚡] 720p", "Film.720p.BluRay.x264 💾 4.0 GB")
    private val rd1080 = s("[RD⚡] 1080p", "Film.1080p.BluRay.x264 💾 7.2 GB")
    private val rd720 = s("[RD⚡] 720p", "Film.720p.BluRay.x264 💾 3.1 GB")
    private val ad1080 = s("[AD⚡] 1080p", "Film.1080p.BluRay.x264 💾 6.0 GB")

    @Test fun defaultRulesKeepTheOwnersOrder() {
        assertEquals(listOf("TB:1080p", "TB:720p", "RD:1080p", "RD:720p"), StreamPicker.DEFAULT_ORDER.map { it.code })
        assertEquals(Rules(), Rules(order = StreamPicker.DEFAULT_ORDER))
        val bluRay1080 = info("Film.1080p.BluRay.x264 💾 8 GB")
        val bluRay720 = info("Film.720p.BluRay.x264 💾 4 GB")
        // TorBox 1080p 0, TorBox 720p 1, Real-Debrid 1080p 2, Real-Debrid 720p 3, others 4 and 5: as before.
        assertEquals(listOf(0, 1, 2, 3, 4, 5), listOf(
            StreamPicker.rank(bluRay1080, "TB"), StreamPicker.rank(bluRay720, "TB"),
            StreamPicker.rank(bluRay1080, "RD"), StreamPicker.rank(bluRay720, "RD"),
            StreamPicker.rank(bluRay1080, "AD"), StreamPicker.rank(bluRay720, null),
        ))
        assertEquals(tb1080, StreamPicker.best(g(rd1080, rd720, tb720, tb1080), null, true, false)!!.stream)
        assertEquals(tb720, StreamPicker.best(g(rd1080, rd720, tb720), null, true, false)!!.stream)
        assertNull(StreamPicker.ideal(g(rd1080, tb720), null, true, false))
    }

    @Test fun customOrderDecidesTheRank() {
        val rules = Rules(order = listOf(Step("RD", "1080p"), Step("TB", "720p"), Step("TB", "1080p")))
        assertEquals(rd1080, StreamPicker.best(g(tb1080, tb720, rd1080), null, true, false, rules = rules)!!.stream)
        assertEquals(tb720, StreamPicker.best(g(tb1080, tb720, rd720), null, true, false, rules = rules)!!.stream)
        // The first step is what starts at once.
        assertEquals(rd1080, StreamPicker.ideal(g(tb1080, rd1080), null, true, false, rules = rules)!!.stream)
        assertNull(StreamPicker.ideal(g(tb1080), null, true, false, rules = rules))
        // Not in the order: after every step, 1080p before 720p.
        assertEquals(3, StreamPicker.rank(info("Film.1080p.BluRay 💾 5 GB"), "AD", rules))
        assertEquals(4, StreamPicker.rank(info("Film.720p.BluRay 💾 5 GB"), "RD", rules))
        // AllDebrid and Premiumize can be steps of their own.
        val ad = Rules(order = listOf(Step("AD", "1080p"), Step("TB", "1080p")))
        assertEquals(ad1080, StreamPicker.best(g(tb1080, ad1080), null, true, false, rules = ad)!!.stream)
    }

    @Test fun anyStepMatchesEveryService() {
        val rules = Rules(order = listOf(Step("ANY", "720p"), Step("TB", "1080p")))
        val bluRay720 = info("Film.720p.BluRay 💾 3 GB")
        assertEquals(0, StreamPicker.rank(bluRay720, "RD", rules))
        assertEquals(0, StreamPicker.rank(bluRay720, "PM", rules))
        assertEquals(0, StreamPicker.rank(bluRay720, null, rules))
        assertEquals(1, StreamPicker.rank(info("Film.1080p.BluRay 💾 3 GB"), "TB", rules))
        assertEquals(rd720, StreamPicker.ideal(g(tb1080, rd720), null, true, false, rules = rules)!!.stream)
    }

    @Test fun remuxFourKAndWebOnRealDebridOnlyWhenAllowed() {
        val remux = info("Film.1080p.BluRay.REMUX.AVC 💾 9 GB")
        assertNull(StreamPicker.rank(remux, "TB"))
        assertEquals(0, StreamPicker.rank(remux, "TB", Rules(allowRemux = true)))

        val uhd = info("Film.2160p.BluRay.x265 💾 9 GB")
        assertNull(StreamPicker.rank(uhd, "TB"))
        // Allowed but not a step: after everything else.
        assertEquals(6, StreamPicker.rank(uhd, "TB", Rules(allow4K = true)))
        val uhdFirst = Rules(order = listOf(Step("TB", "2160p")) + StreamPicker.DEFAULT_ORDER, allow4K = true)
        assertEquals(0, StreamPicker.rank(uhd, "TB", uhdFirst))
        // A 4K step does nothing while 4K isn't allowed.
        assertNull(StreamPicker.rank(uhd, "TB", uhdFirst.copy(allow4K = false)))

        val web = info("Film.1080p.WEB-DL.DDP5.1 💾 5 GB")
        assertNull(StreamPicker.rank(web, "RD"))
        assertEquals(2, StreamPicker.rank(web, "RD", Rules(webOnRealDebrid = true)))
        assertEquals(0, StreamPicker.rank(web, "TB"))

        // Over 10 GB is never picked, whatever is allowed.
        val everything = Rules(allowRemux = true, allow4K = true, webOnRealDebrid = true)
        assertNull(StreamPicker.rank(info("Film.2160p.BluRay.REMUX 💾 61 GB"), "TB", everything))
        assertNull(StreamPicker.rank(info("Film.1080p.WEB-DL 💾 12 GB"), "RD", everything))
    }

    @Test fun parseOrderDropsUnknownAndRepeatedSteps() {
        assertEquals(StreamPicker.DEFAULT_ORDER, StreamPicker.parseOrder(emptyList()))
        assertEquals(StreamPicker.DEFAULT_ORDER, StreamPicker.parseOrder(listOf("")))
        assertEquals(StreamPicker.DEFAULT_ORDER, StreamPicker.parseOrder(listOf("XX:1080p", "TB:480p", "TB", "TB:1080p:x")))
        assertEquals(
            listOf(Step("RD", "720p"), Step("ANY", "2160p"), Step("PM", "1080p")),
            StreamPicker.parseOrder(listOf("RD:720p", "bogus", "ANY:2160p", "RD:720p", "PM:1080p")),
        )
        assertEquals("TB:1080p", Step("TB", "1080p").code)
        assertEquals("Any source 4K", Step("ANY", "2160p").label)
        // As saved in Settings.
        val saved = AppSettings(oneTapOrder = "AD:720p,TB:1080p", oneTapRemux = true, oneTap4K = true, oneTapWebOnRd = true)
        assertEquals(Rules(listOf(Step("AD", "720p"), Step("TB", "1080p")), true, true, true), StreamPicker.rules(saved))
        assertEquals(Rules(), StreamPicker.rules(AppSettings()))
        assertEquals("AD", StreamPicker.serviceTag("AllDebrid"))
        assertEquals("PM", StreamPicker.serviceTag("Premiumize"))
        assertEquals("TB", StreamPicker.serviceTag("TorBox"))
        assertEquals("RD", StreamPicker.serviceTag("Real-Debrid"))
        assertNull(StreamPicker.serviceTag(null))
    }

    @Test fun settingsEditTheOrder() {
        var saved: List<String>? = null
        var remux: Boolean? = null
        compose.setContent {
            DipashTheme {
                SettingsContent(
                    AppSettings(), "Cinemeta", "2.2.0", PaddingValues(), {}, {}, {},
                    openSections = setOf("Streaming"),
                    onOneTapOrder = { saved = it }, onOneTapRemux = { remux = it },
                )
            }
        }
        val summary = "Play picks TorBox 1080p, then TorBox 720p, then Real-Debrid 1080p, then Real-Debrid 720p"
        compose.onNodeWithTag("settingsList").performScrollToNode(hasText(summary, substring = true))
        compose.onNodeWithText(summary, substring = true).performClick()
        compose.onNodeWithTag("settingsList").performScrollToNode(hasContentDescription("Move Real-Debrid 1080p up"))
        compose.onNodeWithContentDescription("Move Real-Debrid 1080p up").performClick()
        assertEquals(listOf("TB:1080p", "RD:1080p", "TB:720p", "RD:720p"), saved)
        compose.onNodeWithTag("settingsList").performScrollToNode(hasContentDescription("Remove TorBox 720p"))
        compose.onNodeWithContentDescription("Remove TorBox 720p").performClick()
        assertEquals(listOf("TB:1080p", "RD:1080p", "RD:720p"), saved)
        compose.onNodeWithTag("settingsList").performScrollToNode(hasText("Back to the default order"))
        compose.onNodeWithText("Back to the default order").assertIsNotEnabled()
        // The open Streaming card is taller than the test screen: the switch is below its visible part.
        compose.onNodeWithText("Allow REMUX").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(true, remux)
    }
}

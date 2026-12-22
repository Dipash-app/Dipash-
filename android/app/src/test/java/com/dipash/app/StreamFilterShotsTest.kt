package com.dipash.app

import android.content.Intent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.addons.AddonStream
import com.dipash.app.core.data.addons.AddonStreams
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.PlayerActivity
import com.dipash.app.feature.settings.SettingsContent
import com.dipash.app.feature.streams.LighterFile
import com.dipash.app.feature.streams.StreamFilter
import com.dipash.app.feature.streams.StreamMatch
import com.dipash.app.feature.streams.StreamPicker
import com.dipash.app.feature.streams.StreamTarget
import com.dipash.app.feature.streams.StreamsContent
import com.dipash.app.feature.streams.StreamsState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Previews: Stream filters in Settings, the source list with hidden sources, and Smaller file in the player. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class StreamFilterShotsTest {
    @get:Rule val compose = createComposeRule()
    @After fun clear() { LighterFile.offer = null }

    private val filter = StreamFilter(hide = listOf("CAM", "HDTS"), prefer = listOf("Hindi", "AMZN"), maxGb = 8.0)

    private fun theme(dark: Boolean, journal: Boolean, content: @Composable () -> Unit) {
        compose.setContent { DipashTheme(if (dark) ThemeMode.Obsidian else ThemeMode.Lumiere, Accent.Signature, journal = journal) { content() } }
    }

    private fun settingsShot(name: String, dark: Boolean = true, journal: Boolean = false) {
        theme(dark, journal) { SettingsContent(AppSettings(streamFilter = filter), "Cinemeta", "0.1.0", PaddingValues(bottom = 80.dp), {}, {}, {}, openSections = setOf("Streaming")) }
        compose.onNodeWithTag("streamFiltersRow").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("streamFiltersEditor").performScrollTo()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun settingsDark() = settingsShot("stream_filters_dark")
    @Test fun settingsLight() = settingsShot("stream_filters_light", dark = false)
    @Test fun settingsJournal() = settingsShot("stream_filters_journal", journal = true)

    private fun st(desc: String) = AddonStream("Community Streams", "[TB⚡] Community", desc, "https://x/${desc.hashCode()}", null, null, null, null, null, emptyMap(), emptyList())

    @Test fun sourcesWithHidden() {
        val target = StreamTarget(TitleType.Movie, "tt5", "Glass City", showName = "Glass City", year = "2024")
        val state = StreamsState(
            target = target, debridName = "TorBox", streamFilter = filter,
            groups = listOf(AddonStreams("Community Streams", false, listOf(
                st("Glass.City.2024.1080p.WEB.x264 💾 3.2 GB"),
                st("Glass.City.2024.720p.HINDI.AMZN.WEB 💾 1.4 GB"),
                st("Glass.City.2024.HDTS.x264 💾 1.1 GB"),
                st("Glass.City.2024.2160p.REMUX 💾 61 GB"),
                st("Glass.City.2024.CAM.720p 💾 0.9 GB"),
            ))),
        )
        theme(true, false) { StreamsContent(state, PaddingValues(bottom = 80.dp), {}, {}, {}, {}, {}, {}, {}) }
        compose.onNodeWithTag("filteredLine").performScrollTo()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/sources_filtered.png")
        compose.onNodeWithTag("showFiltered").performClick()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/sources_filtered_shown.png")
    }

    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    @Test fun smallerFileInThePlayer() {
        val now = AddonStream("TorBox", "[TB⚡] 1080p", "Obsession.2024.1080p.BluRay.x264-GRP 💾 9.0 GB", "https://x/1", null, null, null, null, null, emptyMap(), emptyList())
        val ready = LighterFile.ready(listOf(AddonStreams("A", false, listOf(
            now,
            AddonStream("TorBox", "[TB⚡] 1080p", "Obsession.2024.1080p.WEB.HEVC 💾 3.9 GB", "https://x/2", null, null, null, null, null, emptyMap(), emptyList()),
            AddonStream("TorBox", "[TB⚡] 720p", "Obsession.2024.720p.BluRay.x264 💾 2.6 GB", "https://x/3", null, null, null, null, null, emptyMap(), emptyList()),
            AddonStream("Real-Debrid", "[RD⚡] 720p", "Obsession.2024.720p.WEB.HINDI 💾 1.9 GB", "https://x/4", null, null, null, null, null, emptyMap(), emptyList()),
        ))), StreamMatch.Expected("Obsession", 2024, null, true), null, true, false, "TB", StreamPicker.Rules(title = "Obsession"))
        LighterFile.offer = LighterFile.Offer("tt9001", now, 9.0, LighterFile.options(now, ready)) { error("not in a preview") }
        val app = ApplicationProvider.getApplicationContext<DipashApp>()
        val intent = Intent(app, PlayerActivity::class.java).putExtra("uri", "file:///nonexistent.mp4").putExtra("title", "Obsession")
            .putExtra("key", "tt9001").putExtra("switch", true)
        ActivityScenario.launch<PlayerActivity>(intent).use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(30) }
            sc.onActivity { a -> a.showLighterPill() }
            ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
            sc.onActivity { a -> a.window.decorView.captureRoboImage("build/outputs/roborazzi/player_smaller_pill.png") }
            sc.onActivity { a -> a.openSmallerFile() }
            ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
            sc.onActivity { a -> a.window.decorView.captureRoboImage("build/outputs/roborazzi/player_smaller_page.png") }
        }
        assertTrue(true)
    }
}

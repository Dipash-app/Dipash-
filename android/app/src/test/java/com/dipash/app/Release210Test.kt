package com.dipash.app

import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.data.metadata.TitleCollection
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.PlayerPrefs
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.AssistantStore
import com.dipash.app.core.player.BufferSize
import com.dipash.app.core.player.DreamTimer
import com.dipash.app.core.player.GestureLayer
import com.dipash.app.core.player.Habits
import com.dipash.app.core.player.SpeedPresets
import com.dipash.app.core.player.SwipeDownAction
import com.dipash.app.core.player.SwipeDownGesture
import com.dipash.app.feature.settings.SettingsContent
import com.dipash.app.feature.universe.Universe
import com.dipash.app.feature.universe.UniverseRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** 2.1: speed presets, timer at the credits, swipe-down, buffer, Invisible Assistant, Universe Navigator. */
@RunWith(AndroidJUnit4::class)
class Release210Test {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    // ---------- Player items ----------

    @Test fun speedPresetsAddRemoveAndCycle() {
        var list = SpeedPresets.decode("1.5,junk,1,1.25")
        assertEquals(listOf(1.25f, 1.5f), list)
        assertNull("1× is always there", SpeedPresets.add(list, 1f))
        assertNull("already saved", SpeedPresets.add(list, 1.5f))
        list = SpeedPresets.add(list, 0.75f)!!
        assertEquals(listOf(0.75f, 1.25f, 1.5f), list)
        assertNull("three at most", SpeedPresets.add(list, 2f))
        assertEquals(listOf(0.75f, 1.25f, 1.5f), SpeedPresets.decode(SpeedPresets.encode(list)))
        // Long press: 1× → 0.75 → 1.25 → 1.5 → 1×; an odd speed goes back to 1×.
        assertEquals(0.75f, SpeedPresets.next(list, 1f))
        assertEquals(1.5f, SpeedPresets.next(list, 1.25f))
        assertEquals(1f, SpeedPresets.next(list, 1.5f))
        assertEquals(1f, SpeedPresets.next(list, 1.85f))
        assertEquals(listOf(0.75f, 1.5f), SpeedPresets.remove(list, 1.25f))
    }

    @Test fun sleepTimerAtTheCredits() {
        val t = DreamTimer()
        t.set(DreamTimer.AT_CREDITS, 0)
        assertEquals("At the credits", DreamTimer.label(DreamTimer.AT_CREDITS))
        assertTrue(DreamTimer.AT_CREDITS in DreamTimer.choices)
        // 10 minutes of video to the credits at 2× is 5 minutes of real time.
        assertEquals(300_000L, t.remaining(0, 1_800_000, 2f, creditsLeftMs = 600_000))
        assertNull("unknown credits never fire", t.remaining(0, 1_800_000, 1f, creditsLeftMs = null))
        assertTrue(t.due(t.remaining(0, 400_000, 1f, creditsLeftMs = -5_000)))
        assertFalse(t.due(t.remaining(0, 400_000, 1f, creditsLeftMs = 5_000)))
        // It fades over the last 30 seconds like the minute timers.
        assertEquals(0.5f, t.volume(15_000), 0.001f)
    }

    @Test fun swipeDownAndBufferChoices() {
        assertEquals(SwipeDownAction.Off, SwipeDownAction.parse(null))
        assertEquals(SwipeDownAction.Rotation, SwipeDownAction.parse("Rotation"))
        assertEquals(SwipeDownAction.Off, PlayerPrefs().swipeDown.let(SwipeDownAction::parse))
        assertTrue(SwipeDownGesture.counts(160f, 1000f))
        assertFalse(SwipeDownGesture.counts(100f, 1000f))
        assertEquals(BufferSize.Normal, BufferSize.parse(PlayerPrefs().buffer))
        val large = BufferSize.parse("Large")
        assertTrue(large.maxMs > BufferSize.Normal.maxMs && large.minMs > BufferSize.Normal.minMs && large.targetBytes > 0)
        assertTrue(PlayerPrefs().assistant)
    }

    @Test fun swipeDownInTheMiddleOnlyWhenOn() {
        val events = mutableListOf<String>()
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val layer = GestureLayer(ctx, object : GestureLayer.Callbacks {
            override fun controlsVisible() = false
            override fun locked() = false
            override fun onTap() {}
            override fun onDoubleTap(forward: Boolean) {}
            override fun onBrightness(delta: Float) { events += "bright" }
            override fun onVolume(delta: Float) { events += "vol" }
            override fun onGestureEnd() {}
            override fun onSeekDrag(dxFraction: Float) {}
            override fun onSeekCommit() {}
            override fun onHold(start: Boolean) {}
            override fun onPinch(scaleFactor: Float, panX: Float, panY: Float) {}
            override fun onPinchEnd() {}
            override fun onTwoFingerTap() {}
            override fun onThreeFingerTap() {}
            override fun onSwipeDown() { events += "down" }
        })
        layer.measure(View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY))
        layer.layout(0, 0, 1800, 1000)
        var t = 1_000L
        fun swipe(x: Float, fromY: Float, toY: Float) {
            val down = t
            fun ev(a: Int, y: Float) = MotionEvent.obtain(down, t, a, x, y, 0).also { layer.dispatchTouchEvent(it); it.recycle() }
            ev(MotionEvent.ACTION_DOWN, fromY)
            for (i in 1..10) { t += 16; ev(MotionEvent.ACTION_MOVE, fromY + (toY - fromY) * i / 10) }
            t += 16; ev(MotionEvent.ACTION_UP, toY); t += 400
        }
        swipe(900f, 300f, 700f)
        assertTrue("off by default: the middle is still volume", "down" !in events)
        events.clear()
        layer.config = GestureLayer.Config(swipeDown = true)
        swipe(900f, 300f, 700f)
        assertEquals(listOf("down"), events)
        events.clear()
        swipe(900f, 300f, 360f)      // too short
        swipe(900f, 700f, 300f)      // upwards
        assertTrue(events.isEmpty())
        swipe(200f, 300f, 700f)      // the left third is still brightness
        assertTrue("bright" in events && "down" !in events)
    }

    // ---------- Invisible Assistant ----------

    @Test fun habitsNeedThreeTitlesInARow() {
        var p = emptyList<Habits.Pick>()
        p = Habits.record(p, "Dark", "de")
        p = Habits.record(p, "Money Heist", "es")
        assertNull(Habits.learned(p))
        p = Habits.record(p, "Dark", "hi")       // the same title again replaces its pick
        p = Habits.record(p, "Money Heist", "hi")
        assertNull(Habits.learned(p))
        p = Habits.record(p, "RRR", "hi")
        assertEquals("hi", Habits.learned(p))
        p = Habits.record(p, "Inception", "en")
        assertNull("a different choice breaks the run", Habits.learned(p))
    }

    @Test fun assistantLearnsKeepsAndForgets() {
        val file = tmp.root.resolve("assistant/habits.json")
        val a = AssistantStore(file)
        listOf("A", "B", "C").forEach { a.recordAudio(it, "hi-IN"); a.recordSpeed(it, 1.25f) }
        a.recordAudio("D", "und")
        a.recordSkip("Dark", "Intro")
        assertFalse(a.autoSkip("Dark", "Intro"))
        a.recordSkip("Dark", "Intro")
        assertTrue(a.autoSkip("Dark", "Intro"))
        assertFalse(a.autoSkip("Dark", "Recap"))

        val b = AssistantStore(file)
        assertEquals("hi", b.learnedAudio())
        assertEquals(1.25f, b.learnedSpeed())
        assertTrue(b.autoSkip("Dark", "Intro"))
        val lines = b.summary()
        assertTrue(lines.any { it.startsWith("Audio: Hindi") })
        assertTrue(lines.any { it.contains("1.25×") })
        assertTrue(lines.any { it == "Dark: intro skipped" })

        b.resetSkip("Dark", "Intro")
        assertFalse(b.autoSkip("Dark", "Intro"))
        listOf("E", "F", "G").forEach { b.recordSpeed(it, 1f) }
        assertNull("1× is not a habit worth acting on", b.learnedSpeed())
        b.forget()
        assertTrue(AssistantStore(file).summary().isEmpty())
    }

    @Test fun settingsShowWhatTheAssistantLearned() {
        var forgot = false
        compose.setContent {
            DipashTheme {
                SettingsContent(
                    AppSettings(), "Cinemeta", "2.1.0", PaddingValues(), {}, {}, {},
                    openSections = setOf("Player"), learned = listOf("Speed: new titles start at 1.25×"), onForgetLearned = { forgot = true },
                )
            }
        }
        compose.onNodeWithTag("settingsList").performScrollToNode(hasText("Forget what it learned"))
        compose.onNodeWithText("Invisible Assistant").assertIsDisplayed()
        compose.onNodeWithText("• Speed: new titles start at 1.25×", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Forget what it learned").performClick()
        assertTrue(forgot)
    }

    // ---------- Universe Navigator ----------

    private val col = TitleCollection(
        1, "The Dark Knight Collection", null,
        listOf(
            Title("tmdb:movie:3", TitleType.Movie, "The Dark Knight Rises", year = "2012"),
            Title("tmdb:movie:1", TitleType.Movie, "Batman Begins", year = "2005"),
            Title("tmdb:movie:2", TitleType.Movie, "The Dark Knight", year = "2008"),
            Title("tmdb:movie:4", TitleType.Movie, "Next One", year = "2099"),
        ),
    )
    private val imdb = mapOf("tmdb:movie:1" to "tt0372784", "tmdb:movie:2" to "tt0468569", "tmdb:movie:3" to "tt1345836")

    @Test fun universeIsReleaseOrderWithWatchedAndNext() {
        val u = Universe.build(col, imdb, setOf("tt0372784"), setOf("tmdb:movie:2"), 2026)
        assertEquals(listOf("Batman Begins", "The Dark Knight", "The Dark Knight Rises", "Next One"), u.items.map { it.title.name })
        assertEquals(listOf(1, 2, 3, 4), u.items.map { it.number })
        assertEquals("tt0468569", u.items[1].title.id)  // opens straight to the IMDb page
        assertTrue(u.items[0].watched && u.items[1].current && !u.items[3].released)
        assertEquals("The Dark Knight", u.next?.title?.name)
        assertEquals("Release order · 1 of 3 watched", u.line)
        val all = Universe.build(col, imdb, imdb.values.toSet(), emptySet(), 2026)
        assertNull("the unreleased film is never 'next'", all.next)
        assertEquals("Release order · all 3 watched", all.line)
        assertEquals("Release order · 4 films", Universe.build(col, emptyMap(), emptySet(), emptySet(), 2026).line)
    }

    @Test fun universeRowShowsNumbersTicksAndNext() {
        val u = Universe.build(col, imdb, setOf("tt0372784"), setOf("tmdb:movie:3"), 2026)
        var opened: Title? = null
        compose.setContent { DipashTheme { UniverseRow(u) { opened = it } } }
        compose.onNodeWithText("Next to watch").assertIsDisplayed()
        compose.onNodeWithText("This film").assertIsDisplayed()
        compose.onNodeWithText("✓").assertIsDisplayed()
        compose.onNodeWithText("Batman Begins").performClick()
        compose.onNodeWithTag("universeRow").performScrollToNode(hasText("Coming 2099"))
        compose.onNodeWithText("Coming 2099").assertIsDisplayed()
        assertEquals("tt0372784", opened?.id)
    }
}

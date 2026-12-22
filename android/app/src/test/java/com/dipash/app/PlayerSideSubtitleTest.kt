package com.dipash.app

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.media3.ui.SubtitleView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.player.DialogueIndex
import com.dipash.app.core.player.PlayerActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Key window: picking a subtitle reloaded the whole video (setMediaItem + prepare), a long wait on large files. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
class PlayerSideSubtitleTest {
    private fun find(v: View): SubtitleView? = when (v) {
        is SubtitleView -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
        else -> null
    }

    @Test fun anAddedSubtitleShowsWithoutReloadingTheVideo() {
        val app = ApplicationProvider.getApplicationContext<DipashApp>()
        val intent = Intent(app, PlayerActivity::class.java).putExtra("uri", "file:///nonexistent.mp4").putExtra("title", "Test")
        ActivityScenario.launch<PlayerActivity>(intent).use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
            sc.onActivity { a ->
                a.testPosition = 1_000 // Robolectric can't play the video; the lines follow this position instead
                a.showSideSubtitle(listOf(DialogueIndex.Cue(0, 60_000, "We followed it."), DialogueIndex.Cue(70_000, 72_000, "Later")), "English · OpenSubtitles v3", "en")
            }
            repeat(10) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }
            sc.onActivity { a ->
                assertEquals(0, a.subtitleReloads) // the video wasn't reloaded
                assertEquals(listOf("We followed it."), a.sideLines())
                val view = find(a.window.decorView)!!
                @Suppress("UNCHECKED_CAST")
                val cues = SubtitleView::class.java.getDeclaredField("cues").apply { isAccessible = true }.get(view) as List<androidx.media3.common.text.Cue>
                assertTrue(cues.any { it.text?.toString()?.contains("We followed it.") == true })
                a.testPosition = 71_000
            }
            repeat(5) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }
            sc.onActivity { a ->
                assertEquals(listOf("Later"), a.sideLines()) // the lines follow the position
                assertEquals(0, a.subtitleReloads)
            }
            // Out of sight: the tick stops (no waking every 300 ms in the background), and starts again on return.
            sc.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            sc.onActivity { a -> a.testPosition = 500 }
            repeat(5) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }
            sc.onActivity { a -> assertEquals(listOf("Later"), a.sideLines()) }
            sc.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            sc.onActivity { a ->
                assertEquals(listOf("We followed it."), a.sideLines())
            }
        }
    }

    /** Auto-sync found the file timed for 25 fps and 1.2 s late: speed and shift apply to the drawn lines, and Undo restores both. */
    @Test fun speedAndShiftFixApplyAndUndo() {
        val app = ApplicationProvider.getApplicationContext<DipashApp>()
        val intent = Intent(app, PlayerActivity::class.java).putExtra("uri", "file:///nonexistent.mp4").putExtra("title", "Test")
        ActivityScenario.launch<PlayerActivity>(intent).use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
            fun idle() = repeat(5) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }
            sc.onActivity { a ->
                // The file says 2000:00.0; the film says that line comes at 2000·25/23.976 + 1.2 ≈ 2086.6 s.
                a.testPosition = 2_000_000
                a.showSideSubtitle(listOf(DialogueIndex.Cue(1_999_000, 2_001_000, "Written at 2000 s")), "English", "en")
            }
            idle()
            sc.onActivity { a ->
                assertEquals(listOf("Written at 2000 s"), a.sideLines())
                a.applyTimelineFix(25.0 / 23.976, 1_200)
                assertEquals(emptyList<String>(), a.sideLines()) // at 2000 s of film that line isn't due any more
                a.testPosition = 2_086_600
            }
            idle()
            sc.onActivity { a ->
                assertEquals(listOf("Written at 2000 s"), a.sideLines())
                assertEquals(0, a.subtitleReloads)
                a.undoAutoSync()
                assertEquals(1.0, a.sideScale, 0.0)
                assertEquals(emptyList<String>(), a.sideLines()) // back to the file's own timing
                a.testPosition = 2_000_000
            }
            idle()
            sc.onActivity { a -> assertEquals(listOf("Written at 2000 s"), a.sideLines()) }
        }
    }

    /**
     * Key window: the automatic fix leaked to the next subtitle, and later came back for a different video file (an MA
     * copy at 0 s, the UHD Blu-ray at −24 s). Now it belongs to the subtitle and the video's release together.
     */
    @Test fun autoFixStaysWithItsSubtitleAndVideo() {
        val app = ApplicationProvider.getApplicationContext<DipashApp>()
        fun launch(release: String?) = ActivityScenario.launch<PlayerActivity>(
            Intent(app, PlayerActivity::class.java).putExtra("uri", "file:///nonexistent-${release.hashCode()}").putExtra("title", "Obsession")
                .apply { if (release != null) putExtra("release", release) })
        val cues = listOf(DialogueIndex.Cue(10_000, 12_000, "Ten"))
        val sub = "https://subs.example/bluray"
        val bluray = "Obsession.2025.2160p.UHD.BluRay.REMUX.HDR-FGT.mkv"
        launch(bluray).use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
            sc.onActivity { a ->
                a.testPosition = 10_500
                a.showSideSubtitle(cues, "UHD Blu-ray", "en", key = sub)
                a.applyTimelineFix(1.0, -24_000)
                assertEquals(-24_000L, a.sideAutoMs)
                a.showSideSubtitle(cues, "WEB-DL", "en", key = "https://subs.example/web")
                assertEquals(0L, a.sideAutoMs) // the other subtitle starts from its own timing
                assertEquals(1.0, a.sideScale, 0.0)
                a.showSideSubtitle(cues, "UHD Blu-ray", "en", key = sub)
                assertEquals(-24_000L, a.sideAutoMs) // same subtitle, same video: put back
            }
        }
        // The same subtitle on another copy of the film: not restored.
        launch("Obsession.2025.1080p.MA.WEB-DL.mkv").use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
            sc.onActivity { a -> a.showSideSubtitle(cues, "UHD Blu-ray", "en", key = sub); assertEquals(0L, a.sideAutoMs) }
        }
        // A video that can't be told apart (no release name, a changing link): nothing restored or saved.
        launch(null).use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
            sc.onActivity { a ->
                assertEquals(null, a.videoIdentity())
                a.showSideSubtitle(cues, "UHD Blu-ray", "en", key = sub); assertEquals(0L, a.sideAutoMs)
            }
        }
        launch(bluray).use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
            sc.onActivity { a -> a.showSideSubtitle(cues, "UHD Blu-ray", "en", key = sub); assertEquals(-24_000L, a.sideAutoMs) }
        }
    }
}

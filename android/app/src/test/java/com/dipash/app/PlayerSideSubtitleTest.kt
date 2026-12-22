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
        }
    }
}

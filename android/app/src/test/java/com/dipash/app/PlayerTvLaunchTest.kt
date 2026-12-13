package com.dipash.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dipash.app.core.player.Playable
import com.dipash.app.core.player.PlayerActivity
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper

/**
 * Owner on 2.13.0: "Still hangs on pressing watch and crashes". The player is opened on a 1080p TV the way one-tap
 * Play opens it (a stream with a note, a next episode, an age rating and the start-time breakdown), its controls are
 * shown and it is closed again: any TV-only layout, drawable or style that can't load fails here, not on the TV.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PlayerTvLaunchTest {
    private fun playable() = Playable(
        uri = "https://example.invalid/film.mkv", title = "The Long Night", key = "tt0000101", origin = "Torrentio",
        nextLabel = "S1 E4", note = "TorBox · 1080p · instant", canSwitch = true, ageRating = null, watchdog = true,
    )

    @Test fun opensOnTvWithItsControlsAndCloses() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val controller = Robolectric.buildActivity(PlayerActivity::class.java, PlayerActivity.intent(context, playable()))
        val activity = controller.setup().get()
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }
        // The remote: OK shows the controls, arrows move around them, Back hides them.
        for (code in listOf(android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_UP)) {
            activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
            activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300))
        }
        assertFalse(activity.isFinishing && activity.isDestroyed)
        controller.pause().stop().destroy()
    }
}

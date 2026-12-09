package com.dipash.app.core.player

import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.view.KeyEvent

/** What a remote-control key does in the player. */
enum class TvKey { TogglePlay, Play, Pause, PressPrompt, SeekBack, SeekForward, ScrubBack, ScrubForward, ShowControls, OpenTools, ClosePanel, PassThrough }

/**
 * D-pad and remote keys for TVs (Android TV, Google TV, Fire TV) and keyboards. With the controls hidden: centre plays
 * or pauses and shows the controls (or, while "Skip intro" or "Next episode" is offered, presses it), left and right
 * skip by the seek step, up and down bring the controls up. With the controls or a panel showing, keys move focus as
 * usual. Media keys work whatever is showing: play/pause, play and pause, and rewind / fast-forward, which step like
 * holding Left or Right on the seek bar ([TvScrub]: faster the longer the key is held). Menu brings up the controls,
 * then opens Cinema Tools; with a panel open it closes it. While the screen is locked keys are left alone.
 */
object TvKeys {
    fun action(keyCode: Int, controlsShowing: Boolean, locked: Boolean, panelOpen: Boolean, promptShowing: Boolean = false): TvKey {
        if (locked) return TvKey.PassThrough
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> return TvKey.TogglePlay
            KeyEvent.KEYCODE_MEDIA_PLAY -> return TvKey.Play
            KeyEvent.KEYCODE_MEDIA_PAUSE -> return TvKey.Pause
            KeyEvent.KEYCODE_MEDIA_REWIND -> return TvKey.ScrubBack
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> return TvKey.ScrubForward
            KeyEvent.KEYCODE_MENU -> return when {
                panelOpen -> TvKey.ClosePanel
                controlsShowing -> TvKey.OpenTools
                else -> TvKey.ShowControls
            }
        }
        if (panelOpen || controlsShowing) return TvKey.PassThrough
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (promptShowing) TvKey.PressPrompt else TvKey.TogglePlay
            KeyEvent.KEYCODE_SPACE -> TvKey.TogglePlay
            KeyEvent.KEYCODE_DPAD_LEFT -> TvKey.SeekBack
            KeyEvent.KEYCODE_DPAD_RIGHT -> TvKey.SeekForward
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> TvKey.ShowControls
            else -> TvKey.PassThrough
        }
    }

    /** True for the keys the seek bar scrubs with. */
    fun isScrubKey(keyCode: Int) = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
}

/**
 * Scrubbing the seek bar with the remote: each Left or Right moves 10 s; holding the key speeds up to 30 s steps
 * after about a second and 60 s steps after about two (a remote repeats roughly 20 times a second). Short videos
 * keep finer steps: never more than a twentieth of the video, and never under 5 s.
 */
object TvScrub {
    const val FINE_MS = 10_000L
    const val FAST_MS = 30_000L
    const val FASTEST_MS = 60_000L
    const val FAST_AFTER = 10
    const val FASTEST_AFTER = 30

    fun stepMs(repeatCount: Int, durationMs: Long): Long {
        val base = when {
            repeatCount >= FASTEST_AFTER -> FASTEST_MS
            repeatCount >= FAST_AFTER -> FAST_MS
            else -> FINE_MS
        }
        if (durationMs <= 0) return base
        return minOf(base, maxOf(5_000L, durationMs / 20))
    }
}

/** A gold outline while a player control has remote focus. Touch never focuses these, so phones look the same. */
object TvFocus {
    const val GOLD = 0xFFE6C27A.toInt()

    fun ring(base: Drawable, radiusPx: Float, strokePx: Int, oval: Boolean = false, color: Int = GOLD): Drawable =
        StateListDrawable().apply {
            val outline = GradientDrawable().apply {
                if (oval) shape = GradientDrawable.OVAL else cornerRadius = radiusPx
                setStroke(strokePx, color)
            }
            addState(intArrayOf(android.R.attr.state_focused), LayerDrawable(arrayOf(base, outline)))
            addState(intArrayOf(), base)
        }
}

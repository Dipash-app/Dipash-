package com.dipash.app.feature.trailer

/**
 * Settings → Appearance → "Silent trailer on title pages" (phones only, this device only; never in backups or Send my
 * setup, like the Journal switch next to it). Wi-Fi only by default.
 */
enum class SilentTrailerMode(val label: String) {
    Off("Off"), WifiOnly("Wi-Fi only"), Always("Always");

    companion object {
        val DEFAULT = WifiOnly
        fun parse(name: String?): SilentTrailerMode = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/**
 * The silent trailer on a phone's title page: the studio's official trailer (TMDB "official", the same rule as the
 * Trailer button) in YouTube's own embedded player, muted, once. These are the pure rules; the WebView is in
 * TrailerPlayer.kt.
 *
 * YouTube's rules the normal (default) mode follows (Required Minimum Functionality, Developer Policies, Player Parameters):
 * - the official IFrame player in an OS WebView, identified by the Referer (the page is loaded with [ORIGIN] as its base
 *   URL) and the `origin` player parameter with `enablejsapi=1`;
 * - YouTube's own controls, links and branding stay (no `controls=0`); nothing of ours is drawn over the player;
 * - playback starts only once the player is on screen and more than half of it is visible ([mayPlay]);
 * - at least 200 by 200 px ([bigEnough]).
 *
 * Exception: the opt-in "Zoomed trailer" setting (off by default) knowingly departs from those rules at the owner's
 * request: it crops the player's sides, hides YouTube's controls, and draws a fade, the mute button and a "YouTube"
 * label over the video. It keeps the same player, page, id check, Referer and origin, and the same start rules.
 */
object SilentTrailer {
    /** The page's base URL and the `origin` parameter: the app's id as a fully qualified URL, as YouTube suggests. */
    const val ORIGIN = "https://com.dipash.app"

    /** The page settles (Play's sources are already being fetched) before the hidden player starts loading. */
    const val SETTLE_MS = 1_500L
    /** The cover shows for this long after the page comes to the front; only then does the player take over. */
    const val SHOW_AFTER_MS = 5_000L
    /** The back button fades out at the top left this long before the player is shown (it must never be over it). */
    const val BACK_OUT_MS = 200L
    /** No "ready" from YouTube in this time: the still stays. */
    const val LOAD_TIMEOUT_MS = 15_000L
    /** Ready but not playing in this time (e.g. YouTube held it back): the still comes back. */
    const val START_TIMEOUT_MS = 10_000L

    /** YouTube video ids are 11 URL-safe characters; anything else never reaches the page. */
    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    fun validId(id: String?): Boolean = id != null && VIDEO_ID.matches(id)

    /**
     * Whether a trailer may play on this page now. Never on TV or a tablet/landscape layout, never in battery saver;
     * "Wi-Fi only" means Wi-Fi or Ethernet that isn't metered (a phone's hotspot counts as mobile data).
     */
    fun allowed(mode: SilentTrailerMode, tv: Boolean, phone: Boolean, powerSave: Boolean, unmeteredWifi: Boolean): Boolean {
        if (tv || !phone || powerSave) return false
        return when (mode) {
            SilentTrailerMode.Off -> false
            SilentTrailerMode.WifiOnly -> unmeteredWifi
            SilentTrailerMode.Always -> true
        }
    }

    /** How much of a player [height] px tall at [top] is inside the list's viewport, 0 to 1. */
    fun visibleFraction(top: Int, height: Int, viewportTop: Int, viewportBottom: Int): Float {
        if (height <= 0) return 0f
        val shown = (minOf(top + height, viewportBottom) - maxOf(top, viewportTop)).coerceIn(0, height)
        return shown.toFloat() / height
    }

    /** YouTube: no automatic playback until more than half of the player is visible. Half or less hidden stops it. */
    fun mayPlay(fraction: Float): Boolean = fraction > 0.5f

    /** YouTube: the player's viewport must be at least 200 by 200 px. */
    fun bigEnough(widthPx: Int, heightPx: Int): Boolean = widthPx >= 200 && heightPx >= 200

    /**
     * The page the WebView loads (with [ORIGIN] as its base URL, which sets the Referer). The IFrame API builds the
     * player at the page's full size; it starts muted and doesn't autoplay by itself: the app calls `dipashPlay()` once
     * the player is visible. `fs=0` (YouTube's own parameter) leaves out the full-screen button, which an embedded
     * WebView can't honour; every other control, link and the branding are YouTube's defaults. Null for a bad id.
     */
    fun page(videoId: String, zoomed: Boolean = false): String? {
        if (!validId(videoId)) return null
        return """<!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body{margin:0;padding:0;width:100%;height:100%;overflow:hidden;background:#000}#player{display:block;width:100%;height:100%;border:0}</style>
</head><body><div id="player"></div>
<script>
var player=null,ready=false,lastMuted=true;
function onYouTubeIframeAPIReady(){
 player=new YT.Player('player',{width:'100%',height:'100%',videoId:'$videoId',
  playerVars:{${playerVars(zoomed).joinToString(",") { (k, v) -> "$k:$v" }}},
  events:{
   onReady:function(){ready=true;player.mute();Dipash.ready();},
   onStateChange:function(e){Dipash.state(e.data);},
   onError:function(e){Dipash.failed(String(e.data));}
  }});
 setInterval(function(){if(!ready)return;var m=player.isMuted();if(m!==lastMuted){lastMuted=m;Dipash.muted(m);}},700);
}
function dipashPlay(){if(ready){player.playVideo();}}
function dipashMute(m){if(!ready)return;if(m){player.mute();}else{player.unMute();}lastMuted=m;}
function dipashStop(){if(ready){player.stopVideo();}}
</script>
<script src="https://www.youtube.com/iframe_api" onerror="Dipash.failed('load')"></script>
</body></html>"""
    }

    /**
     * The player parameters, as JavaScript values. Normally no `controls=0`: YouTube's controls stay. Only the opt-in
     * zoomed trailer ([zoomed], which knowingly departs from YouTube's rules at the owner's request) hides them, with
     * YouTube's own `controls=0` and `disablekb=1`.
     */
    fun playerVars(zoomed: Boolean = false): List<Pair<String, String>> = listOf(
        "autoplay" to "0",
        "mute" to "1",
        "playsinline" to "1",
        "enablejsapi" to "1",
        "origin" to "'$ORIGIN'",
        "fs" to "0",
        "rel" to "0",
    ) + (if (zoomed) listOf("controls" to "0", "disablekb" to "1") else emptyList())

    /** The trailer on YouTube itself, opened outside the app from the zoomed trailer's "YouTube" label. Null for a bad id. */
    fun watchUrl(videoId: String): String? = if (validId(videoId)) "https://www.youtube.com/watch?v=$videoId" else null
}

/**
 * Where the trailer is on the page. [Loading] and [Cued] have a hidden player (laid out, not drawn) while the cover
 * shows; [Cued] waits for the cover's 5 seconds. Only [Playing] shows the mute button; [Done] lasts for this visit.
 */
enum class TrailerPhase { Waiting, Loading, Cued, Starting, Playing, Done }

sealed interface TrailerEvent {
    /** Settled, allowed, and more than half of the player visible: build the (hidden) player. */
    data object Load : TrailerEvent
    /** YouTube's onReady. */
    data object Ready : TrailerEvent
    /** The cover's 5 seconds are over (and more than half of the player is visible): show the player. */
    data object Show : TrailerEvent
    /** YouTube's onStateChange: -1 unstarted, 0 ended, 1 playing, 2 paused, 3 buffering, 5 cued. */
    data class State(val code: Int) : TrailerEvent
    /** YouTube's onError (region block, embedding off, removed…), the page failing to load, or a timeout. */
    data object Failed : TrailerEvent
    /** Half or more of the player scrolled out of view. */
    data object Hidden : TrailerEvent
    /** The page went to the background or another screen opened on top. */
    data object Leave : TrailerEvent
    /** Watch (one-tap Play) was pressed. */
    data object Watch : TrailerEvent
}

object TrailerMachine {
    fun next(p: TrailerPhase, e: TrailerEvent): TrailerPhase = when {
        p == TrailerPhase.Done -> TrailerPhase.Done
        e is TrailerEvent.Watch || e is TrailerEvent.Failed -> TrailerPhase.Done
        // Not started yet: nothing to stop; it may still start once the page is back and settled.
        e is TrailerEvent.Leave || e is TrailerEvent.Hidden -> if (p == TrailerPhase.Waiting) p else TrailerPhase.Done
        e is TrailerEvent.Load -> if (p == TrailerPhase.Waiting) TrailerPhase.Loading else p
        e is TrailerEvent.Ready -> if (p == TrailerPhase.Loading) TrailerPhase.Cued else p
        e is TrailerEvent.Show -> if (p == TrailerPhase.Cued) TrailerPhase.Starting else p
        e is TrailerEvent.State && e.code == 0 -> TrailerPhase.Done
        e is TrailerEvent.State && e.code == 1 -> if (p == TrailerPhase.Starting) TrailerPhase.Playing else p
        else -> p
    }

    /** The cover shows sharp, with nothing over it but the back button (no player is shown). */
    fun showsStill(p: TrailerPhase) = !playerShown(p)
    /** A WebView exists (it is destroyed in every other phase). */
    fun hasPlayer(p: TrailerPhase) = p == TrailerPhase.Loading || p == TrailerPhase.Cued || p == TrailerPhase.Starting || p == TrailerPhase.Playing
    /** The cover behind is blurred and darker: exactly while the player is shown. */
    fun blursCover(p: TrailerPhase) = playerShown(p)
    /** The WebView is shown (in Loading and Cued it is laid out but invisible, under nothing). */
    fun playerShown(p: TrailerPhase) = p == TrailerPhase.Starting || p == TrailerPhase.Playing
    fun showsMute(p: TrailerPhase) = p == TrailerPhase.Playing
}

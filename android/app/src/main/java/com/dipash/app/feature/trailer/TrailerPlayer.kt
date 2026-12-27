package com.dipash.app.feature.trailer

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** What the device allows right now, read when a title page opens (see [SilentTrailer.allowed]). */
object TrailerConditions {
    fun powerSave(context: Context): Boolean =
        runCatching { context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true }.getOrDefault(true)

    fun unmeteredWifi(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(false)
}

/** The trailer on one title page: its phase (a finished trailer stays finished when coming back to the page) and sound. */
@Stable
class TrailerState internal constructor(initial: TrailerPhase) {
    var phase by mutableStateOf(initial)
        private set
    var muted by mutableStateOf(true)
        internal set
    /**
     * The player is about to be shown: the back button at the top left (where the player will be) fades out first, and
     * only then is the player made visible. It comes back once the player is hidden or gone.
     */
    var showing by mutableStateOf(false)
        internal set
    internal var view: WebView? = null

    /** The back button may float at the top left: no player is shown there and none is about to be. */
    val backOnTop: Boolean get() = !showing && !TrailerMachine.playerShown(phase)

    fun send(e: TrailerEvent) {
        val n = TrailerMachine.next(phase, e)
        if (n == phase) return
        phase = n
        if (n == TrailerPhase.Done) { muted = true; showing = false }
    }

    internal fun js(code: String) { view?.evaluateJavascript(code, null) }

    /** The mute button: YouTube's own mute()/unMute(); the phone's media volume still applies. */
    fun toggleSound() {
        if (phase != TrailerPhase.Playing) return
        muted = !muted
        js("dipashMute(${muted})")
    }
}

/** One state per trailer; a trailer that already played (or failed) on this page doesn't start again when coming back. */
@Composable
fun rememberTrailerState(videoId: String?): TrailerState {
    var done by rememberSaveable(videoId) { mutableStateOf(false) }
    val state = androidx.compose.runtime.remember(videoId) { TrailerState(if (done) TrailerPhase.Done else TrailerPhase.Waiting) }
    LaunchedEffect(state) { snapshotFlow { state.phase }.first { it == TrailerPhase.Done }; done = true }
    return state
}

/**
 * Drives [state]: waits for the page to settle and be in front, loads the hidden player only while more than half of it
 * is visible ([fraction]), shows it once the cover has had its 5 seconds in front ([SilentTrailer.SHOW_AFTER_MS]), stops
 * it when half or more scrolls away, when the page leaves the front, and on timeouts.
 */
@Composable
fun TrailerDriver(state: TrailerState, videoId: String?, fraction: () -> Float) {
    if (videoId == null || !SilentTrailer.validId(videoId)) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentFraction by rememberUpdatedState(fraction)
    // When the page came to the front (the cover's 5 seconds count from here).
    val frontSince = androidx.compose.runtime.remember(state) { longArrayOf(0L) }
    // Background, another screen on top, the player or YouTube opening: stop and destroy (it doesn't restart).
    DisposableEffect(lifecycle, state) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) state.send(TrailerEvent.Leave) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state, state.phase) {
        when (state.phase) {
            TrailerPhase.Waiting -> {
                // Off the critical path: only once the page is in front and has settled, and only while visible enough.
                lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
                frontSince[0] = android.os.SystemClock.uptimeMillis()
                delay(SilentTrailer.SETTLE_MS)
                lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
                snapshotFlow { SilentTrailer.mayPlay(currentFraction()) }.first { it }
                state.send(TrailerEvent.Load)
            }
            TrailerPhase.Loading -> { delay(SilentTrailer.LOAD_TIMEOUT_MS); state.send(TrailerEvent.Failed) }
            TrailerPhase.Cued -> {
                // Ready and hidden: the cover keeps its 5 seconds in front, then the back button leaves the top left
                // before the player is shown there.
                val left = SilentTrailer.SHOW_AFTER_MS - (android.os.SystemClock.uptimeMillis() - frontSince[0])
                if (left > 0) delay(left)
                lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
                snapshotFlow { SilentTrailer.mayPlay(currentFraction()) }.first { it }
                state.showing = true
                delay(SilentTrailer.BACK_OUT_MS)
                state.send(TrailerEvent.Show)
            }
            TrailerPhase.Starting -> {
                // The player is shown from this frame; playback is asked for only once it is on screen and over half visible.
                androidx.compose.runtime.withFrameNanos { }
                androidx.compose.runtime.withFrameNanos { }
                if (SilentTrailer.mayPlay(currentFraction())) state.js("dipashPlay()") else state.send(TrailerEvent.Hidden)
                delay(SilentTrailer.START_TIMEOUT_MS)
                state.send(TrailerEvent.Failed)
            }
            else -> Unit
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { SilentTrailer.mayPlay(currentFraction()) }.collect { visible -> if (!visible) state.send(TrailerEvent.Hidden) }
    }
}

/**
 * YouTube's embedded player in a plain WebView of a fixed size. In the normal mode nothing is drawn over it (the opt-in
 * zoomed trailer draws its fade and buttons over it, in siblings), and in both modes nothing composites it offscreen: no alpha, no graphicsLayer, no fade, no shared-element transition, no view layer (WebView
 * content inside an offscreen layer is the likely cause of the black strips in 0.9–0.11). While loading it is laid out
 * but INVISIBLE (not drawn at all) and the still shows beside nothing; YouTube is asked to play only once it is shown.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun TrailerWebView(
    state: TrailerState, videoId: String, modifier: Modifier = Modifier,
    /**
     * Zoomed trailer only (opt-in; departs from YouTube's rules at the owner's request): the WebView's own size and left
     * edge in px, larger than this view, which clips it with a plain rectangular bound (a FrameLayout clipping its child),
     * so no CSS scaling, layer or rounded clip is involved.
     */
    zoom: TrailerZoomPx? = null,
) {
    val html = SilentTrailer.page(videoId, zoomed = zoom != null) ?: return
    val shown = TrailerMachine.playerShown(state.phase)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            // Android System WebView can be missing, disabled or in the middle of an update, and then creating or setting
            // up a WebView throws. That must never take the title page down: report Failed (the cover stays) and put an
            // empty view in its place.
            var made: WebView? = null
            TrailerGuard.build(onFailed = {
                made?.let { w -> runCatching { w.destroy() } }
                if (state.view === made) state.view = null
                Handler(Looper.getMainLooper()).post { state.send(TrailerEvent.Failed) }
            }) {
            WebView(context).also { made = it }.apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                visibility = View.INVISIBLE
                setBackgroundColor(android.graphics.Color.BLACK)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                settings.javaScriptEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.setSupportMultipleWindows(false)
                settings.javaScriptCanOpenWindowsAutomatically = false
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    // YouTube's links (title, logo, "Watch on YouTube") open outside the app, never inside this player.
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (!request.isForMainFrame) return false
                        val url = request.url ?: return true
                        if (url.toString().startsWith(SilentTrailer.ORIGIN)) return false
                        if (url.scheme == "https" || url.scheme == "http") {
                            runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                        return true
                    }
                    // The WebView's renderer crashing must not take the app with it: back to the still.
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        Handler(Looper.getMainLooper()).post { state.send(TrailerEvent.Failed) }
                        return true
                    }
                }
                val main = Handler(Looper.getMainLooper())
                addJavascriptInterface(TrailerBridge(main, state), "Dipash")
                state.view = this
                loadDataWithBaseURL("${SilentTrailer.ORIGIN}/", html, "text/html", "utf-8", null)
            }
            }?.let { web ->
                if (zoom == null) web
                else ZoomWindow(context).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    addView(web, android.widget.FrameLayout.LayoutParams(zoom.width, zoom.height).apply { leftMargin = zoom.left; topMargin = zoom.top })
                }
            } ?: View(context)
        },
        update = { v -> webOf(v)?.visibility = if (shown) View.VISIBLE else View.INVISIBLE },
        onRelease = { v ->
            val w = webOf(v) ?: return@AndroidView
            if (state.view === w) state.view = null
            runCatching {
                w.evaluateJavascript("dipashStop()", null)
                w.stopLoading()
                w.onPause()
                w.loadUrl("about:blank")
                w.removeJavascriptInterface("Dipash")
                w.webViewClient = WebViewClient()
            }
            runCatching { w.destroy() }
        },
    )
}

/** The zoomed trailer's WebView size, left and top edges (negative: cut off), in px. */
data class TrailerZoomPx(val width: Int, val height: Int, val left: Int, val top: Int = 0)

/**
 * The zoomed trailer's window: a FrameLayout whose larger WebView child is clipped to the window with a plain rectangle
 * (canvas.clipRect; clipChildren alone clips a child to its own bounds, not the parent's), so nothing of the video draws
 * outside the header. No outline, rounded or offscreen clip.
 */
private class ZoomWindow(context: Context) : android.widget.FrameLayout(context) {
    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        val save = canvas.save()
        canvas.clipRect(0, 0, width, height)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
    }
}

private fun webOf(v: View): WebView? = v as? WebView ?: ((v as? ViewGroup)?.takeIf { it.childCount > 0 }?.getChildAt(0) as? WebView)

/** Creating the player can fail on a phone whose Android System WebView is missing, disabled or updating. */
object TrailerGuard {
    /**
     * Runs [create]; if it throws anything but the VM running out of memory or stack, [onFailed] runs once and the
     * result is null, so the caller keeps the cover instead of crashing the page.
     */
    inline fun <T : Any> build(onFailed: () -> Unit, create: () -> T): T? = try {
        create()
    } catch (e: VirtualMachineError) {
        throw e
    } catch (e: Throwable) {
        onFailed()
        null
    }
}

/** What the page reports back. Only numbers and YouTube's error codes come in; nothing goes out. */
private class TrailerBridge(private val main: Handler, private val state: TrailerState) {
    @JavascriptInterface fun ready() { main.post { state.send(TrailerEvent.Ready) } }
    @JavascriptInterface fun state(code: Int) { main.post { state.send(TrailerEvent.State(code)) } }
    @JavascriptInterface fun failed(@Suppress("UNUSED_PARAMETER") code: String) { main.post { state.send(TrailerEvent.Failed) } }
    @JavascriptInterface fun muted(m: Boolean) {
        main.post { if (state.phase == TrailerPhase.Playing) state.muted = m }
    }
}

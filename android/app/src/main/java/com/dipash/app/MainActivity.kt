package com.dipash.app

import android.app.SearchManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.KeyEvent
import androidx.lifecycle.lifecycleScope
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.player.PlayerActivity
import com.dipash.app.core.tv.TvDeepLink
import com.dipash.app.core.tv.TvRemote
import com.dipash.app.core.tv.VoiceSearch
import com.dipash.app.feature.watch.toPlayable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.design.DipashTheme
import com.dipash.app.core.design.paletteFor
import com.dipash.app.navigation.DipashNav
import com.dipash.app.navigation.isArtworkScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A card on the TV home screen's Watch Next row, or a search from the system; not again after a rotation.
        if (savedInstanceState == null) handleLaunch(intent)
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        setContent {
            // The last known look first (read synchronously), so a Journal or Lumière user doesn't see the default
            // look flash before DataStore answers; the copy follows every change. Nothing copied yet (a new install's
            // first start): nothing is drawn over the window's dark background until the settings answer, which
            // decide first whether this is a new install (Cinema Journal on; see FirstStart).
            val firstLook = remember { com.dipash.app.core.data.settings.LookMirror.initialOrNull(this@MainActivity) }
            LaunchedEffect(Unit) {
                container.settings.settings.collect { s -> withContext(Dispatchers.IO) { com.dipash.app.core.data.settings.LookMirror.remember(this@MainActivity, s) } }
            }
            FirstLookGate(firstLook, container.settings.settings) { settings ->
            val systemDark = isSystemInDarkTheme()
            val dark = settings.look.palette(systemDark).dark
            var route by remember { mutableStateOf<String?>(null) }
            // Over artwork the icons follow the picture (light, or dark on a bright tall cover); elsewhere the page: light in
            // dark mode, dark on light pages, also once a page's header picture has scrolled away from under them.
            val art = com.dipash.app.core.design.components.StatusBarArt
            val lightIcons = art.lightIcons(dark, isArtworkScreen(route), art.over, art.lightIcons)
            LaunchedEffect(lightIcons, dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (lightIcons) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
            }
            val config = LocalConfiguration.current
            val tv = (config.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
            DipashTheme(settings.themeMode, settings.accent, wide = config.screenWidthDp >= 600, tv = tv, journal = settings.journal && (tv || config.smallestScreenWidthDp < 600), journalPalette = settings.journalPalette, look = settings.look) {
                androidx.compose.runtime.CompositionLocalProvider(com.dipash.app.core.design.components.LocalTv provides tv) {
                    DipashNav(version) { route = it }
                    CrashReport()
                    if (settings.frameMeter) com.dipash.app.core.diagnostics.FrameMeter(window)
                }
            }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunch(intent)
    }

    /** The remote's search key opens Search from anywhere in the app (the player handles its own keys). */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (TvRemote.opensSearch(event.keyCode)) {
            if (event.action == KeyEvent.ACTION_UP) container.pendingSearch.value = ""
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onSearchRequested(): Boolean {
        container.pendingSearch.value = ""
        return true
    }

    /**
     * Only two kinds of outside request do anything:
     *  - Watch Next cards (dipash://play/<key>, dipash://title/<type>/<id>, see [TvDeepLink]): a card for something
     *    in this device's history resumes it (the user chose the card); a title card opens its page. Unknown keys are
     *    ignored.
     *  - A system search (android.intent.action.SEARCH): its text goes into Search; nothing else happens.
     */
    private fun handleLaunch(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_VIEW -> when (val target = TvDeepLink.parse(intent.dataString)) {
                is TvDeepLink.Target.Resume -> lifecycleScope.launch {
                    val entry = withContext(Dispatchers.IO) { runCatching { container.playback.get(target.key) }.getOrNull() } ?: return@launch
                    when {
                        entry.uri.isNotEmpty() && !entry.finished -> PlayerActivity.start(this@MainActivity, entry.toPlayable())
                        entry.imdbId != null -> container.pendingRoute.value =
                            "details/${if (entry.episode != null) TitleType.Series.key else TitleType.Movie.key}/${Uri.encode(entry.imdbId)}"
                    }
                }
                is TvDeepLink.Target.Title -> container.pendingRoute.value = "details/${target.type}/${Uri.encode(target.id)}"
                null -> Unit
            }
            Intent.ACTION_SEARCH, ASSISTANT_SEARCH -> container.pendingSearch.value = VoiceSearch.clean(intent.getStringExtra(SearchManager.QUERY)) ?: ""
        }
    }

    private companion object {
        /** "Search for … in Dipash" from the Google Assistant. */
        const val ASSISTANT_SEARCH = "com.google.android.gms.actions.SEARCH_ACTION"
    }
}

/**
 * Draws [content] with the settings: from [first] (the look copy) at once, or, when nothing was copied yet (a new
 * install's first start), only once [settings] answer, so the first frame drawn is already the right design.
 */
@androidx.compose.runtime.Composable
internal fun FirstLookGate(
    first: com.dipash.app.core.data.settings.AppSettings?,
    settings: kotlinx.coroutines.flow.Flow<com.dipash.app.core.data.settings.AppSettings>,
    content: @androidx.compose.runtime.Composable (com.dipash.app.core.data.settings.AppSettings) -> Unit,
) {
    val current by settings.collectAsStateWithLifecycle(first)
    current?.let { content(it) }
}

/** After a crash: what failed and where, large enough to photograph from the sofa; nothing is sent anywhere. */
@androidx.compose.runtime.Composable
private fun CrashReport() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var text by remember { mutableStateOf(if (com.dipash.app.core.diagnostics.CrashLog.crashedLastTime) com.dipash.app.core.diagnostics.CrashLog.last(context) else null) }
    val t = text ?: return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { text = null },
        title = { androidx.compose.material3.Text(if (com.dipash.app.core.diagnostics.CrashLog.isFreeze(t)) "Dipash froze" else "Dipash closed unexpectedly") },
        text = {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                androidx.compose.material3.Text("Take a photo of this and send it, so the cause can be found.")
                androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(androidx.compose.ui.unit.Dp(12f)))
                androidx.compose.material3.Text(com.dipash.app.core.diagnostics.CrashLog.summary(t), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp))
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { com.dipash.app.core.diagnostics.CrashLog.clear(context); text = null }) { androidx.compose.material3.Text("Done") } },
    )
}

package com.dipash.app.feature.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** What a TV page says about itself in its left pane. */
data class TvPageInfo(val title: String, val blurb: String)

/** True inside a [TvPage]: the screen's own back arrow and title are left out (the left pane names it; Back works). */
val LocalInTvPage = compositionLocalOf { false }

/**
 * The TV layout for account, sign-in, setup and list screens (stage 5), as TV settings apps lay them out: the page's
 * name and what it is for on the left, its controls on the right at a width that reads well from a sofa, instead of
 * a phone page stretched across the screen. The remote starts on the first control on the right.
 */
@Composable
fun TvPage(info: TvPageInfo, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val right = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxSize().background(c.background).testTag("tvPage")) {
        Column(
            Modifier.width(340.dp).fillMaxHeight().background(c.onBackground.copy(alpha = 0.04f)).padding(start = TvDims.edge, end = 28.dp, top = 56.dp),
        ) {
            Text(info.title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold), color = c.onBackground, modifier = Modifier.testTag("tvPageTitle"))
            Spacer(Modifier.height(14.dp))
            Text(info.blurb, style = MaterialTheme.typography.bodyLarge, color = c.onBackground.copy(alpha = 0.7f))
            Spacer(Modifier.weight(1f))
            Text("Back returns", style = MaterialTheme.typography.labelLarge, color = c.onBackground.copy(alpha = 0.45f), modifier = Modifier.padding(bottom = 36.dp))
        }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopStart) {
            Box(
                Modifier.widthIn(max = 760.dp).fillMaxHeight().padding(start = 24.dp, top = 24.dp)
                    .focusRequester(right).onFocusChanged { hasFocus = it.hasFocus }.focusGroup(),
            ) {
                CompositionLocalProvider(LocalInTvPage provides true) { content() }
            }
        }
    }
    // Unless the screen put the remote somewhere itself, it starts on the first control.
    LaunchedEffect(Unit) { delay(150); if (!hasFocus) runCatching { right.requestFocus() } }
}

/** The left-pane words for each screen that uses [TvPage], by route. */
fun tvPageFor(route: String): TvPageInfo? = when (route) {
    "passport" -> TvPageInfo("Cinema passport", "What you have watched, in numbers: countries, languages, decades and the stamps you have earned.")
    "tmdb" -> TvPageInfo("TMDB", "Your own TMDB key adds cast photos, recommendations, collections, people and more to every title.")
    "mdblist" -> TvPageInfo("MDBList", "Your MDBList key adds scores from more rating sites to title pages.")
    "opensubtitles" -> TvPageInfo("OpenSubtitles", "Your OpenSubtitles key finds subtitles in your languages when a stream has none.")
    "trakt" -> TvPageInfo("Trakt", "Keep what you watch in step with Trakt. Sign in with a code on your phone.")
    "debrid" -> TvPageInfo("Real-Debrid", "Connect your Real-Debrid account to play cached torrents instantly.")
    "torbox" -> TvPageInfo("TorBox", "Connect your TorBox account to play cached torrents instantly.")
    "alldebrid" -> TvPageInfo("AllDebrid", "Connect your AllDebrid account to play cached torrents instantly.")
    "premiumize" -> TvPageInfo("Premiumize", "Connect your Premiumize account to play cached torrents instantly.")
    "addons" -> TvPageInfo("Add-ons", "Stremio and Nuvio compatible add-ons find streams and catalogues. Install by link, turn them on or off, and set their order.")
    "connect" -> TvPageInfo("Your devices", "Pair this TV with your phone or tablet to hand over what you are watching and use the phone as a remote.")
    "setup/receive" -> TvPageInfo("Set up from a phone", "Copy settings, add-ons and accounts from a device you already set up, without typing on the TV.")
    "setup/send" -> TvPageInfo("Set up another device", "Send this device's settings, add-ons and accounts to another one nearby.")
    "remote/{id}" -> TvPageInfo("Remote", "Control what is playing on your other device.")
    "source/{id}" -> TvPageInfo("Your source", "Browse your own server or network share and play from it.")
    "playlists" -> TvPageInfo("Playlists", "M3U and M3U8 playlists you added, with their channels and videos.")
    "capsule/{type}/{key}" -> TvPageInfo("Memory capsule", "When you watched it, the lines you saved, and how it felt.")
    else -> null
}

package com.dipash.app.core.design.components

import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import com.dipash.app.container
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * One-tap Play for a film, from a cover's long-press menu. Only screens that can start one-tap Play (they own a
 * stream screen) provide it; elsewhere the menu has no Play item. Called with an IMDb-keyed title.
 */
val LocalCoverPlay = compositionLocalOf<((Title) -> Unit)?> { null }

/** IMDb ids already looked up for TMDB-listed titles ("tmdb:movie:603" → "tt0133093"), for as long as the app runs. */
private val knownIds = java.util.concurrent.ConcurrentHashMap<String, String>()

/**
 * The key Dipash keeps a title under: its IMDb id when it has one, as the title page uses. Titles from TMDB lists
 * are looked up once (needs the user's TMDB key); if that fails the TMDB id is used as is.
 */
private suspend fun libraryKey(title: Title, tmdb: Tmdb): String {
    if (title.id.startsWith("tt")) return title.id
    knownIds[title.id]?.let { return it }
    val (type, n) = Tmdb.parseTitleId(title.id) ?: return title.id
    val imdb = runCatching { tmdb.imdbId(type, n) }.getOrNull()?.takeIf { it.startsWith("tt") } ?: return title.id
    knownIds[title.id] = imdb
    return imdb
}

/**
 * Long-press menu for a cover: Open, Play (films, where the screen can start it), My List, Favourite, Mark watched
 * (films) and Share. Changes go to the same library and watched history as the title page, and to Trakt when it is
 * connected. Only composed while open, so a closed card touches nothing.
 */
@Composable
fun TitleMenu(title: Title, expanded: Boolean, onDismiss: () -> Unit, onOpen: () -> Unit) {
    if (!expanded) return
    val context = LocalContext.current
    val app = context.container
    val scope = rememberCoroutineScope()
    val play = LocalCoverPlay.current
    var key by remember(title.id) { mutableStateOf(if (title.id.startsWith("tt")) title.id else knownIds[title.id]) }
    LaunchedEffect(title.id) { if (key == null) key = libraryKey(title, app.tmdb) }
    val entry by remember(key) { key?.let { app.library.state(it) } ?: flowOf(null) }.collectAsState(null)
    var watched by remember(key) { mutableStateOf(false) }
    val movie = title.type == TitleType.Movie
    LaunchedEffect(key) { key?.let { k -> if (movie) watched = app.playback.get(k)?.finished == true } }
    val listed = entry?.watchlist == true
    val favourite = entry?.favourite == true

    /** Runs [change] on the title under its library key (looked up first if needed), then closes the menu. */
    fun act(change: suspend (Title) -> Unit) {
        onDismiss()
        app.appScope.launch {
            val k = key ?: libraryKey(title, app.tmdb)
            change(title.copy(id = k))
        }
    }

    DropdownMenu(expanded, onDismiss, Modifier.widthIn(min = 220.dp)) {
        Text(
            listOfNotNull(title.name, title.year?.take(9)).joinToString(" · "),
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider()
        if (movie && play != null) Item("Play", Icons.Filled.PlayArrow) {
            onDismiss()
            scope.launch {
                val k = key ?: libraryKey(title, app.tmdb)
                if (k.startsWith("tt")) play(title.copy(id = k)) else onOpen() // No IMDb id: no streams to ask for.
            }
        }
        Item("Open", Icons.Filled.Info) { onDismiss(); onOpen() }
        Item(if (listed) "Remove from My List" else "Add to My List", if (listed) Icons.Filled.Check else Icons.Filled.Add) {
            val want = !listed
            act { t ->
                // Set, not flip: the shown state may have been read before the IMDb id was known.
                if ((app.library.get(t.id)?.watchlist == true) != want) app.library.toggleWatchlist(t)
                app.traktSync.watchlistChanged(t.id, t.type, want)
            }
        }
        Item(if (favourite) "Remove from favourites" else "Add to favourites", if (favourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder) {
            val want = !favourite
            act { t -> if ((app.library.get(t.id)?.favourite == true) != want) app.library.toggleFavourite(t) }
        }
        if (movie) Item(if (watched) "Mark as not watched" else "Mark as watched", if (watched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle) {
            val want = !watched
            act { t ->
                app.playback.setWatched(t.id, t.name, want)
                app.traktSync.watchedChanged(t.id, want)
            }
        }
        Item("Share", Icons.Filled.Share) {
            onDismiss()
            scope.launch {
                val k = key ?: libraryKey(title, app.tmdb)
                val link = when {
                    k.startsWith("tt") -> "https://www.imdb.com/title/$k/"
                    else -> Tmdb.parseTitleId(k)?.let { (t, n) -> "https://www.themoviedb.org/${if (t == TitleType.Movie) "movie" else "tv"}/$n" }
                }
                val text = listOfNotNull(listOfNotNull(title.name, title.year?.take(9)?.let { "($it)" }).joinToString(" "), link).joinToString("\n")
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

@Composable
private fun Item(text: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, null) }, onClick = onClick)
}

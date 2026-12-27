package com.dipash.app.core.design.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow

/**
 * Whether header artwork is behind the status bar right now, so its clock and icons stay light. On a light page they
 * turn dark once the picture has scrolled away (owner: white clock unreadable on the pale Sources page). Pages with
 * header art report it with [ReportStatusBarArt]; MainActivity reads [over].
 */
object StatusBarArt {
    var over by mutableStateOf(true)
        internal set

    /**
     * Over a phone's tall cover: whether its clock and icons are light (true) or dark (false), chosen from the cover's
     * own top; null leaves the usual rule (light over art). Set and cleared by the page that owns it ([owner]).
     */
    var lightIcons by mutableStateOf<Boolean?>(null)
        private set
    private var owner: Any? = null

    fun setLightIcons(owner: Any, light: Boolean?) { this.owner = owner; lightIcons = light }
    fun clearLightIcons(owner: Any) { if (this.owner === owner) { this.owner = null; lightIcons = null } }

    /** The status bar's icons: over art they follow the art ([art], null meaning light), elsewhere the page ([dark]). */
    fun lightIcons(dark: Boolean, artworkScreen: Boolean, over: Boolean, art: Boolean?): Boolean =
        if (artworkScreen && over) art ?: true else dark

    /** Art is behind the status bar while at least half of the first item (the header picture) is still on screen. */
    fun overArt(hasArt: Boolean, firstIndex: Int, firstOffset: Int, firstSize: Int): Boolean =
        hasArt && firstIndex == 0 && (firstSize <= 0 || firstOffset < firstSize / 2)
}

/** Reports whether [list]'s first item, header art (when [hasArt]), is still behind the status bar. */
@Composable
fun ReportStatusBarArt(list: LazyListState, hasArt: Boolean = true) {
    LaunchedEffect(list, hasArt) {
        snapshotFlow {
            val first = list.layoutInfo.visibleItemsInfo.firstOrNull()
            StatusBarArt.overArt(hasArt, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, if (first?.index == 0) first.size else 0)
        }.collect { StatusBarArt.over = it }
    }
}

package com.dipash.app.feature.tv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Where the remote was on a TV screen, by name ("play", "ep:1:3", "cast:4"), kept with the screen so Back from the
 * page on top (sources, a person) puts the focus on the same thing again.
 */
class TvFocusKeys {
    private val map = HashMap<String, FocusRequester>()
    operator fun get(key: String): FocusRequester = map.getOrPut(key) { FocusRequester() }
    fun has(key: String) = map.containsKey(key)
}

/**
 * A sideways row for the remote. Coming into it lands on the item last focused in it (or [startAt] the first time),
 * not on whichever item happens to sit under the focus; only an item on screen can take it, otherwise the first one
 * on screen does. [content] gets the modifier to put on its focusable item.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun <T> TvFocusRow(
    items: List<T>,
    key: (T) -> Any,
    tag: String,
    modifier: Modifier = Modifier,
    startAt: Int = 0,
    spacing: Dp = 14.dp,
    edge: Dp = TvDims.edge,
    onRowFocused: () -> Unit = {},
    content: @Composable (index: Int, item: T, itemModifier: Modifier) -> Unit,
) {
    val start = startAt.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = (start - 1).coerceAtLeast(0))
    val requesters = remember(tag) { HashMap<Int, FocusRequester>() }
    val keys = remember(items) { com.dipash.app.core.design.components.uniqueKeys(items, key) }
    var last by rememberSaveable(tag) { mutableStateOf(start) }
    // A new start (another season's next episode) moves the row there.
    LaunchedEffect(start) { if (start > 0 && rowState.layoutInfo.visibleItemsInfo.none { it.index == start }) rowState.scrollToItem((start - 1).coerceAtLeast(0)) }
    LazyRow(
        state = rowState,
        modifier = modifier.fillMaxWidth()
            .focusProperties {
                enter = {
                    val visible = rowState.layoutInfo.visibleItemsInfo
                    val target = last.takeIf { i -> visible.any { it.index == i } } ?: rowState.firstVisibleItemIndex
                    requesters[target] ?: FocusRequester.Default
                }
            }
            .onFocusChanged { if (it.hasFocus) onRowFocused() }
            .focusGroup()
            .testTag(tag),
        contentPadding = PaddingValues(horizontal = edge, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        itemsIndexed(items, key = { i, _ -> keys[i] }) { i, item ->
            content(
                i, item,
                Modifier.focusRequester(requesters.getOrPut(i) { FocusRequester() })
                    .onFocusChanged { if (it.isFocused) last = i },
            )
        }
    }
}

/**
 * Inside a tv-material Surface, Card or Button: lets phone-style Text and Icon take the surface's own content colour
 * (white on the page, black when focused), which they would otherwise not see.
 */
@Composable
internal fun TvContent(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides androidx.tv.material3.LocalContentColor.current,
        content = content,
    )
}

/** Widens a row by [x] on both sides past its parent's padding, so a scrolling row runs to the screen's edges. */
internal fun Modifier.tvBleed(x: Dp): Modifier = layout { m, c ->
    val px = x.roundToPx()
    val wide = if (c.hasBoundedWidth) c.copy(minWidth = c.minWidth + 2 * px, maxWidth = c.maxWidth + 2 * px) else c
    val p = m.measure(wide)
    val w = if (c.hasBoundedWidth) c.maxWidth else p.width
    layout(w, p.height) { p.place(-px, 0) }
}

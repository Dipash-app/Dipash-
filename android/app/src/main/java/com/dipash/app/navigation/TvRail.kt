package com.dipash.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The TV menu's width while closed (icons only); content starts after it. */
val TV_RAIL_WIDTH = 76.dp

/**
 * The TV side menu: icons only, always the same width, so it never covers the page (owner: "just the icons are
 * enough"). Left into the menu lands on the tab you are on; the focused icon sits in a white circle, the current tab's
 * icon is gold. The names stay as content descriptions for TalkBack.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun TvRail(
    route: String?,
    onTab: (Tab) -> Unit,
    requesters: Map<Tab, FocusRequester>,
    onFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val current = Tab.entries.firstOrNull { it.route == route }
    // Back while the remote is in the menu (drawn after the pages, so it comes before their own Back).
    var inside by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = inside && onBack != null) { onBack?.invoke() }
    Box(
        modifier.fillMaxHeight().width(TV_RAIL_WIDTH)
            .background(Brush.horizontalGradient(0f to c.background.copy(alpha = 0.85f), 1f to Color.Transparent))
            .onFocusChanged { inside = it.hasFocus; onFocus(it.hasFocus) }
            .then(if (onRight != null) Modifier.onPreviewKeyEvent {
                if (it.key != androidx.compose.ui.input.key.Key.DirectionRight) false
                else { if (it.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) onRight(); true }
            } else Modifier)
            .then(current?.let { t -> Modifier.focusProperties { enter = { requesters.getValue(t) } } } ?: Modifier)
            .focusGroup()
            .testTag("tvRail"),
    ) {
        Column(
            Modifier.fillMaxHeight().padding(start = 14.dp, top = 27.dp, bottom = 27.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Tab.entries.forEach { tab ->
                val selected = tab == current
                var focused by remember { mutableStateOf(false) }
                val fg = when { focused -> Color.Black; selected -> c.primary; else -> c.onBackground.copy(alpha = 0.75f) }
                androidx.tv.material3.Surface(
                    onClick = { onTab(tab) },
                    modifier = Modifier.size(48.dp)
                        .focusRequester(requesters.getValue(tab))
                        .onFocusChanged { focused = it.isFocused }
                        .semantics { this.selected = selected }
                        .testTag("tvRailItem:" + tab.route),
                    shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(CircleShape),
                    colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent, focusedContainerColor = Color.White,
                        contentColor = fg, focusedContentColor = Color.Black,
                    ),
                    scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        // "Search" on TV (the phone's Discover tab: search plus browsing).
                        val label = if (tab == Tab.Discover) "Search" else tab.label
                        Icon(if (selected || focused) tab.selectedIcon else tab.icon, label, tint = fg, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

package com.dipash.app.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
private val TV_RAIL_OPEN = 230.dp

/**
 * The TV side menu: icons only while the remote is elsewhere, opening over the page with the names when the remote
 * moves Left into it, and closing again when it leaves. Left into the menu lands on the tab you are on. The page
 * behind darkens a little while it is open, so the names are readable on any picture.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun TvRail(
    route: String?,
    onTab: (Tab) -> Unit,
    requesters: Map<Tab, FocusRequester>,
    onFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (open) TV_RAIL_OPEN else TV_RAIL_WIDTH, tween(220), label = "tvRailWidth")
    val current = Tab.entries.firstOrNull { it.route == route }
    Box(
        modifier.fillMaxHeight().width(width)
            .background(
                if (open) Brush.horizontalGradient(0f to c.background, 0.86f to c.background, 1f to c.background.copy(alpha = 0f))
                else Brush.horizontalGradient(0f to c.background.copy(alpha = 0.85f), 1f to Color.Transparent),
            )
            .onFocusChanged { open = it.hasFocus; onFocus(it.hasFocus) }
            .then(current?.let { t -> Modifier.focusProperties { enter = { requesters.getValue(t) } } } ?: Modifier)
            .focusGroup()
            .testTag("tvRail"),
    ) {
        Column(
            Modifier.fillMaxHeight().padding(start = 14.dp, end = 10.dp, top = 27.dp, bottom = 27.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Tab.entries.forEach { tab ->
                val selected = tab == current
                var focused by remember { mutableStateOf(false) }
                val fg = when { focused -> Color.Black; selected -> c.primary; else -> c.onBackground.copy(alpha = 0.75f) }
                androidx.tv.material3.Surface(
                    onClick = { if (!selected) onTab(tab) },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                        .focusRequester(requesters.getValue(tab))
                        .onFocusChanged { focused = it.isFocused }
                        .semantics { this.selected = selected }
                        .testTag("tvRailItem:" + tab.route),
                    shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(RoundedCornerShape(24.dp)),
                    colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent, focusedContainerColor = Color.White,
                        contentColor = fg, focusedContentColor = Color.Black,
                    ),
                    scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f),
                ) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        // "Search" on TV (the phone's Discover tab: search plus browsing).
                        val label = if (tab == Tab.Discover) "Search" else tab.label
                        Icon(if (selected || focused) tab.selectedIcon else tab.icon, label, tint = fg, modifier = Modifier.size(24.dp))
                        if (open) {
                            Spacer(Modifier.width(16.dp))
                            Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), color = fg, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

package com.dipash.app.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Cinema Journal design: four sections. Watch (your own sources and history) lives inside Collection. */
internal val JournalTabs = listOf(Tab.Home, Tab.Discover, Tab.Library, Tab.Settings)

internal val Tab.journalLabel: String get() = when (this) {
    Tab.Home -> "Journal"
    Tab.Library -> "Collection"
    else -> label
}

/** The tab a route belongs to in the Journal design (Watch is part of Collection). */
internal fun journalSelected(tab: Tab, route: String?) =
    route == tab.route || (tab == Tab.Library && route == Tab.Watch.route)

/**
 * The Journal's section bar: words, not icons, in spaced small capitals; the section you are in is in paper white with
 * a thin brass rule above it. Same height and tap areas as the usual bar.
 */
@Composable
internal fun JournalBar(route: String?, onTab: (Tab) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(c.background).testTag("journalBar")) {
        HorizontalDivider(color = c.outline.copy(alpha = 0.5f), thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
            JournalTabs.forEach { tab ->
                val selected = journalSelected(tab, route)
                val tint by animateColorAsState(if (selected) c.onBackground else c.onSurfaceVariant.copy(alpha = 0.75f), tween(180), label = "journalTab")
                val rule by animateDpAsState(if (selected) 22.dp else 0.dp, tween(220), label = "journalRule")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(role = Role.Tab) { if (route != tab.route) onTab(tab) }
                        .semantics { this.selected = selected }
                        .testTag("journalTab:" + tab.journalLabel),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.width(rule).height(1.5.dp).background(c.primary))
                    Text(
                        tab.journalLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold),
                        color = tint, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

/**
 * Journal design, top of Collection: your library (saved, favourites, moments) and your sources (what you've played,
 * your own files and servers), side by side as two words.
 */
@Composable
internal fun JournalCollectionSwitch(route: String?, onLibrary: () -> Unit, onSources: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 14.dp).testTag("journalCollection"),
        horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("Library" to (route == Tab.Library.route), "Your sources" to (route == Tab.Watch.route)).forEach { (name, on) ->
            Column(
                Modifier.clickable(role = Role.Tab) { if (!on) { if (name == "Library") onLibrary() else onSources() } }
                    .semantics { selected = on }.padding(vertical = 6.dp),
            ) {
                Text(
                    name.uppercase(), style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                    color = if (on) c.onBackground else c.onSurfaceVariant.copy(alpha = 0.7f),
                )
                Box(Modifier.padding(top = 6.dp).width(if (on) 18.dp else 0.dp).height(1.5.dp).background(c.primary))
            }
        }
    }
}

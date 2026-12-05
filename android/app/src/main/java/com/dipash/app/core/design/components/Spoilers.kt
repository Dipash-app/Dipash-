package com.dipash.app.core.design.components

import androidx.compose.runtime.compositionLocalOf
import com.dipash.app.core.data.playback.NextUp
import com.dipash.app.core.model.Episode

/** Safe Story Mode is on (Settings → Appearance). Provided at the root from the settings. */
val LocalSafeStory = compositionLocalOf { false }

object SafeStory {
    /**
     * Episodes whose name, description and picture stay hidden: everything after the next one to watch
     * (the episode after the last one you finished), except episodes you have already watched.
     */
    fun hidden(episodes: List<Episode>, watched: Set<Pair<Int, Int>>): Set<Pair<Int, Int>> {
        val order = NextUp.order(episodes).map { it.season to it.number }
        val next = order.indexOfLast { it in watched } + 1
        return order.withIndex().filter { (i, e) -> i > next && e !in watched }.map { it.value }.toSet()
    }
}

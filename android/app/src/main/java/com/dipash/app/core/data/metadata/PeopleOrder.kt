package com.dipash.app.core.data.metadata

/**
 * The order of people in a title's rows. Anyone without a photo goes to the end (owner). In the crew row, the
 * director (the job "Director" exactly, not "Director of Photography") leads the people with photos. Cast is never
 * reordered by role: a character can be called "First Assistant Director". Otherwise TMDB's order is kept.
 * Same rules as iOS (Core/PeopleOrder.swift).
 */
object PeopleOrder {
    fun rank(role: String?, hasPhoto: Boolean, crew: Boolean): Int =
        if (!hasPhoto) 2 else if (crew && isDirector(role)) 0 else 1

    /** Jobs are joined with " · " when one person has several ("Director · Writer"). */
    fun isDirector(role: String?): Boolean = role.orEmpty().split(" · ").any { it.trim() == "Director" }

    fun <T> sorted(list: List<T>, crew: Boolean, role: (T) -> String?, hasPhoto: (T) -> Boolean): List<T> =
        list.withIndex().sortedWith(compareBy({ rank(role(it.value), hasPhoto(it.value), crew) }, { it.index })).map { it.value }
}

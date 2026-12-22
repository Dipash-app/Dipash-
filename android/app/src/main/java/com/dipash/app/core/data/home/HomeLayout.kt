package com.dipash.app.core.data.home

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** One Home row as the user arranged it: its place is its position in [HomeLayout.rows]. */
data class RowPref(val id: String, val hidden: Boolean = false, val name: String? = null, val arg: String? = null)

/** A row Home can show now: built in, or an installed add-on's catalog. */
data class RowInfo(val id: String, val defaultName: String, val from: String? = null) {
    val isAddon: Boolean get() = id.startsWith(HomeLayout.ADDON)
}

/** A row in its place, with what the user set for it. */
data class ArrangedRow(val info: RowInfo, val hidden: Boolean, val name: String?) {
    val id: String get() = info.id
    val title: String get() = name?.takeIf { it.isNotBlank() } ?: info.defaultName
}

/**
 * Organise Home rows: the order, names and hidden rows the user chose (owner, via the key window). Kept on this device,
 * in backups and in "Send my setup". Rows not mentioned yet (a new add-on, a new kind of row) come at the end, and rows
 * that are gone (a removed add-on) are skipped without disturbing the rest: their place is kept in case they return.
 */
data class HomeLayout(val rows: List<RowPref> = emptyList()) {
    val isDefault: Boolean get() = rows.isEmpty()

    fun isHidden(id: String) = rows.any { it.id == id && it.hidden }

    /** [available] (in the default order) in the user's order, hidden ones included. */
    fun arrange(available: List<RowInfo>): List<ArrangedRow> {
        val byId = available.associateBy { it.id }
        val saved = rows.mapNotNull { p -> byId[p.id]?.let { ArrangedRow(it, p.hidden, p.name) } }
        val known = rows.mapTo(HashSet()) { it.id }
        return saved + available.filter { it.id !in known }.map { ArrangedRow(it, hidden = false, name = null) }
    }

    /** The shown rows' ids, in order. */
    fun shown(available: List<RowInfo>): List<String> = arrange(available).filter { !it.hidden }.map { it.id }

    /** Moves [id] by [by] places among the rows shown in [available] (gone rows keep their stored place). */
    fun move(available: List<RowInfo>, id: String, by: Int): HomeLayout {
        val list = arrange(available).toMutableList()
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return this
        val j = (i + by).coerceIn(0, list.lastIndex)
        if (i == j) return this
        list.add(j, list.removeAt(i))
        return from(list)
    }

    fun hide(available: List<RowInfo>, id: String, hidden: Boolean) =
        from(arrange(available).map { if (it.id == id) it.copy(hidden = hidden) else it })

    /** A blank or default name goes back to the row's own name. */
    fun rename(available: List<RowInfo>, id: String, name: String?) =
        from(arrange(available).map { r ->
            if (r.id != id) r else r.copy(name = name?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() && it != r.info.defaultName })
        })

    /** A row's setting (the country of "Popular films from…"); null puts it back to the default. */
    fun argOf(id: String): String? = rows.firstOrNull { it.id == id }?.arg
    fun withArg(id: String, arg: String?): HomeLayout = HomeLayout(rows.map { if (it.id == id) it.copy(arg = arg) else it })

    /** Adds [id] after every row Home shows now ([available]), keeping their order: a new row goes at the end. */
    fun append(available: List<RowInfo>, id: String): HomeLayout =
        if (rows.any { it.id == id }) this else from(arrange(available).filter { it.id != id } + ArrangedRow(RowInfo(id, id), hidden = false, name = null))

    /** Rows that are gone now (a removed add-on) keep their stored place, so they return where they were. */
    private fun from(arranged: List<ArrangedRow>): HomeLayout {
        val now = arranged.mapTo(HashSet()) { it.id }
        val out = arranged.map { a -> RowPref(a.id, a.hidden, a.name, rows.firstOrNull { it.id == a.id }?.arg) }.toMutableList()
        rows.forEachIndexed { i, p -> if (p.id !in now) out.add(i.coerceAtMost(out.size), p) }
        return HomeLayout(out)
    }

    /** As JSON text: [{"id":"top","hidden":true,"name":"…"}]. */
    fun encode(): String = buildJsonArray {
        rows.forEach { r -> add(buildJsonObject { put("id", r.id); if (r.hidden) put("hidden", true); r.name?.let { put("name", it) }; r.arg?.let { put("arg", it) } }) }
    }.toString()

    companion object {
        const val ADDON = "addon:"
        const val MAX_NAME = 40
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String?): HomeLayout =
            text?.takeIf { it.isNotBlank() }?.let { t ->
                runCatching {
                    HomeLayout((json.parseToJsonElement(t) as JsonArray).mapNotNull { e ->
                        val o = e as? JsonObject ?: return@mapNotNull null
                        val id = (o["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        RowPref(id, (o["hidden"] as? JsonPrimitive)?.booleanOrNull ?: false, (o["name"] as? JsonPrimitive)?.contentOrNull,
                            (o["arg"] as? JsonPrimitive)?.contentOrNull?.take(MAX_NAME))
                    }.distinctBy { it.id })
                }.getOrNull()
            } ?: HomeLayout()

        // Built-in rows, in Home's default order.
        const val CONTINUE = "continue"
        const val SCENES = "scenes"
        const val UP_NEXT = "upnext"
        const val PICK = "pick"
        const val FEATURED = "featured"
        const val PICKED = "picked"
        const val BECAUSE = "because"
        const val WATCHLIST = "watchlist"
        const val MOVIES = "movies"
        const val SERIES = "series"
        const val NEW = "new"
        const val TOP = "top"
        /** Your Year in Film: a card shown in December and January only. */
        const val YEAR = "year"

        fun addonId(catalogKey: String) = ADDON + catalogKey

        /** Every built-in row this device's Home can show ([tv]: the TV's rows). */
        fun builtIn(tv: Boolean): List<RowInfo> = listOfNotNull(
            RowInfo(CONTINUE, "Continue Watching"),
            RowInfo(SCENES, "Your scenes").takeIf { !tv },
            RowInfo(YEAR, "Your Year in Film"),
            RowInfo(UP_NEXT, "Continue Series"),
            RowInfo(PICK, "Tonight’s pick").takeIf { !tv },
            RowInfo(FEATURED, "Featured").takeIf { tv },
            RowInfo(WATCHLIST, "Your Watchlist").takeIf { tv }, // the TV always showed it before the recommendations
            RowInfo(PICKED, "Picked for you"),
            RowInfo(BECAUSE, "Because you watched…"),
            RowInfo(WATCHLIST, "Your Watchlist").takeIf { !tv },
            RowInfo(MOVIES, "Trending Movies"),
            RowInfo(SERIES, "Trending Series"),
            RowInfo(NEW, "New This Year"),
            RowInfo(TOP, "All-Time Greats"),
        )
    }
}

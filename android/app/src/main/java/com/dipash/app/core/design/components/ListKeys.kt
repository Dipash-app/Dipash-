package com.dipash.app.core.design.components

/**
 * Keys for a lazy list that never repeat. Add-ons, catalogues and TMDB can list the same item twice (two links with
 * identical text from one add-on, the same id in a catalogue), and a repeated key makes Compose's lazy lists throw
 * ("Key … was already used"), which closes the app. The first use of a key stays as it is; a repeat gets a counter.
 */
fun <T> uniqueKeys(items: List<T>, key: (T) -> Any): List<Any> {
    val seen = HashMap<Any, Int>(items.size * 2)
    return items.map { item ->
        val k = key(item)
        val n = (seen[k] ?: 0) + 1
        seen[k] = n
        if (n == 1) k else "$k\u0001$n"
    }
}

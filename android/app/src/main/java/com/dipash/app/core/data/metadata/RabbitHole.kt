package com.dipash.app.core.data.metadata

import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType

/**
 * The Rabbit Hole: a chain of real connections, film → person → film → subject → film. Every link is something
 * TMDB or Wikidata records (a credit, a collection, a keyword, a main subject or story setting), and says why.
 */
sealed interface RabbitNode {
    val key: String
    val label: String

    data class Film(val title: Title) : RabbitNode {
        override val key get() = "film:" + (Tmdb.parseTitleId(title.id)?.second?.let { "tmdb$it" } ?: title.id)
        override val label get() = title.name
    }
    data class Person(val id: Int, val name: String, val photo: String?, val job: String) : RabbitNode {
        override val key get() = "person:$id"
        override val label get() = name
    }
    data class Topic(val topic: FrameTopic) : RabbitNode {
        override val key get() = "topic:${topic.qid}:${topic.setting}"
        override val label get() = topic.label
    }
    data class Collection(val collection: TitleCollection) : RabbitNode {
        override val key get() = "collection:${collection.id}"
        override val label get() = collection.name
    }
    data class Tag(val keyword: Keyword) : RabbitNode {
        override val key get() = "keyword:${keyword.id}"
        override val label get() = keyword.name
    }
}

/** A way onward from the current step, and the real reason it's connected. */
data class RabbitDoor(val node: RabbitNode, val why: String)

/** One step of the chain: where you are, and why you came here (null for the first film). */
data class RabbitStep(val node: RabbitNode, val why: String?)

object RabbitDoors {
    /** TMDB keywords too common to say anything about a film. */
    private val COMMON = setOf(
        "based on novel or book", "woman director", "duringcreditsstinger", "aftercreditsstinger", "sequel", "remake",
        "based on comic", "biography", "independent film", "anime", "short film", "live action remake", "based on true story",
    )

    /** Jobs that make someone a door, in the order the doors are listed. */
    private val JOBS = listOf(
        "Director" to "directed", "Original Music Composer" to "scored", "Composer" to "scored", "Music" to "scored",
        "Director of Photography" to "shot", "Screenplay" to "wrote", "Writer" to "wrote", "Novel" to "wrote the book behind",
    )

    /** Doors out of a film: its makers, the author of its source, its subject and setting, collection, rarer keywords. */
    fun fromFilm(name: String, extras: TmdbExtras?, frame: FrameArticle?, keywords: List<Keyword>): List<RabbitDoor> {
        val out = ArrayList<RabbitDoor>()
        val crew = extras?.crew.orEmpty()
        JOBS.forEach { (job, verb) ->
            crew.filter { it.role?.split(", ")?.contains(job) == true }.forEach { p ->
                out += RabbitDoor(RabbitNode.Person(p.id, p.name, p.photo, job), "${p.name} $verb $name")
            }
        }
        frame?.facts?.basedOn?.firstOrNull()?.let { w ->
            w.authors.filter { it.tmdbId != null }.forEach { a ->
                out += RabbitDoor(RabbitNode.Person(a.tmdbId!!, a.name, a.image, "Novel"), "${a.name} wrote ${w.name}, which $name is based on")
            }
        }
        frame?.facts?.topics.orEmpty().forEach { t ->
            out += RabbitDoor(RabbitNode.Topic(t), if (t.setting) "$name is set in ${t.label}" else "$name is about ${t.label}")
        }
        extras?.collection?.takeIf { it.parts.size > 1 }?.let { out += RabbitDoor(RabbitNode.Collection(it), "$name is part of ${it.name}") }
        keywords.filter { it.name.lowercase() !in COMMON }.take(3).forEach { k ->
            out += RabbitDoor(RabbitNode.Tag(k), "$name is tagged “${k.name}” on TMDB")
        }
        return out.distinctBy { it.node.key }
    }

    /** Doors out of a person: their best-known other work (films first), each saying what they did. */
    fun fromPerson(p: RabbitNode.Person, credits: List<CreditEntry>, visited: Set<String>): List<RabbitDoor> =
        credits.filter { it.voteCount >= 20 }
            .sortedWith(compareBy<CreditEntry> { it.mediaType != "movie" }.thenByDescending { it.popularity })
            .map { c -> RabbitDoor(RabbitNode.Film(c.toTitle()), personWhy(p.name, c.role)) }
            .filter { it.node.key !in visited }.distinctBy { it.node.key }.take(8)

    private fun personWhy(name: String, role: String?): String = when {
        role == null -> "Also with $name"
        role == "Director" -> "Also directed by $name"
        role in setOf("Original Music Composer", "Composer", "Music") -> "Also scored by $name"
        role == "Director of Photography" -> "Also shot by $name"
        role in setOf("Screenplay", "Writer", "Novel", "Author") -> "Also written by $name"
        role.first().isUpperCase() && role in setOf("Producer", "Editor", "Executive Producer") -> "$name was its ${role.lowercase()}"
        else -> "$name plays $role"
    }

    fun fromTopic(t: FrameTopic, films: List<Title>, visited: Set<String>): List<RabbitDoor> =
        films.map { RabbitDoor(RabbitNode.Film(it), if (t.setting) "Also set in ${t.label}" else "Also about ${t.label}") }
            .filter { it.node.key !in visited }.take(10)

    fun fromCollection(col: TitleCollection, visited: Set<String>): List<RabbitDoor> =
        col.parts.mapIndexed { i, p -> RabbitDoor(RabbitNode.Film(p), "Part ${i + 1} of ${col.name}") }.filter { it.node.key !in visited }

    fun fromTag(k: Keyword, films: List<Title>, visited: Set<String>): List<RabbitDoor> =
        films.map { RabbitDoor(RabbitNode.Film(it), "Also tagged “${k.name}” on TMDB") }.filter { it.node.key !in visited }.take(10)

    /** A film node's TMDB id, or null when only its IMDb id is known. */
    fun tmdbIdOf(t: Title): Int? = Tmdb.parseTitleId(t.id)?.second

    val TitleType.isFilm get() = this == TitleType.Movie
}

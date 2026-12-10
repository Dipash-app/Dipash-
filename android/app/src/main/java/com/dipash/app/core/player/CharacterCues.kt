package com.dipash.app.core.player

/**
 * Batch G, Who's who cards: which cast member a subtitle line names, and when a card may show.
 * Pure Kotlin, tested in BatchGTest. Works on the cast the player already has for "Who's in this"
 * (TMDB character names); without character names there is nothing to match.
 */
object CharacterCues {
    /** One billed cast member: [character] as TMDB writes it ("Ellis Boyd 'Red' Redding", "Groot (voice)"). */
    data class Member(val id: Int, val actor: String, val character: String?, val photo: String?)

    /** A cast member with the names a line may call them by, already normalised. */
    class Candidate(val member: Member, val names: List<String>)

    const val BILLED = 15
    const val SPACING_MS = 40_000L
    const val LATE_MS = 60_000L
    const val START_QUIET_MS = 20_000L
    /** No cards in the last part of the runtime (spoilers). */
    const val END_FRACTION = 0.10
    const val REMEMBER_MS = 24 * 3_600_000L

    /** Never names on their own: roles like "Guard" would match ordinary dialogue. */
    val GENERIC = setOf(
        "man", "woman", "boy", "girl", "guard", "officer", "doctor", "nurse", "waiter", "waitress", "driver", "reporter",
        "himself", "herself", "themselves", "narrator", "voice", "soldier", "police", "cop", "kid", "mother", "father", "mom", "dad",
    )

    /** Everyday words that are often first names: never used as a first-word-only name (full names are kept). */
    val EVERYDAY = setOf(
        "will", "may", "rose", "mark", "grace", "hope", "faith", "joy", "june", "april", "august", "bill", "art", "sunny",
        "summer", "rich", "chance", "young", "king", "major", "doc", "sir", "mister", "miss", "mrs", "mr", "dr", "the",
    )

    /** Words that only describe a generic role ("Young Man", "Guard #2", "Second Officer"): such full names are skipped too. */
    private val DESCRIBING = setOf("young", "old", "little", "big", "first", "second", "third", "the", "a", "an", "head", "chief", "lead")

    /**
     * The names [character] may be called by, normalised (lower case, no accents or punctuation): each full name
     * (after removing "(voice)"-style parentheses and "uncredited", split on " / ") and its first word when that is
     * at least 3 letters and not a generic or everyday word.
     */
    fun names(character: String): List<String> {
        val cleaned = character.replace(Regex("\\([^)]*\\)"), " ").replace(Regex("(?i)\\buncredited\\b"), " ")
        val out = LinkedHashSet<String>()
        for (part in cleaned.split(" / ")) {
            val full = DialogueIndex.normalize(part)
            if (full.isEmpty()) continue
            val words = full.split(' ')
            if (words.all { it in GENERIC || it in DESCRIBING || it.all(Char::isDigit) }) continue
            out += full
            if (words.size > 1) {
                val first = words.first()
                if (first.count(Char::isLetter) >= 3 && first !in GENERIC && first !in EVERYDAY) out += first
            }
        }
        return out.toList()
    }

    /** The first 15 billed members who have a character name a line could use. */
    fun prepare(cast: List<Member>): List<Candidate> =
        cast.take(BILLED).mapNotNull { m -> m.character?.let(::names)?.takeIf { it.isNotEmpty() }?.let { Candidate(m, it) } }

    /** Members a line names, in billing order: a name as a whole word, ignoring case, accents and punctuation. */
    fun mentions(text: String, candidates: List<Candidate>): List<Member> {
        if (candidates.isEmpty()) return emptyList()
        val padded = " " + DialogueIndex.normalize(text) + " "
        if (padded.isBlank()) return emptyList()
        return candidates.filter { c -> c.names.any { padded.contains(" $it ") } }.map { it.member }
    }

    /** Whether the film is in a part where cards may show: not the first 20 s, not the last 10 % of the runtime. */
    fun allowedAt(positionMs: Long, durationMs: Long): Boolean {
        if (positionMs < START_QUIET_MS) return false
        if (durationMs > 0 && positionMs >= durationMs - (durationMs * END_FRACTION).toLong()) return false
        return true
    }

    /**
     * Decides when a card shows. [nowMs] is a steady clock (elapsedRealtime); positions are in the video.
     * Each person at most once ([shown], seeded with the ones shown for this title in the last 24 h); at least
     * 40 s between cards; a match that can't show yet waits (one at a time), and is dropped once more than 60 s late.
     * [blocked]: controls or a panel open, or picture-in-picture.
     */
    class Schedule(alreadyShown: Set<Int> = emptySet()) {
        private val shown = HashSet(alreadyShown)
        private var lastAt: Long? = null
        private var pending: Member? = null
        private var pendingSince = 0L

        val shownIds: Set<Int> get() = shown
        val waiting: Member? get() = pending

        /** A line on screen named [matches] (billing order). Returns who to show now, or null (maybe queued). */
        fun offer(matches: List<Member>, positionMs: Long, durationMs: Long, nowMs: Long, blocked: Boolean): Member? {
            val fresh = matches.firstOrNull { it.id !in shown && it.id != pending?.id }
            if (fresh != null && pending == null) { pending = fresh; pendingSince = nowMs }
            return poll(positionMs, durationMs, nowMs, blocked)
        }

        /** On the player's tick: shows the waiting card when it may, drops it when too late. */
        fun poll(positionMs: Long, durationMs: Long, nowMs: Long, blocked: Boolean): Member? {
            val p = pending ?: return null
            if (nowMs - pendingSince > LATE_MS || p.id in shown) { pending = null; return null }
            if (blocked || !allowedAt(positionMs, durationMs)) return null
            lastAt?.let { if (nowMs - it < SPACING_MS) return null }
            pending = null
            shown += p.id
            lastAt = nowMs
            return p
        }
    }

    // ---------- Shown in the last 24 h, per title (kept in a small file by the player) ----------

    /** "key" → (person id → when shown), without entries older than 24 h. */
    fun prune(all: Map<String, Map<Int, Long>>, nowMs: Long): Map<String, Map<Int, Long>> =
        all.mapValues { (_, m) -> m.filterValues { nowMs - it < REMEMBER_MS } }.filterValues { it.isNotEmpty() }

    fun encode(all: Map<String, Map<Int, Long>>): String = org.json.JSONObject().apply {
        all.forEach { (k, m) -> put(k, org.json.JSONObject().apply { m.forEach { (id, at) -> put(id.toString(), at) } }) }
    }.toString()

    fun decode(text: String): Map<String, Map<Int, Long>> = runCatching {
        val o = org.json.JSONObject(text)
        o.keys().asSequence().associateWith { k ->
            val m = o.getJSONObject(k)
            m.keys().asSequence().mapNotNull { id -> id.toIntOrNull()?.let { it to m.getLong(id) } }.toMap()
        }
    }.getOrDefault(emptyMap())
}

/** "Who's who on screen": the setting's value as stored and shared ("whoCards": "slide" | "ring" | "off"). */
enum class WhoCardsMode(val key: String, val label: String, val detail: String) {
    Slide("slide", "Card", "A small card slides in when a line names a character"),
    Ring("ring", "Ring", "Just their photo with a soft ring at the edge; tap it for the card"),
    Off("off", "Off", "Nothing on screen");

    companion object {
        fun parse(s: String?): WhoCardsMode = entries.firstOrNull { it.key.equals(s, ignoreCase = true) || it.name.equals(s, ignoreCase = true) } ?: Slide
        /** For a restore: only a value this version knows. */
        fun known(s: String?): WhoCardsMode? = entries.firstOrNull { it.key.equals(s, ignoreCase = true) }
    }
}

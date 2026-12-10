package app.dipash.pipstudio.edit

import app.dipash.pipstudio.core.endsSentence
import app.dipash.pipstudio.model.Word
import kotlin.math.max
import kotlin.math.min

/** What to search for one shot, and what kind of picture suits it. */
data class SearchPlan(
    val queries: List<String>,
    /** Words a good result should be tagged with. */
    val terms: Set<String>,
    val historical: Boolean,
    val action: Boolean,
    val year: Int?,
)

/*
 * Offline search words: names and places (capitalised runs), years, and the sentence's important nouns. The on-phone
 * AI, when it's set up, can add phrases about meaning; these rules work without it.
 */
object Queries {
    private val STOP = ("a an the and or but so if then than that this these those there here it its it's is are was were be been being " +
        "am do does did doing have has had having i me my we our you your he him his she her they them their what which who whom whose " +
        "when where why how all any both each few more most other some such no nor not only own same too very can will just should now " +
        "of to in on at by for with about against between into through during before after above below from up down out off over under " +
        "again further once also into onto upon because while until as like even ever every much many one two three first last next " +
        "would could might must may shall get got gets make made makes go goes went gone come came take took see saw seen know knew " +
        "say said says tell told think thought want wanted look looked way thing things something anything everything nothing someone " +
        "anyone everyone people really actually maybe perhaps still yet already almost always never often sometimes today tomorrow " +
        "yesterday imagine let lets right well back away around little lot lots kind sort part time times year years day days").split(" ").toSet()

    private val HISTORY = setOf("ancient", "century", "centuries", "empire", "king", "queen", "emperor", "war", "historic", "historical",
        "history", "archive", "medieval", "dynasty", "pharaoh", "roman", "victorian", "colonial", "revolution", "civilization",
        "civilisation", "ruins", "old", "legend", "explorer", "expedition", "kingdom")
    private val ACTION = setOf("run", "running", "walk", "walking", "work", "working", "build", "building", "cook", "cooking", "drive",
        "driving", "fly", "flying", "swim", "swimming", "dance", "dancing", "play", "playing", "write", "writing", "read", "reading",
        "fight", "fighting", "travel", "travelling", "traveling", "crowd", "crowds", "traffic", "city", "street", "ocean", "waves",
        "storm", "fire", "explosion", "rain", "surgery", "laboratory", "lab", "factory", "market", "train", "busy", "flowing", "moving")
    private val YEAR = Regex("\\b(1[0-9]{3}|20[0-9]{2})\\b")

    /** Lowercase, no punctuation, with plurals and -ing/-ed folded so "earthquakes" matches "earthquake". */
    fun stem(w: String): String {
        var s = w.lowercase().trim { !it.isLetterOrDigit() }
        if (s.length > 5 && s.endsWith("ies")) s = s.dropLast(3) + "y"
        else if (s.length > 4 && s.endsWith("es") && !s.endsWith("ses")) s = s.dropLast(2)
        else if (s.length > 3 && s.endsWith("s") && !s.endsWith("ss")) s = s.dropLast(1)
        if (s.length > 6 && s.endsWith("ing")) s = s.dropLast(3)
        else if (s.length > 5 && s.endsWith("ed")) s = s.dropLast(2)
        return s
    }

    fun plan(sentence: String, context: String = ""): SearchPlan {
        val raw = sentence.split(Regex("\\s+")).filter { it.isNotBlank() }
        val clean = raw.map { it.trim { c -> !c.isLetterOrDigit() } }
        // names and places: runs of capitalised words (the first word counts only if the next is capitalised too)
        val entities = mutableListOf<String>()
        var run = mutableListOf<String>()
        clean.forEachIndexed { i, w ->
            val cap = w.isNotEmpty() && w[0].isUpperCase() && w.lowercase() !in STOP
            val sentenceStart = i == 0 || raw.getOrNull(i - 1)?.let { endsSentence(it) } == true
            val counts = cap && (!sentenceStart || clean.getOrNull(i + 1)?.firstOrNull()?.isUpperCase() == true)
            if (counts) run += w else { if (run.isNotEmpty()) entities += run.joinToString(" "); run = mutableListOf() }
        }
        if (run.isNotEmpty()) entities += run.joinToString(" ")
        val year = YEAR.find(sentence)?.value?.toInt()
        val content = clean.filter { it.length >= 4 && it.lowercase() !in STOP && !it.all { c -> c.isDigit() } }
            .filter { w -> entities.none { e -> w in e.split(" ") } }
            .map { it.lowercase() }.distinct()
        // longer words carry more meaning; keep sentence order among the top ones
        val top = content.sortedByDescending { it.length }.take(3).sortedBy { content.indexOf(it) }
        val lowerAll = clean.map { it.lowercase() }.toSet()
        val historical = (year != null && year < 1990) || lowerAll.any { it in HISTORY } || context.lowercase().let { c -> HISTORY.any { it in c } } && year != null
        val action = lowerAll.any { it in ACTION || stem(it) in ACTION }
        val queries = buildList {
            val main = (entities.take(1) + top.take(1)).joinToString(" ").trim()
            if (main.isNotBlank()) add(main)
            if (top.size >= 2) add(top.take(2).joinToString(" "))
            if (year != null && (entities.isNotEmpty() || top.isNotEmpty())) add("${entities.firstOrNull() ?: top.first()} $year")
            entities.drop(1).firstOrNull()?.let { add(it) }
            if (isEmpty() && content.isNotEmpty()) add(content.first())
        }.distinct().take(3)
        val terms = (entities.flatMap { it.split(" ") } + content).map { stem(it) }.filter { it.length >= 3 }.toSet()
        return SearchPlan(queries.ifEmpty { listOf(sentence.take(40)) }, terms, historical, action, year)
    }

    /** How well a result fits: matching tags first, then the right kind of source and a usable size and shape. */
    fun score(c: Candidate, plan: SearchPlan, wide: Boolean = true): Float {
        val tags = (c.tags + " " + c.title).split(Regex("[^\\p{L}\\p{N}]+")).map { stem(it) }.filter { it.length >= 3 }.toSet()
        val hits = plan.terms.count { it in tags }
        var s = if (plan.terms.isEmpty()) 0.3f else min(1f, hits / max(1f, min(3f, plan.terms.size.toFloat())))
        if (plan.historical && c.provider == "Wikimedia Commons") s += 0.25f
        if (!plan.historical && c.provider == "Wikimedia Commons") s -= 0.1f
        if (plan.action && c.kind == AssetKind.video) s += 0.2f
        if (c.kind == AssetKind.video && c.duration in 4.0..40.0) s += 0.05f
        val long = max(c.width, c.height)
        if (long in 1..799) s -= 0.3f
        if (wide && c.width > 0 && c.height > 0 && c.width < c.height) s -= 0.15f
        if (!c.licence.safe) s -= 0.5f
        return s
    }

    /** Pick for each shot in turn, avoiding the same result twice and too many photos in a row. */
    fun pickVaried(options: List<List<Candidate>>): List<Candidate?> {
        val used = HashSet<String>()
        var photosInARow = 0
        return options.map { opts ->
            val best = opts.filter { "${it.provider}:${it.providerId}" !in used }.maxByOrNull { c ->
                c.score + (if (photosInARow >= 2 && c.kind == AssetKind.video) 0.15f else 0f)
            }
            if (best != null) {
                used += "${best.provider}:${best.providerId}"
                photosInARow = if (best.kind == AssetKind.image) photosInARow + 1 else 0
            }
            best
        }
    }

    /**
     * Shots from the narration: one per sentence; very short sentences join the next, long ones (over [maxLen] s)
     * are split at a comma or the middle so the picture changes.
     */
    fun shotStarts(words: List<Word>, minLen: Double = 1.6, maxLen: Double = 8.0): List<Int> {
        if (words.isEmpty()) return emptyList()
        val sentenceStarts = mutableListOf(0)
        for (i in 1 until words.size) if (endsSentence(words[i - 1].text)) sentenceStarts += i
        val starts = mutableListOf<Int>()
        for ((k, s) in sentenceStarts.withIndex()) {
            val e = (sentenceStarts.getOrNull(k + 1) ?: words.size) - 1
            val len = words[e].end - words[s].start
            // a very short sentence ("Nothing.") stays with the shot before it
            if (starts.isEmpty() || len >= minLen) starts += s
            if (len > maxLen) {
                // split points: after a comma, else evenly
                var t = words[s].start
                for (i in s + 1..e) {
                    val clause = app.dipash.pipstudio.core.endsClause(words[i - 1].text)
                    if ((clause && words[i].start - t > maxLen * 0.45) || words[i].start - t > maxLen) {
                        if (words[e].end - words[i].start > minLen) { starts += i; t = words[i].start }
                    }
                }
            }
        }
        return starts.distinct().sorted()
    }
}

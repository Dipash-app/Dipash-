package app.dipash.pipstudio.core

import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.Background
import app.dipash.pipstudio.model.Camera
import app.dipash.pipstudio.model.CastMember
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.Scene
import app.dipash.pipstudio.model.Word
import kotlin.math.max

/* The built-in scene planner (a port of studio/src/shared/director.ts). Reads the timed script and decides,
 * scene by scene, who is on screen, what they do, their expression, the background, a prop and the camera.
 * It runs instantly and offline. */

private val regexCache = HashMap<String, Regex>()
private fun keyRegex(k: String) = regexCache.getOrPut(k) {
    Regex("(^|[^\\p{L}])$k", setOf(RegexOption.IGNORE_CASE))
}
fun has(text: String, keys: List<String>) = keys.any { keyRegex(it).containsMatchIn(text) }

private val EMOTIONS: List<Pair<Expression, List<String>>> = listOf(
    Expression.laughing to listOf("haha", "laugh", "funny", "joke", "lol", "hilarious", "giggl", "हँस", "मज़ा"),
    Expression.surprised to listOf("wow", "whoa", "amazing", "incredible", "what\\?", "really\\?", "suddenly", "shock", "unbelievable", "surpris", "अरे", "वाह"),
    Expression.sad to listOf("sad", "sorry", "cry", "tears", "lonely", "lost", "miss ", "unfortunately", "died", "दुख", "उदास"),
    Expression.worried to listOf("worr", "anxious", "afraid", "scared", "fear", "nervous", "awake", "overthink", "panic", "चिंता", "डर"),
    Expression.angry to listOf("angry", "mad at", "furious", "annoy", "hate", "unfair", "गुस्सा"),
    Expression.tired to listOf("tired", "sleepy", "exhausted", "yawn", "late night", "थक"),
    Expression.thinking to listOf("think", "wonder", "why", "how come", "maybe", "perhaps", "idea", "imagine", "सोच", "क्यों"),
    Expression.happy to listOf("happy", "great", "love", "yay", "awesome", "glad", "smile", "fun", "beautiful", "thank", "खुश", "अच्छा"),
)

private val BACKGROUNDS: List<Pair<Background, List<String>>> = listOf(
    Background.bedroom to listOf("bed", "sleep", "night", "dream", "pillow", "awake", "bedroom", "रात", "नींद"),
    Background.street to listOf("street", "walk", "road", "city", "outside at night", "lamp", "town", "सड़क"),
    Background.classroom to listOf("school", "class", "teacher", "professor", "lesson", "learn", "exam", "board", "स्कूल"),
    Background.park to listOf("sky", "sun", "park", "tree", "outside", "garden", "cloud", "grass", "आसमान", "पार्क"),
    Background.desk to listOf("desk", "work", "office", "coffee", "laptop", "computer", "study", "morning", "काम"),
    Background.kitchen to listOf("kitchen", "cook", "food", "eat", "breakfast", "lunch", "dinner", "खाना"),
    Background.space to listOf("space", "planet", "star", "moon", "rocket", "galaxy", "universe", "अंतरिक्ष"),
    Background.room to listOf("empty room", "alone", "by yourself", "nobody", "silence"),
    Background.stage to listOf("welcome", "subscribe", "episode", "today we", "hello everyone", "namaste", "see you next"),
)

private val PROPS: List<Pair<Prop, List<String>>> = listOf(
    // Sci-Loops motifs first: the tangle is the loop of thoughts that won't stop
    Prop.tangle to listOf("worr", "overthink", "anxious", "anxiety", "loop", "stuck", "racing", "rumina", "spiral", "can't sleep",
        "cannot sleep", "can't stop thinking", "what if", "stress", "चिंता", "सोचता"),
    Prop.journal to listOf("journal", "diary", "write it down", "writing down", "notebook", "write down"),
    Prop.phone to listOf("phone", "call", "notification", "message", "texted", "ringing"),
    Prop.speech to listOf("talk to", "talking", "conversation", "tell someone", "told", "say it", "said"),
    Prop.thought to listOf("imagine", "thought", "dream", "remember", "memory", "memories", "wonder"),
    Prop.lightbulb to listOf("idea", "realis", "realiz", "understand", "figured", "answer", "solution", "aha"),
    Prop.spiral to listOf("confus", "dizzy"),
    Prop.clock to listOf("time", "clock", "late", "hour", "minute", "deadline", "alarm"),
    Prop.mug to listOf("coffee", "tea", "mug", "चाय"),
    Prop.book to listOf("book", "read", "study", "page", "story"),
    Prop.heart to listOf("love", "heart", "care", "friend"),
    Prop.coin to listOf("money", "rupee", "dollar", "price", "cost", "rich", "paisa"),
    Prop.globe to listOf("world", "earth", "country", "planet", "globe"),
    Prop.star to listOf("star", "best", "win", "amazing", "success"),
    Prop.rain to listOf("rain", "storm", "weather", "बारिश"),
    Prop.zzz to listOf("sleep", "nap", "snore", "zzz"),
    Prop.exclaim to listOf("wow", "suddenly", "alert", "warning", "careful"),
)

private val ACTION_WORDS: List<Pair<Action, List<String>>> = listOf(
    Action.wave to listOf("wave", "waves", "hello", "hi ", "bye", "goodbye", "welcome", "namaste"),
    Action.point to listOf("point", "look at", "this is", "over there", "see this", "here is", "check"),
    Action.scratchHead to listOf("scratch", "confus", "don't get", "puzzl", "huh"),
    Action.shrug to listOf("shrug", "don't know", "no idea", "whatever", "who knows", "pata nahi"),
    Action.jump to listOf("jump", "yay", "excited", "hooray"),
    Action.celebrate to listOf("celebrat", "we won", "i won", "we did it", "success", "cheer"),
    Action.laugh to listOf("laugh", "haha", "giggl"),
    Action.think to listOf("think", "wonder", "hmm", "ponder", "consider"),
    Action.walk to listOf("walk", "walks", "enter", "arrive", "comes in", "goes to"),
    Action.lookUp to listOf("look up", "looks up", "sky", "above", "stars"),
    Action.surprised to listOf("wow", "whoa", "gasp", "shock", "what!"),
    Action.sad to listOf("cry", "sigh", "sad"),
)

private fun <T> detect(text: String, table: List<Pair<T, List<String>>>): T? =
    table.firstOrNull { has(text, it.second) }?.first

fun emotionOf(text: String): Expression {
    detect(text, EMOTIONS)?.let { return it }
    if (Regex("\\?\\s*$").containsMatchIn(text)) return Expression.curious
    if ('!' in text) return Expression.happy
    return Expression.neutral
}

private fun actionFor(text: String, emotion: Expression, speaking: Boolean, i: Int): Action {
    detect(text, ACTION_WORDS)?.let { return it }
    if (!speaking) return when (emotion) {
        Expression.surprised -> Action.surprised
        Expression.laughing -> Action.laugh
        Expression.sad -> Action.sad
        Expression.thinking, Expression.curious -> Action.think
        else -> Action.idle
    }
    return when (emotion) {
        Expression.surprised -> Action.surprised
        Expression.laughing -> Action.laugh
        Expression.sad -> Action.sad
        Expression.thinking -> if (i % 2 == 1) Action.scratchHead else Action.think
        Expression.curious -> Action.think
        Expression.happy -> if (i % 3 == 0) Action.celebrate else Action.explain
        Expression.worried -> Action.shrug
        else -> if (i % 2 == 1) Action.explain else Action.idle
    }
}

private class Sentence(val words: List<Word>, val text: String, val speaker: String, val paragraph: Int,
                       val start: Double, val end: Double, val firstIndex: Int)

private fun sentences(words: List<Word>, paragraphOf: (Int) -> Int): List<Sentence> {
    val out = mutableListOf<Sentence>()
    var cur = mutableListOf<Word>()
    var first = 0
    words.forEachIndexed { i, w ->
        if (cur.isEmpty()) first = i
        cur += w
        val next = words.getOrNull(i + 1)
        val boundary = next == null || endsSentence(w.text) || next.speaker != w.speaker || paragraphOf(i + 1) != paragraphOf(i)
        if (boundary) {
            out += Sentence(cur, cur.joinToString(" ") { it.text }, w.speaker, paragraphOf(i), cur.first().start, w.end, first)
            cur = mutableListOf()
        }
    }
    return out
}

data class DirectorInput(
    val words: List<Word>,
    /** Paragraph index for every word. */
    val paragraphs: List<Int>,
    val directions: List<Direction>,
    /** The project's cast; the first is the main host. */
    val characters: List<Character>,
    val narrator: String,
    val duration: Double,
    val keep: List<Scene> = emptyList(),
)

private val TITLES = Regex("^(professor|doctor|dr|mr|mrs|ms|the)$", RegexOption.IGNORE_CASE)

fun directScenes(input: DirectorInput): List<Scene> {
    val words = input.words
    val characters = input.characters
    val host = characters.firstOrNull()?.id ?: "pip"
    if (words.isEmpty()) {
        return listOf(Scene("s1", 0.0, max(1.0, input.duration), "", Expression.happy, Background.stage, Prop.none, Camera.wide,
            listOf(CastMember(host, Action.wave, Expression.happy, 0.5f))))
    }
    val sents = sentences(words) { input.paragraphs.getOrElse(it) { 0 } }

    val groups = mutableListOf<MutableList<Sentence>>()
    var g = mutableListOf<Sentence>()
    for (s in sents) {
        if (g.isNotEmpty()) {
            val gStart = g.first().start
            val prev = g.last()
            val tooLong = s.end - gStart > 8.5
            val newPara = s.paragraph != prev.paragraph
            val speakerChange = s.speaker != prev.speaker && prev.end - gStart > 2.5
            val here = detect(s.text, BACKGROUNDS)
            val placeChange = here != null && here != detect(g.joinToString(" ") { it.text }, BACKGROUNDS)
            if (tooLong || newPara || speakerChange || (placeChange && prev.end - gStart > 2)) { groups += g; g = mutableListOf() }
        }
        g += s
    }
    if (g.isNotEmpty()) groups += g
    for (i in groups.size - 1 downTo 1) {
        val d = groups[i].last().end - groups[i].first().start
        if (d < 1.8) { groups[i - 1].addAll(groups[i]); groups.removeAt(i) }
    }

    var background = Background.stage
    var lastPara = -1
    val paraSpeakers = LinkedHashMap<Int, MutableList<String>>()
    for (s in sents) {
        val id = if (s.speaker == "narrator") host else s.speaker
        val list = paraSpeakers.getOrPut(s.paragraph) { mutableListOf() }
        if (id !in list) list += id
    }

    val starts = mutableListOf<Double>()
    val scenes = mutableListOf<Scene>()
    groups.forEachIndexed { i, grp ->
        val text = grp.joinToString(" ") { it.text }
        val firstWord = grp.first().firstIndex
        val lastWord = grp.last().firstIndex + grp.last().words.size
        val dirList = input.directions.filter { it.atWord in firstWord until lastWord }
        val dirs = dirList.joinToString(". ") { it.text }
        val all = "$dirs $text"
        val emotion = emotionOf(text)
        val para = grp.first().paragraph
        val named = Background.entries.firstOrNull { Regex("\\b${it.name}\\b", RegexOption.IGNORE_CASE).containsMatchIn(dirs) }
        val fromDirs = named ?: detect(dirs, BACKGROUNDS)
        if (fromDirs != null) background = fromDirs
        else if (para != lastPara) background = detect(text, BACKGROUNDS) ?: if (i == 0) Background.stage else background
        lastPara = para

        val ids = mutableListOf<String>()
        fun add(id: String) { if (id != "narrator" && id !in ids && characters.any { it.id == id }) ids += id }
        paraSpeakers[para]?.forEach(::add)
        grp.forEach { add(if (it.speaker == "narrator") host else it.speaker) }
        for (c in characters) {
            val names = listOf(c.name) + c.name.split(Regex("\\s+")).filter { it.length > 2 && !TITLES.matches(it) } + c.aliases
            if (names.any { has(all, listOf(Regex.escape(it))) }) add(c.id)
        }
        if (ids.isEmpty()) add(host)
        val cast = ids.take(3)
        val xs = when (cast.size) { 1 -> listOf(0.36f); 2 -> listOf(0.3f, 0.7f); else -> listOf(0.2f, 0.5f, 0.8f) }

        val members = cast.mapIndexed { k, id ->
            val speaking = grp.any { it.speaker == id || (it.speaker == "narrator" && id == host && input.narrator == host) }
            val own = grp.filter { it.speaker == id }.joinToString(" ") { it.text }.ifEmpty { text }
            val c = characters.first { it.id == id }
            val dirForMe = dirList.filter { has(it.text, listOf(Regex.escape(c.name.split(Regex("\\s+")).last()), Regex.escape(c.id))) }
                .joinToString(" ") { it.text }
            val flip = k > 0 && k == cast.size - 1
            if (!speaking && dirForMe.isEmpty()) {
                val react = when (emotion) {
                    Expression.surprised, Expression.happy, Expression.laughing -> Expression.happy
                    Expression.curious, Expression.thinking -> Expression.curious
                    Expression.sad -> Expression.sad
                    else -> Expression.neutral
                }
                val act = when (emotion) {
                    Expression.laughing -> Action.laugh
                    Expression.curious, Expression.thinking -> Action.think
                    else -> Action.idle
                }
                return@mapIndexed CastMember(id, act, react, xs[k], 1f, flip)
            }
            val myEmotion = if (dirForMe.isNotEmpty() && emotionOf(dirForMe) != Expression.neutral) emotionOf(dirForMe) else emotionOf(own)
            val action = if (dirForMe.isNotEmpty()) detect(dirForMe, ACTION_WORDS) ?: actionFor(own, myEmotion, speaking, i + k)
            else actionFor(own, myEmotion, speaking, i + k)
            CastMember(id, action, myEmotion, xs[k], 1f, flip)
        }

        var staged = members
        // who does what to whom: "if anyone else tickles you" brings the other person in to tickle the host
        detect(all, INTERACTION_WORDS)?.let { act ->
            val selfish = has(all, listOf("yourself", "myself", "himself", "herself", "themselves", "own"))
            val hostIdx = staged.indexOfFirst { it.characterId == host }
            if (selfish && hostIdx >= 0) {
                staged = staged.mapIndexed { k, m -> if (k == hostIdx) m.copy(action = act, target = null, expression = Expression.curious) else m }
            } else {
                var partner = staged.indexOfFirst { it.characterId != host }
                if (partner < 0) {
                    // nobody else on stage: bring in whoever the script calls "someone else", or any other cast member
                    val other = characters.firstOrNull { c -> c.id != host && c.aliases.any { it in setOf("someone else", "anyone else", "friend") } }
                        ?: characters.firstOrNull { it.id != host }
                    if (other != null) { staged = staged + CastMember(other.id, act, Expression.happy, 0.3f); partner = staged.size - 1 }
                }
                if (partner >= 0 && hostIdx >= 0) staged = staged.mapIndexed { k, m ->
                    if (k == partner) m.copy(action = act, target = host, expression = if (act == Action.tickle) Expression.happy else m.expression) else m
                }
            }
        }
        // places and solo actions for the host: in bed, writing, at a table, at the mirror…
        detect(all, PLACE_ACTION_WORDS)?.let { act ->
            staged = staged.map { m -> if (m.characterId == host && m.action !in app.dipash.pipstudio.model.INTERACTIONS && m.action != Action.wriggle) m.copy(action = act) else m }
        }
        val prop = detect(all, PROPS) ?: if ('?' in text && emotion != Expression.happy) Prop.question else Prop.none
        val camera = when {
            cast.size > 1 -> if (i % 2 == 1) Camera.medium else Camera.wide
            emotion == Expression.surprised || emotion == Expression.laughing -> Camera.close
            else -> listOf(Camera.pushIn, Camera.medium, Camera.wide, Camera.panRight, Camera.pullOut)[i % 5]
        }
        val start = if (i == 0) 0.0 else grp.first().start - 0.08
        starts += start
        scenes += stageScene(Scene("s${i + 1}", start, 0.0, text, emotion, background, prop, camera, staged.take(4)))
    }
    val tiled = scenes.mapIndexed { i, s ->
        s.copy(end = if (i < scenes.size - 1) scenes[i + 1].start else max(input.duration, s.start + 1))
    }
    return if (input.keep.any { it.locked }) mergeLocked(tiled, input.keep) else tiled
}

/** Keep the scenes the owner locked; planned scenes that overlap them are dropped, and the rest re-tiled. */
fun mergeLocked(planned: List<Scene>, locked: List<Scene>): List<Scene> {
    val keep = locked.filter { it.locked }
    val free = planned.filter { p -> keep.none { k -> p.start < k.end && p.end > k.start } }
    val all = (free + keep).sortedBy { it.start }.toMutableList()
    for (i in 0 until all.size - 1) {
        if (!all[i].locked) all[i] = all[i].copy(end = all[i + 1].start)
        else if (!all[i + 1].locked) all[i + 1] = all[i + 1].copy(start = all[i].end)
    }
    return all.mapIndexed { i, s -> s.copy(id = "s${i + 1}") }
}

/* ------------------------------ YouTube text ------------------------------ */

private val STOP = ("the a an and or but so to of in on at for with is are was were be been it its this that these those he she " +
    "they we you i me my his her their our your him them what why how when where who which there here then than " +
    "just very really about into from out up down over said says asked did does do not no yes can could would should " +
    "will shall have has had also more most some any all one two like know want wanted get got make made let lets").split(" ").toSet()

private fun fmtTime(t: Double): String {
    val s = t.toInt()
    val h = s / 3600; val m = (s % 3600) / 60; val ss = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, ss) else "%d:%02d".format(m, ss)
}

data class PublishText(val title: String, val description: String, val tags: List<String>)

private val SENTENCE_SPLIT = Regex("(?<=[.!?।])\\s+")

fun suggestPublishText(title: String, words: List<Word>, scenes: List<Scene>, characters: List<Character>): PublishText {
    val text = words.joinToString(" ") { it.text }
    val counts = LinkedHashMap<String, Int>()
    for (raw in text.lowercase().split(Regex("\\s+"))) {
        val w = raw.replace(Regex("[^\\p{L}\\p{N}'-]"), "")
        if (w.length < 4 || w in STOP) continue
        counts[w] = (counts[w] ?: 0) + 1
    }
    val keywords = counts.entries.sortedByDescending { it.value }.take(8).map { it.key }
    val firstSentences = text.split(SENTENCE_SPLIT).take(2).joinToString(" ")
    val names = characters.map { it.name }

    // chapters: YouTube needs the first at 0:00, at least three, each at least 10 s long
    val chapters = mutableListOf<Pair<Double, String>>()
    var lastT = -999.0
    for (s in scenes) {
        if (s.start - lastT < 25) continue
        val label = s.text.split(SENTENCE_SPLIT).first().replace(Regex("^(\\w+):\\s*"), "").take(60)
        chapters += if (chapters.isEmpty()) 0.0 to "Intro" else s.start to label
        lastT = s.start
    }
    val chapterText = if (chapters.size >= 3 && words.isNotEmpty() && words.last().end > 60)
        "\n\nChapters\n" + chapters.joinToString("\n") { "${fmtTime(it.first)} ${it.second}" } else ""
    val hashtags = keywords.take(3).joinToString(" ") { "#" + it.replace(Regex("[^\\p{L}\\p{N}]"), "") }
    return PublishText(
        title = title.take(100),
        description = "$firstSentences\n\nStarring ${names.joinToString(", ")}.$chapterText\n\n$hashtags".trim(),
        tags = (keywords + names.map { it.lowercase() } + listOf("animation", "cartoon")).distinct().take(15),
    )
}

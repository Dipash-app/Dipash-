package app.dipash.pipstudio.ai

import app.dipash.pipstudio.core.Age
import app.dipash.pipstudio.core.RoleSpec
import app.dipash.pipstudio.core.makeCharacter
import app.dipash.pipstudio.core.stageScene
import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.Background
import app.dipash.pipstudio.model.Camera
import app.dipash.pipstudio.model.CastMember
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.INTERACTIONS
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.Scene

/*
 * The "form" the on-phone model fills in. Small models are unreliable with long or free answers, so each answer is
 * a few short lines using words from fixed lists; the parser accepts near-misses ("tickling", "Tickles") and
 * drops anything it can't place, and the rules planner's scene is kept when nothing usable comes back.
 */

private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

private val ACTION_WORDS: Map<String, Action> = buildMap {
    Action.entries.forEach { put(norm(it.name), it) }
    put("high five", Action.highFive); put("highfive", Action.highFive); put("talk to", Action.talkTo); put("talk", Action.talkTo)
    put("talking", Action.talkTo); put("tickling", Action.tickle); put("tickles", Action.tickle); put("hugging", Action.hug); put("hugs", Action.hug)
    put("whispering", Action.whisper); put("whispers", Action.whisper); put("laughing", Action.laugh); put("laughs", Action.laugh)
    put("squirm", Action.wriggle); put("squirming", Action.wriggle); put("wriggling", Action.wriggle); put("giggle", Action.wriggle)
    put("sitting", Action.sit); put("sits", Action.sit); put("in bed", Action.inBed); put("bed", Action.inBed); put("lying in bed", Action.inBed)
    put("sleeping", Action.sleep); put("asleep", Action.sleep); put("writing", Action.write); put("writes", Action.write)
    put("at table", Action.atTable); put("at the table", Action.atTable); put("table", Action.atTable)
    put("waving", Action.wave); put("waves", Action.wave); put("pointing", Action.point); put("point at", Action.pointAt)
    put("thinking", Action.think); put("thinks", Action.think); put("explaining", Action.explain); put("explains", Action.explain)
    put("shrugging", Action.shrug); put("jumping", Action.jump); put("celebrating", Action.celebrate); put("walking", Action.walk)
    put("walks in", Action.walk); put("look up", Action.lookUp); put("looking up", Action.lookUp); put("crying", Action.sad)
    put("cover face", Action.coverFace); put("covering face", Action.coverFace); put("phone", Action.phoneCall); put("on the phone", Action.phoneCall)
    put("phone call", Action.phoneCall); put("looking in mirror", Action.mirror); put("mirror", Action.mirror); put("standing", Action.idle)
    put("listening", Action.idle); put("listen", Action.idle); put("hand on shoulder", Action.shoulder); put("comfort", Action.shoulder)
    put("give", Action.give); put("gives", Action.give); put("scratch head", Action.scratchHead); put("surprise", Action.surprised)
}

private val FEELING_WORDS: Map<String, Expression> = buildMap {
    Expression.entries.forEach { put(norm(it.name), it) }
    put("calm", Expression.neutral); put("excited", Expression.happy); put("joyful", Expression.happy); put("smiling", Expression.happy)
    put("laugh", Expression.laughing); put("scared", Expression.worried); put("afraid", Expression.worried); put("anxious", Expression.worried)
    put("nervous", Expression.worried); put("embarrassed", Expression.worried); put("confused", Expression.thinking); put("thoughtful", Expression.thinking)
    put("shocked", Expression.surprised); put("amazed", Expression.surprised); put("upset", Expression.sad); put("lonely", Expression.sad)
    put("annoyed", Expression.angry); put("frustrated", Expression.angry); put("sleepy", Expression.tired); put("bored", Expression.tired)
    put("interested", Expression.curious); put("puzzled", Expression.curious); put("mischievous", Expression.happy); put("playful", Expression.happy)
}

private val PLACE_WORDS: Map<String, Background> = buildMap {
    Background.entries.forEach { put(norm(it.name), it) }
    put("room", Background.room); put("empty room", Background.room); put("home", Background.room); put("living room", Background.room)
    put("school", Background.classroom); put("class", Background.classroom); put("office", Background.desk); put("study", Background.desk)
    put("outside", Background.park); put("garden", Background.park); put("city", Background.street); put("road", Background.street)
    put("night", Background.bedroom); put("bed", Background.bedroom); put("lab", Background.classroom); put("laboratory", Background.classroom)
    put("studio", Background.stage); put("none", Background.plain); put("blank", Background.plain)
}

private val PROP_WORDS: Map<String, Prop> = buildMap {
    Prop.entries.forEach { put(norm(it.name), it) }
    put("loop", Prop.tangle); put("scribble", Prop.tangle); put("tangle of thoughts", Prop.tangle); put("thought bubble", Prop.thought)
    put("thoughts", Prop.thought); put("speech bubble", Prop.speech); put("bubble", Prop.speech); put("notebook", Prop.journal)
    put("diary", Prop.journal); put("idea", Prop.lightbulb); put("light bulb", Prop.lightbulb); put("bulb", Prop.lightbulb)
    put("question mark", Prop.question); put("exclamation", Prop.exclaim); put("money", Prop.coin); put("earth", Prop.globe)
    put("sleep", Prop.zzz); put("love", Prop.heart); put("time", Prop.clock); put("coffee", Prop.mug); put("tea", Prop.mug); put("nothing", Prop.none)
}

private val CAMERA_WORDS: Map<String, Camera> = buildMap {
    Camera.entries.forEach { put(norm(it.name), it) }
    put("close up", Camera.close); put("closeup", Camera.close); put("push in", Camera.pushIn); put("zoom in", Camera.pushIn)
    put("pull out", Camera.pullOut); put("zoom out", Camera.pullOut); put("pan left", Camera.panLeft); put("pan right", Camera.panRight)
}

/** The longest key found at the start of (or inside) the text. */
private fun <T> lookup(raw: String, table: Map<String, T>): T? {
    val t = norm(raw)
    if (t.isEmpty()) return null
    table[t]?.let { return it }
    return table.entries.filter { (k, _) -> Regex("(^| )${Regex.escape(k)}( |$)").containsMatchIn(t) }.maxByOrNull { it.key.length }?.value
}

object SceneForm {
    private fun list(e: List<String>) = e.joinToString(", ")
    private val actionList = list(Action.entries.map { it.name })
    private val feelingList = list(Expression.entries.map { it.name })
    private val placeList = list(Background.entries.map { it.name })
    private val propList = list(Prop.entries.map { it.name })
    private val cameraList = list(Camera.entries.map { it.name })

    val SCENE_SYSTEM = """
        You plan one scene of a short animated explainer video drawn with simple cartoon characters.
        Answer ONLY with these lines, using only words from the lists:
        PLACE: one of [$placeList]
        CAMERA: one of [$cameraList]
        PROP: one of [$propList]
        Then one line for each person on screen (1 to 3 people):
        NAME: ACTION, FEELING
        or, when they do something to someone: NAME: ACTION to OTHER NAME, FEELING
        ACTION is one of [$actionList].
        FEELING is one of [$feelingList].
        NAME is someone from the cast, or a new simple role like Teacher or Mum.
        Show what the narration describes. If it says someone else does something to the host, show that person doing it.
        Example:
        PLACE: room
        CAMERA: medium
        PROP: none
        Friend: tickle to Pip, happy
        Pip: wriggle, laughing
    """.trimIndent()

    fun scenePrompt(sceneText: String, storySoFar: String, videoPrompt: String, scenePrompt: String, notes: String,
                    cast: List<Character>, speaker: String?): String = buildString {
        if (videoPrompt.isNotBlank()) appendLine("Directions for the whole video: ${videoPrompt.trim()}")
        if (storySoFar.isNotBlank()) appendLine("Story so far: ${storySoFar.trim()}")
        appendLine("Cast: " + cast.joinToString("; ") { c -> c.name + if (c.role.isNotBlank()) " (${c.role})" else "" })
        speaker?.let { appendLine("Speaking: $it") }
        if (notes.isNotBlank()) appendLine("Stage notes: ${notes.trim()}")
        appendLine("Narration of this scene: \"${sceneText.trim().take(700)}\"")
        if (scenePrompt.isNotBlank()) appendLine("The video maker asks for this scene: ${scenePrompt.trim()}")
        append("Plan the scene now, in the exact format.")
    }

    const val CASTING_SYSTEM = """You read the script of a short animated explainer video and list the people its scenes should show, besides the host.
Answer one person per line: NAME | ROLE | AGE | LOOK
AGE is child, teen, adult or elder. LOOK is two or three words (for example: glasses, tall, apron).
At most 5 people. Use roles the script mentions or implies (a friend, a doctor, a parent, a crowd). If nobody else is needed, answer NONE."""

    fun castingPrompt(script: String, host: String, videoPrompt: String): String = buildString {
        appendLine("Host: $host")
        if (videoPrompt.isNotBlank()) appendLine("Directions: ${videoPrompt.trim()}")
        appendLine("Script:")
        appendLine(script.trim().take(3500))
        append("List the people now.")
    }

    fun parseCasting(text: String): List<RoleSpec> = text.lines().mapNotNull { line ->
        val parts = line.trim().trimStart('-', '*', '•', ' ').split('|').map { it.trim() }
        if (parts.size < 2 || parts[0].isEmpty() || parts[0].equals("none", true) || parts[0].equals("name", true)) return@mapNotNull null
        val name = parts[0].replace(Regex("[^\\p{L}\\p{N} '-]"), "").trim().take(24)
        if (name.isEmpty()) return@mapNotNull null
        val age = Age.entries.firstOrNull { parts.getOrNull(2)?.lowercase()?.contains(it.name) == true } ?: Age.adult
        RoleSpec(name, parts[1].take(40), age, parts.getOrNull(3)?.take(60) ?: "", aliases = listOf(parts[1].lowercase().take(40)))
    }.distinctBy { it.name.lowercase() }.take(5)

    class Parsed(val scene: Scene, val newCharacters: List<Character>, val understood: Boolean)

    /**
     * Apply a model answer to [base]. People named but not in [cast] become new characters (returned so the project can
     * keep them). If no person line can be used, the base scene is returned with understood = false.
     */
    fun parseScene(text: String, base: Scene, cast: List<Character>, host: String): Parsed {
        var place: Background? = null; var camera: Camera? = null; var prop: Prop? = null
        data class Line(val who: String, val action: Action, val target: String?, val feeling: Expression?)
        val people = mutableListOf<Line>()
        for (raw in text.lines()) {
            val line = raw.trim().trimStart('-', '*', '•').trim().removeSurrounding("**")
            val c = line.indexOf(':')
            if (c <= 0) continue
            val key = line.substring(0, c).replace("*", "").trim()
            val value = line.substring(c + 1).trim()
            when (key.lowercase()) {
                "place", "location", "background", "setting" -> place = lookup(value, PLACE_WORDS) ?: place
                "camera", "shot" -> camera = lookup(value, CAMERA_WORDS) ?: camera
                "prop", "object" -> prop = lookup(value, PROP_WORDS) ?: prop
                else -> {
                    if (key.length > 24) continue
                    val parts = value.split(',').map { it.trim() }
                    val actPart = parts.firstOrNull() ?: continue
                    val toMatch = Regex("\\b(?:to|at|with|on)\\s+(.+)$", RegexOption.IGNORE_CASE).find(actPart)
                    val action = lookup(if (toMatch != null) actPart.substring(0, toMatch.range.first) else actPart, ACTION_WORDS)
                        ?: lookup(actPart, ACTION_WORDS) ?: continue
                    val feeling = parts.drop(1).firstNotNullOfOrNull { lookup(it, FEELING_WORDS) } ?: lookup(actPart, FEELING_WORDS)
                    people += Line(key, action, toMatch?.groupValues?.get(1)?.trim(), feeling)
                }
            }
        }
        // resolve names: cast name, first name, role or alias; otherwise a new character
        val newChars = mutableListOf<Character>()
        val all = cast.toMutableList()
        fun resolve(name: String): String? {
            val n = norm(name).removePrefix("the ").removePrefix("a ").removePrefix("an ")
            if (n.isEmpty() || n in setOf("nobody", "none", "no one", "narrator")) return null
            all.firstOrNull { norm(it.name) == n || it.id == n }?.let { return it.id }
            all.firstOrNull { c -> norm(c.name).split(' ').any { it == n } || norm(c.role) == n || c.aliases.any { norm(it) == n } }?.let { return it.id }
            if (n in setOf("you", "me", "i", "host")) return host
            if (n.length > 20 || n.split(' ').size > 3) return null
            val made = makeCharacter(RoleSpec(name.trim().replaceFirstChar { it.uppercase() }, n), all.map { it.id }.toSet())
            all += made; newChars += made
            return made.id
        }
        val members = mutableListOf<CastMember>()
        for (l in people) {
            val id = resolve(l.who) ?: continue
            if (members.any { it.characterId == id }) continue
            val target = l.target?.let { resolve(it) }?.takeIf { it != id && l.action in INTERACTIONS }
            members += CastMember(id, l.action, l.feeling ?: base.emotion, 0.5f, target = target)
            if (members.size == 3) break
        }
        // a target named only in someone's line still has to be on stage
        members.toList().mapNotNull { it.target }.filter { t -> members.none { it.characterId == t } }.forEach { t ->
            if (members.size < 4) members += CastMember(t, Action.idle, Expression.neutral, 0.5f)
        }
        if (members.isEmpty()) return Parsed(base, emptyList(), false)
        members.forEachIndexed { i, m -> members[i] = m.copy(x = (i + 1f) / (members.size + 1)) }
        val scene = stageScene(base.copy(
            background = place ?: base.background, camera = camera ?: base.camera, prop = prop ?: base.prop,
            emotion = members.firstOrNull { it.characterId == host }?.expression ?: base.emotion,
            cast = members, plannedBy = "ai",
        ))
        return Parsed(scene, newChars.filter { c -> scene.cast.any { it.characterId == c.id } }, true)
    }
}

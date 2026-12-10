package app.dipash.pipstudio.core

import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.CastMember
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.INTERACTIONS
import app.dipash.pipstudio.model.Scene
import kotlin.math.abs

/**
 * Places the cast so interactions read: whoever tickles, hugs or whispers stands next to the person they do it
 * to and faces them, and that person reacts (a tickle makes them wriggle and laugh). Everyone else spreads out and
 * faces the middle. Used by both planners and after the owner edits a scene.
 */
fun stageScene(scene: Scene): Scene {
    if (scene.cast.isEmpty()) return scene
    val cast = scene.cast.map { m -> if (m.target != null && m.target !in scene.cast.map { it.characterId }) m.copy(target = null) else m }
        .toMutableList()
    // spread everyone evenly first (keeps the planner's order, left to right)
    val n = cast.size
    val xs = when (n) { 1 -> listOf(0.36f); 2 -> listOf(0.3f, 0.7f); 3 -> listOf(0.2f, 0.5f, 0.8f); else -> List(n) { 0.12f + 0.76f * it / (n - 1) } }
    val order = cast.indices.sortedBy { cast[it].x }
    order.forEachIndexed { k, i -> cast[i] = cast[i].copy(x = xs[k]) }

    val busy = HashSet<String>()
    for (i in cast.indices) {
        val m = cast[i]
        if (m.action !in INTERACTIONS || m.target == null) continue
        val ti = cast.indexOfFirst { it.characterId == m.target }
        if (ti < 0 || ti == i) { cast[i] = m.copy(target = null); continue }
        val t = cast[ti]
        val gap = when (m.action) {
            Action.hug -> 0.12f; Action.tickle -> 0.19f; Action.whisper -> 0.16f; Action.shoulder -> 0.19f
            Action.highFive, Action.give -> 0.21f; else -> 0.27f
        }
        val side = if (m.x <= t.x) -1 else 1
        val x = (t.x + side * gap).coerceIn(0.1f, 0.9f)
        cast[i] = m.copy(x = x, flip = side > 0)
        busy += m.characterId
        // the other person reacts, unless the planner already gave them something to do
        if (t.characterId !in busy) {
            val faceActor = x < t.x
            val reacted = when (m.action) {
                Action.tickle -> t.copy(action = Action.wriggle, expression = Expression.laughing)
                Action.hug -> t.copy(action = if (t.action == Action.idle) Action.hug else t.action, target = m.characterId, expression = Expression.happy)
                Action.highFive -> t.copy(action = Action.highFive, target = m.characterId, expression = Expression.happy)
                Action.whisper -> t.copy(expression = if (t.expression == Expression.neutral) Expression.curious else t.expression)
                Action.talkTo, Action.pointAt -> t.copy(expression = if (t.expression == Expression.neutral) Expression.curious else t.expression)
                else -> t
            }
            cast[ti] = reacted.copy(flip = faceActor)
            busy += t.characterId
        }
    }
    // a reaction pair that both got "hug"/"highFive" must face each other and stand close
    for (i in cast.indices) {
        val m = cast[i]
        if (m.characterId in busy) continue
        // everyone else faces the middle of the stage
        cast[i] = m.copy(flip = m.x > 0.55f)
    }
    // keep people from standing on top of each other (except a hug)
    val sorted = cast.indices.sortedBy { cast[it].x }
    for (k in 1 until sorted.size) {
        val a = cast[sorted[k - 1]]; val b = cast[sorted[k]]
        val hugging = (a.action == Action.hug && a.target == b.characterId) || (b.action == Action.hug && b.target == a.characterId)
        val min = if (hugging) 0.11f else 0.17f
        if (abs(b.x - a.x) < min) cast[sorted[k]] = b.copy(x = (a.x + min).coerceAtMost(0.94f))
    }
    return scene.copy(cast = cast)
}

/** Interaction words a script or note may use, and the action they mean. */
val INTERACTION_WORDS: List<Pair<Action, List<String>>> = listOf(
    Action.tickle to listOf("tickle", "tickles", "tickling", "tickled", "गुदगुदी"),
    Action.hug to listOf("hug", "hugs", "hugging", "embrace"),
    Action.whisper to listOf("whisper", "whispers"),
    Action.highFive to listOf("high five", "high-five", "high fives"),
    Action.give to listOf("gives", "hands over", "hand over", "passes"),
    Action.shoulder to listOf("hand on", "pats", "comfort"),
)

/** Solo action words for notes and scripts (a person in bed, at a desk…). */
val PLACE_ACTION_WORDS: List<Pair<Action, List<String>>> = listOf(
    Action.sleep to listOf("asleep", "sleeping", "falls asleep"),
    Action.inBed to listOf("in bed", "lying in bed", "can't sleep", "cannot sleep", "awake at night", "2am", "3am"),
    Action.write to listOf("writes", "writing", "journal", "diary", "write it down"),
    Action.atTable to listOf("at the table", "at a table", "dinner table", "around the table"),
    Action.sit to listOf("sits", "sitting", "sat down"),
    Action.mirror to listOf("mirror", "reflection"),
    Action.phoneCall to listOf("on the phone", "phone call", "calls", "rings"),
    Action.coverFace to listOf("embarrass", "cringe", "covers his face", "covers her face", "facepalm"),
)

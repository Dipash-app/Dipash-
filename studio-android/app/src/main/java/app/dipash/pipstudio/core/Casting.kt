package app.dipash.pipstudio.core

import app.dipash.pipstudio.model.Brows
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.CharacterLook
import app.dipash.pipstudio.model.Ears
import app.dipash.pipstudio.model.Extra
import app.dipash.pipstudio.model.Glasses
import app.dipash.pipstudio.model.Hair
import app.dipash.pipstudio.model.HeadShape
import app.dipash.pipstudio.model.Outfit

enum class Age { child, teen, adult, elder }

/** A person the video needs, before they're drawn. */
data class RoleSpec(val name: String, val role: String, val age: Age = Age.adult, val lookWords: String = "", val aliases: List<String> = emptyList())

private val ACCENTS = listOf("#3D7DD8", "#2FA36B", "#E0457B", "#7C5CFF", "#F2A541", "#14B8A6", "#8E5A3C", "#111111")
private val CAPTIONS = listOf("#7FDBFF", "#9BE564", "#FF9EC7", "#C3B5FF", "#FFD166", "#7FF0E0", "#FFB38A", "#E6E1D6")

private fun has(text: String, vararg words: String) = words.any { Regex("(^|[^\\p{L}])${Regex.escape(it)}", RegexOption.IGNORE_CASE).containsMatchIn(text) }

/**
 * Draws a character for a role in the Sci-Loops style: age, body, hair and clothes follow the role words
 * ("doctor" → lab coat and glasses, "grandma" → bun and wrinkles, "baby" → small with a big head), the rest is varied
 * but repeatable (the same role always looks the same).
 */
fun makeCharacter(spec: RoleSpec, takenIds: Set<String> = emptySet()): Character {
    val words = "${spec.role} ${spec.lookWords} ${spec.name}".lowercase()
    val seed = words.hashCode().let { if (it < 0) -it else it }
    fun <T> pick(list: List<T>, salt: Int = 0) = list[(seed / (salt * 7 + 1) + salt) % list.size]

    val female = has(words, "mum", "mom", "mother", "woman", "girl", "sister", "grandma", "grandmother", "aunt", "lady", "she", "her", "daughter", "wife", "queen", "nurse")
    val male = has(words, "dad", "father", "man", "boy", "brother", "grandpa", "grandfather", "uncle", "he", "him", "son", "husband", "king", "guy")
    val age = when {
        has(words, "baby", "toddler", "infant") -> Age.child
        has(words, "kid", "child", "boy", "girl", "classmate", "student", "son", "daughter", "little") -> if (spec.age == Age.adult) Age.child else spec.age
        has(words, "teen", "teenager") -> Age.teen
        has(words, "grandma", "grandpa", "grandmother", "grandfather", "old", "elder", "elderly", "senior") -> Age.elder
        else -> spec.age
    }
    var hair = when {
        age == Age.elder && male -> pick(listOf(Hair.bald, Hair.side, Hair.tuft))
        age == Age.elder -> pick(listOf(Hair.bun, Hair.bob, Hair.curly))
        female -> pick(listOf(Hair.long, Hair.ponytail, Hair.bob, Hair.bun, Hair.curly))
        male -> pick(listOf(Hair.short, Hair.side, Hair.curly, Hair.spikes, Hair.bald))
        else -> pick(listOf(Hair.short, Hair.side, Hair.curly, Hair.bald, Hair.ponytail, Hair.bob))
    }
    var outfit = when {
        has(words, "doctor", "scientist", "researcher", "professor", "dentist", "chemist") -> Outfit.labcoat
        has(words, "chef", "cook", "baker", "waiter") -> Outfit.apron
        has(words, "boss", "manager", "office", "teacher", "lawyer", "businessman", "interviewer") -> Outfit.shirt
        has(words, "pyjama", "pajama", "sleepy", "night") -> Outfit.pyjamas
        has(words, "robot", "ai", "computer") -> Outfit.robot
        age == Age.child || age == Age.teen -> pick(listOf(Outfit.hoodie, Outfit.tshirt, Outfit.plain), 1)
        female -> pick(listOf(Outfit.dress, Outfit.sweater, Outfit.tshirt, Outfit.hoodie), 1)
        else -> pick(listOf(Outfit.tshirt, Outfit.hoodie, Outfit.shirt, Outfit.sweater, Outfit.plain), 1)
    }
    if (has(words, "crowd", "stranger", "person", "people", "extra")) { outfit = Outfit.plain; hair = Hair.bald }
    val glasses = when {
        has(words, "glasses", "doctor", "scientist", "professor", "teacher", "nerd", "librarian") -> Glasses.round
        age == Age.elder -> pick(listOf(Glasses.round, Glasses.none, Glasses.square), 2)
        else -> if (pick(listOf(0, 0, 0, 1), 3) == 1) Glasses.square else Glasses.none
    }
    val extra = when {
        has(words, "coach", "sport", "player", "cap") -> Extra.cap
        age == Age.elder -> Extra.wrinkles
        has(words, "beard") -> Extra.beard
        has(words, "mustache", "moustache") -> Extra.mustache
        else -> Extra.none
    }
    val (height, head) = when (age) {
        Age.child -> if (has(words, "baby", "toddler", "infant")) 0.62f to 1.18f else 0.78f to 1.12f
        Age.teen -> 0.95f to 1.04f
        Age.adult -> pick(listOf(1.05f, 1.1f, 1.15f, 1.0f), 4) to 0.98f
        Age.elder -> 1.0f to 1.0f
    }
    val build = when {
        has(words, "round", "big", "chubby", "strong") -> 1.3f
        has(words, "thin", "slim", "skinny", "tall") -> 0.85f
        else -> pick(listOf(1f, 1f, 1.1f, 0.92f, 1.2f), 5)
    }
    val i = seed % ACCENTS.size
    val look = CharacterLook(HeadShape.round, Ears.round, hair, outfit, glasses, extra, ACCENTS[i], height, head, Brows.soft, build, nose = true)
    val name = spec.name.trim().ifEmpty { spec.role.trim().replaceFirstChar { it.uppercase() } }.take(24)
    val base = "gen-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "person" }
    var id = base
    var n = 2
    while (id in takenIds) id = "$base-${n++}"
    val aliases = (spec.aliases + spec.role.lowercase()).filter { it.isNotBlank() && !it.equals(name, true) }.distinct()
    return Character(id, name, personality = spec.lookWords, role = spec.role, look = look, captionColor = CAPTIONS[i], aliases = aliases)
}

/** Roles a script asks for, found by words (used when the on-phone AI isn't available, and to seed it). */
private val ROLE_WORDS: List<Pair<RoleSpec, List<String>>> = listOf(
    RoleSpec("Friend", "friend", Age.child, aliases = listOf("friend", "someone else", "anyone else", "somebody else", "another person", "other person", "classmate", "buddy"))
        to listOf("someone else", "anyone else", "somebody else", "another person", "friend", "classmate", "buddy", "दोस्त"),
    RoleSpec("Mum", "mum", Age.adult, aliases = listOf("mum", "mom", "mother", "mummy", "mommy", "माँ")) to listOf("mum", "mom", "mother", "mummy", "mommy", "माँ"),
    RoleSpec("Dad", "dad", Age.adult, aliases = listOf("dad", "father", "daddy", "पापा")) to listOf("dad", "father", "daddy", "पापा"),
    RoleSpec("Doctor", "doctor", Age.adult, aliases = listOf("doctor", "scientist", "researcher", "neuroscientist")) to listOf("doctor", "scientist", "researcher", "neuroscientist", "डॉक्टर"),
    RoleSpec("Teacher", "teacher", Age.adult, aliases = listOf("teacher", "professor")) to listOf("teacher", "टीचर"),
    RoleSpec("Grandma", "grandma", Age.elder, aliases = listOf("grandma", "grandmother", "granny", "दादी", "नानी")) to listOf("grandma", "grandmother", "granny", "दादी", "नानी"),
    RoleSpec("Grandpa", "grandpa", Age.elder, aliases = listOf("grandpa", "grandfather", "दादा", "नाना")) to listOf("grandpa", "grandfather", "दादा", "नाना"),
    RoleSpec("Baby", "baby", Age.child, aliases = listOf("baby", "infant", "toddler")) to listOf("baby", "infant", "toddler"),
    RoleSpec("Sister", "sister", Age.teen, aliases = listOf("sister", "बहन")) to listOf("sister", "बहन"),
    RoleSpec("Brother", "brother", Age.teen, aliases = listOf("brother", "भाई")) to listOf("brother", "भाई"),
    RoleSpec("Boss", "boss", Age.adult, aliases = listOf("boss", "manager")) to listOf("boss", "manager"),
    RoleSpec("Stranger", "stranger", Age.adult, aliases = listOf("stranger", "people", "everyone", "crowd")) to listOf("stranger", "crowd", "people around", "everyone else"),
)

/** The extra people a script needs, by role words, most mentioned first (at most [max]). */
fun rolesFromScript(script: String, max: Int = 5): List<RoleSpec> =
    ROLE_WORDS.map { (spec, words) -> spec to words.sumOf { w -> Regex("(^|[^\\p{L}])${Regex.escape(w)}", RegexOption.IGNORE_CASE).findAll(script).count() } }
        .filter { it.second > 0 }.sortedByDescending { it.second }.take(max).map { it.first }

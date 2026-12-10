package app.dipash.pipstudio.model

const val PIP_ACCENT = "#E8532B"

/** Built-in cast. Pip follows the Sci-Loops drawings: round head, one curl, soft thick brows, dot eyes, a small "c"
 *  nose, an oversized sweater with a rolled collar and a hanging red-orange tab, puffy sleeves, stick legs, slippers. */
val BUILT_IN_CHARACTERS: List<Character> = listOf(
    Character(
        id = "pip", name = "Pip", personality = "Curious, funny, a little anxious", role = "Main host",
        captionColor = "#FFD166", builtIn = true,
        look = CharacterLook(HeadShape.round, Ears.round, Hair.curl, Outfit.sweater, Glasses.none, Extra.none, PIP_ACCENT, 0.92f, 1.08f,
            Brows.soft, nose = true),
    ),
    Character(
        id = "max", name = "Professor Max", personality = "Patient, clever, loves facts", role = "Explains facts",
        captionColor = "#7FDBFF", builtIn = true,
        look = CharacterLook(HeadShape.oval, Ears.round, Hair.tuft, Outfit.labcoat, Glasses.round, Extra.mustache, "#3D7DD8", 1.15f, 0.95f),
    ),
    Character(
        id = "coco", name = "Coco", personality = "Cute, innocent, easily amazed", role = "Comic relief",
        captionColor = "#FF9EC7", builtIn = true,
        look = CharacterLook(HeadShape.round, Ears.cat, Hair.bob, Outfit.dress, Glasses.none, Extra.none, "#E0457B", 0.82f, 1.1f),
    ),
    Character(
        id = "extra", name = "Friend", personality = "Anyone: a classmate, a stranger, the crowd", role = "Extra",
        captionColor = "#E6E1D6", builtIn = true,
        look = CharacterLook(HeadShape.round, Ears.round, Hair.bald, Outfit.plain, Glasses.none, Extra.none, PIP_ACCENT, 0.92f, 1.04f,
            Brows.soft, nose = true),
    ),
    Character(
        id = "robo", name = "Robo", personality = "Precise, literal, secretly kind", role = "Technology expert",
        captionColor = "#9BE564", builtIn = true,
        look = CharacterLook(HeadShape.square, Ears.none, Hair.bald, Outfit.robot, Glasses.none, Extra.antenna, "#2FA36B", 1.05f, 1f),
    ),
)

fun newCharacterId(name: String): String {
    val base = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "character" }
    val suffix = (1..4).map { "abcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("")
    return "$base-$suffix"
}

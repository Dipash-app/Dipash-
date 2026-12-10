@file:Suppress("EnumEntryName")

package app.dipash.pipstudio.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The same data model as the web studio (studio/src/shared/types.ts), so names match its JSON.

enum class HeadShape { round, oval, square, bean }
enum class Ears { round, cat, bear, pointy, none }
enum class Hair { curl, spikes, tuft, bun, bob, bald, short, side, curly, long, ponytail }
enum class Outfit { sweater, turtleneck, labcoat, tshirt, dress, hoodie, robot, plain, shirt, apron, pyjamas }
enum class Glasses { none, round, square }
enum class Extra { none, mustache, antenna, bowtie, beard, cap, wrinkles }
/** thin: a short arched line. soft: thick rounded outlined brows (the Sci-Loops look). */
enum class Brows { thin, soft }

@Serializable
data class CharacterLook(
    val headShape: HeadShape = HeadShape.round,
    val ears: Ears = Ears.round,
    val hair: Hair = Hair.curl,
    val outfit: Outfit = Outfit.turtleneck,
    val glasses: Glasses = Glasses.none,
    val extra: Extra = Extra.none,
    /** The one accent colour, as #RRGGBB. */
    val accent: String = "#E8532B",
    /** Overall height multiplier, 0.75–1.25. */
    val height: Float = 1f,
    /** Head size multiplier, 0.8–1.25. */
    val headSize: Float = 1f,
    val brows: Brows = Brows.thin,
    /** Body width multiplier, 0.8 (slim) to 1.35 (round). */
    val build: Float = 1f,
    /** A small "c" nose. */
    val nose: Boolean = false,
)

@Serializable
data class Character(
    val id: String,
    val name: String,
    val personality: String = "",
    val role: String = "",
    val look: CharacterLook = CharacterLook(),
    val captionColor: String = "#FFD166",
    val builtIn: Boolean = false,
    /** Other words the script may use for them ("someone else", "your mum"). */
    val aliases: List<String> = emptyList(),
)

enum class Expression { neutral, happy, sad, surprised, worried, thinking, angry, tired, laughing, curious }

enum class Action {
    idle, wave, point, think, explain, shrug, scratchHead, jump, laugh, surprised, walk, lookUp, celebrate, sad,
    // with someone else (CastMember.target)
    tickle, hug, shoulder, whisper, highFive, give, pointAt, talkTo,
    // reactions and places
    wriggle, sit, atTable, inBed, sleep, write, coverFace, phoneCall, mirror,
}

/** Actions done to or with another character. */
val INTERACTIONS = setOf(Action.tickle, Action.hug, Action.shoulder, Action.whisper, Action.highFive, Action.give, Action.pointAt, Action.talkTo)

/** Mouth shapes (Rhubarb names). X = rest. */
enum class Viseme { A, B, C, D, E, F, G, H, X }

@Serializable
data class MouthCue(val start: Double, val end: Double, val value: Viseme)

@Serializable
data class Word(
    /** Exactly as written in the script, punctuation kept. */
    val text: String,
    val start: Double,
    val end: Double,
    /** Character id, or "narrator". */
    val speaker: String,
    /** Index of the script line it came from. */
    val line: Int,
)

enum class Background { plain, room, bedroom, street, classroom, park, desk, kitchen, space, stage }

enum class Prop { none, tangle, thought, speech, journal, phone, lightbulb, question, spiral, clock, mug, book, heart, star, coin, exclaim, globe, rain, zzz }

enum class Camera { wide, medium, close, pushIn, pullOut, panLeft, panRight }

@Serializable
data class CastMember(
    val characterId: String,
    val action: Action = Action.idle,
    val expression: Expression = Expression.neutral,
    /** Horizontal position 0..1 of the stage width. */
    val x: Float = 0.5f,
    val scale: Float = 1f,
    /** Mirror horizontally (face left). */
    val flip: Boolean = false,
    /** Who an interaction (tickle, hug…) is done to. */
    val target: String? = null,
)

@Serializable
data class Scene(
    val id: String,
    val start: Double,
    val end: Double,
    val text: String,
    val emotion: Expression = Expression.neutral,
    val background: Background = Background.plain,
    val prop: Prop = Prop.none,
    val camera: Camera = Camera.medium,
    val cast: List<CastMember> = emptyList(),
    /** Locked scenes are kept when the planner runs again. */
    val locked: Boolean = false,
    /** A picture filling the frame instead of the drawn place: "asset:pictures/x.jpg" or a file in the project. */
    val image: String? = null,
    /** Draw the cast over the picture. */
    val showCast: Boolean = true,
    /** The owner's directions for this scene, for the AI director. */
    val prompt: String = "",
    /** How the scene was planned: "rules", "ai" or "you". */
    val plannedBy: String = "rules",
)

enum class CaptionKind { sentence, word, karaoke, pop, off }
enum class CaptionFont { Sora, Inter, Poppins, PatrickHand, Kalam }
enum class CaptionPosition { bottom, middle, top }

@Serializable
data class CaptionStyle(
    val kind: CaptionKind = CaptionKind.word,
    val font: CaptionFont = CaptionFont.Sora,
    /** Pixels at 1080p height. */
    val size: Int = 64,
    val position: CaptionPosition = CaptionPosition.bottom,
    val color: String = "#FFFFFF",
    val highlight: String = "#FFD166",
    val box: Boolean = true,
    val speakerColors: Boolean = true,
)

enum class Aspect(val label: String) { wide("16:9"), tall("9:16") }
enum class Language(val label: String, val locale: String) { en("English", "en-US"), hi("हिन्दी (Hindi)", "hi-IN") }
enum class Privacy { @SerialName("private") Private, @SerialName("unlisted") Unlisted, @SerialName("public") Public }

@Serializable
data class ThumbnailSettings(
    val text: String = "",
    val expression: Expression = Expression.worried,
    /** A smaller handwritten line under the title, like "Can't sleep?". */
    val subtitle: String = "",
    val files: List<String> = emptyList(),
    val chosen: String? = null,
)

@Serializable
data class PublishSettings(
    val title: String = "",
    val description: String = "",
    val tags: List<String> = emptyList(),
    val privacy: Privacy = Privacy.Private,
    /** ISO-8601 time; when set, the video goes out private and YouTube publishes it then. */
    val publishAt: String? = null,
    val madeForKids: Boolean = false,
    val youtubeId: String? = null,
    val uploadedAt: String? = null,
)

@Serializable
data class RenderInfo(val file: String, val at: String, val aspect: Aspect, val width: Int, val height: Int)

@Serializable
data class Project(
    val id: String,
    val title: String = "Untitled video",
    val script: String = "",
    val language: Language = Language.en,
    val aspect: Aspect = Aspect.wide,
    /** Who reads lines without a "NAME:" prefix: a character id, or "narrator" (off-screen). */
    val narrator: String = "pip",
    val cast: List<String> = listOf("pip", "max"),
    /** Original audio file name inside the project folder. */
    val audioFile: String? = null,
    val audioName: String? = null,
    val duration: Double = 0.0,
    /** The script text the words were aligned to; when the script changes, sync is needed again. */
    val syncedScript: String? = null,
    /** How the caption timing was found, shown to the user. */
    val syncMethod: String? = null,
    val words: List<Word> = emptyList(),
    val mouthCues: List<MouthCue> = emptyList(),
    val scenes: List<Scene> = emptyList(),
    val captions: CaptionStyle = CaptionStyle(),
    val thumbnail: ThumbnailSettings = ThumbnailSettings(),
    val publish: PublishSettings = PublishSettings(),
    val renders: List<RenderInfo> = emptyList(),
    /** Characters made for this video (from the script or the AI director), on top of the saved ones. */
    val extraCharacters: List<Character> = emptyList(),
    /** Directions for the whole video, for the AI director. */
    val directorPrompt: String = "",
    /** Add the channel's end card (logo + tagline) for a few seconds after the narration. */
    val endCard: Boolean = true,
    /** Animated (Pip) or a Faceless Studio edit. */
    val kind: app.dipash.pipstudio.edit.ProjectKind = app.dipash.pipstudio.edit.ProjectKind.animated,
    val edit: app.dipash.pipstudio.edit.EditTimeline = app.dipash.pipstudio.edit.EditTimeline(),
    /** Versions saved with "Save version", newest first. */
    val versions: List<app.dipash.pipstudio.edit.Snapshot> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val isSynced: Boolean get() = words.isNotEmpty() && syncedScript == script
}

/** The channel's branding, used by the end card. */
@Serializable
data class Brand(
    val name: String = "Sci-Loops",
    val tagline: String = "everyday psychology, drawn simply",
)

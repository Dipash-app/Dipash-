@file:Suppress("EnumEntryName")

package app.dipash.pipstudio.edit

import kotlinx.serialization.Serializable

/*
 * Faceless Studio's data model. Everything on the timeline is anchored to the narration's words, so when the
 * voice-over changes (a sentence re-recorded, silences shortened) the scenes, captions and music follow on their own.
 * Nothing is ever flattened: every automatic choice stays an editable value here.
 */

enum class ProjectKind { animated, edit }

enum class AssetKind { image, video, audio }

enum class Licence(val label: String, val commercialOk: Boolean, val attribution: Boolean, val modifyOk: Boolean) {
    pexels("Pexels licence (free, no attribution required)", true, false, true),
    pixabay("Pixabay content licence (free, no attribution required)", true, false, true),
    unsplash("Unsplash licence (free; credit the photographer)", true, true, true),
    cc0("CC0 / public domain", true, false, true),
    ccBy("CC BY (credit required)", true, true, true),
    ccBySa("CC BY-SA (credit required, share-alike)", true, true, true),
    ccByNc("CC BY-NC (no commercial use)", false, true, true),
    ccByNd("CC BY-ND (no changes allowed)", true, true, false),
    own("Your own file", true, false, true),
    unknown("Unknown: check before using", false, true, false),
    ;
    /** Fine for a monetised YouTube video when credited as required. */
    val safe get() = commercialOk && modifyOk
}

/** Where a piece of media came from, kept with it for credits and the licence check. */
@Serializable
data class Asset(
    val id: String,
    val kind: AssetKind,
    val provider: String,              // Pexels, Pixabay, Unsplash, Wikimedia Commons, Phone, Link
    val title: String = "",
    /** File inside the project folder (assets/…), once downloaded. */
    val file: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val duration: Double = 0.0,
    val pageUrl: String = "",
    val creator: String = "",
    val creatorUrl: String = "",
    val licence: Licence = Licence.unknown,
    val licenceNote: String = "",
    val downloadedAt: Long = 0,
    val query: String = "",
) {
    val credit: String get() = buildString {
        append(title.ifBlank { kind.name.replaceFirstChar { it.uppercase() } })
        if (creator.isNotBlank()) append(" by $creator")
        append(" ($provider")
        if (licence != Licence.pexels && licence != Licence.pixabay && licence != Licence.own) append(", ${licence.name.uppercase()}")
        append(")")
        if (pageUrl.isNotBlank()) append(" $pageUrl")
    }
}

/** A search result not yet downloaded. */
@Serializable
data class Candidate(
    val provider: String,
    val providerId: String,
    val kind: AssetKind,
    val thumbUrl: String,
    /** The file to download for the video (an HD rendition for clips, about 1920 px for photos). */
    val mediaUrl: String,
    val width: Int,
    val height: Int,
    val duration: Double = 0.0,
    val tags: String = "",
    val title: String = "",
    val pageUrl: String = "",
    val creator: String = "",
    val creatorUrl: String = "",
    val licence: Licence = Licence.unknown,
    val licenceNote: String = "",
    /** Unsplash asks apps to ping this when a photo is used. */
    val trackUrl: String = "",
    val score: Float = 0f,
    val query: String = "",
)

enum class Motion(val label: String) {
    auto("Auto (from the mood)"), none("Still"), pushIn("Slow push in"), pullOut("Slow pull out"),
    panLeft("Pan left"), panRight("Pan right"), tiltUp("Tilt up"), tiltDown("Tilt down"), punch("Zoom punch"),
}

enum class Transition(val label: String) { cut("Cut"), fade("Cross-fade"), dip("Dip to black"), slide("Slide"), zoom("Zoom"), flash("Flash") }

enum class Look(val label: String) {
    none("Natural"), archive("Archive (sepia + grain)"), blackWhite("Black and white"), warm("Warm"), cool("Cool"),
    muted("Muted"), paper("Paper sketch"), cinematic("Cinematic (contrast + vignette)"),
}

/** One shot on the main track. Its time comes from the narration words it covers. */
@Serializable
data class Shot(
    val id: String,
    /** Index of the first narration word this shot starts on. */
    val firstWord: Int,
    val assetId: String? = null,
    /** For video: where in the clip to start (seconds). */
    val clipIn: Double = 0.0,
    val speed: Float = 1f,
    val motion: Motion = Motion.auto,
    val transition: Transition = Transition.fade,
    val look: Look = Look.none,
    /** Zoom/crop: 1 = fill the frame; centre offsets in -1..1. */
    val zoom: Float = 1f,
    val cx: Float = 0f,
    val cy: Float = 0f,
    val clipVolume: Float = 0f,
    /** Search options kept so alternatives open instantly. */
    val candidates: List<Candidate> = emptyList(),
    val query: String = "",
    val needsReview: Boolean = true,
    /** An animated Pip scene instead of media (the scene id in the project). */
    val pipScene: String? = null,
)

enum class OverlayKind { text, title, picture, arrow, circle }
enum class OverlayPos(val label: String) { lowerThird("Lower third"), centre("Centre"), top("Top"), topLeft("Top left"), topRight("Top right"), bottomRight("Bottom right") }

/** Something on top of the main track (text, a title card, picture-in-picture, an arrow), anchored to words. */
@Serializable
data class Overlay(
    val id: String,
    val kind: OverlayKind,
    val firstWord: Int,
    val lastWord: Int,
    val text: String = "",
    val assetId: String? = null,
    val pos: OverlayPos = OverlayPos.lowerThird,
    val color: String = "#FFFFFF",
)

/** A music bed or a sound effect. Music starts at a word and runs to the end (or to [lastWord]); it ducks under the voice. */
@Serializable
data class AudioItem(
    val id: String,
    val assetId: String,
    val firstWord: Int = 0,
    val lastWord: Int? = null,
    val volume: Float = 0.25f,
    val duck: Boolean = true,
    val sfx: Boolean = false,
)

/** A piece of recorded narration: [inSec, outSec) of a take file. The narration is these pieces in order. */
@Serializable
data class VoiceSegment(val file: String, val inSec: Double, val outSec: Double, val paragraph: Int = 0) {
    val length get() = outSec - inSec
}

@Serializable
data class VoiceSettings(
    /** Pauses longer than this are shortened to it (0 = keep every pause). */
    val maxPause: Double = 0.6,
    val reduceNoise: Boolean = true,
    val normalise: Boolean = true,
)

@Serializable
data class Snapshot(val name: String, val at: Long, val timeline: EditTimeline)

@Serializable
data class EditTimeline(
    val assets: List<Asset> = emptyList(),
    val shots: List<Shot> = emptyList(),
    val overlays: List<Overlay> = emptyList(),
    val audio: List<AudioItem> = emptyList(),
    val voice: List<VoiceSegment> = emptyList(),
    val voiceSettings: VoiceSettings = VoiceSettings(),
    /** Use the on-phone AI (if set up) to suggest search words. */
    val aiSearchWords: Boolean = false,
    val captionPersonality: String = "documentary",
) {
    fun asset(id: String?) = id?.let { a -> assets.firstOrNull { it.id == a } }
}

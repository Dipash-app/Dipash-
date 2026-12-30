package com.dipash.app.core.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dipash.app.core.design.Accent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.sync.withLock

/** Obsidian (dark, default), Midnight (navy), Lumière (warm light), or follow the system (Obsidian/Lumière). */
/** Cinema Journal's colours: three of its own, or the app's theme and accent ("Your theme"). */
enum class JournalPalette(val label: String, val line: String) {
    Ink("Ink", "Charcoal, paper and brass"),
    Paper("Paper", "Warm sepia, light"),
    Noir("Noir", "Ink black and ivory"),
    Yours("Your theme", "Your theme and accent");

    companion object { fun from(name: String?) = entries.firstOrNull { it.name == name } ?: Ink }
}

enum class ThemeMode(val label: String, val line: String) {
    Obsidian("Obsidian", "Charcoal & champagne"),
    Midnight("Midnight", "Navy & steel"),
    Lumiere("Lumière", "Ivory & espresso"),
    System("Auto", "Follows your phone");

    companion object {
        /** Older versions stored Dark/Light. */
        fun parse(name: String?): ThemeMode = when (name) {
            "Light" -> Lumiere
            "Dark", null -> Obsidian
            else -> entries.firstOrNull { it.name == name } ?: Obsidian
        }
    }
}

enum class SubtitleSize(val label: String, val longLabel: String, val scale: Float) {
    Small("S", "Small", 0.8f), Medium("M", "Medium", 1f), Large("L", "Large", 1.3f), Huge("XL", "Extra large", 1.6f)
}
enum class SubtitleColor(val label: String, val argb: Int) {
    White("White", 0xFFFFFFFF.toInt()), Yellow("Yellow", 0xFFFFE14D.toInt()), Cream("Cream", 0xFFF3E6C8.toInt()), Cyan("Cyan", 0xFF8FE3F0.toInt()),
}
enum class SubtitleEdge(val label: String) { Shadow("Shadow"), Outline("Outline"), Box("Box"), Raised("Raised"), None("None") }
enum class SubtitleFont(val label: String) { Sans("Sans"), Rounded("Rounded"), Serif("Serif"), Condensed("Narrow") }
/** Colour of the box behind the text (Box edge); its darkness is [SubtitleStyle.boxOpacity]. */
enum class SubtitleBox(val label: String, val rgb: Int) {
    Black("Black", 0x000000), Charcoal("Charcoal", 0x2A2C33), Navy("Navy", 0x0E1A33), Plum("Plum", 0x2E1630),
}
/** Space between the lines of one subtitle. */
enum class SubtitleSpacing(val label: String, val extra: Float) { Normal("Normal", 0f), Relaxed("Relaxed", 0.18f), Wide("Wide", 0.36f) }

data class SubtitleStyle(
    val size: SubtitleSize = SubtitleSize.Medium,
    val color: SubtitleColor = SubtitleColor.White,
    val edge: SubtitleEdge = SubtitleEdge.Shadow,
    val font: SubtitleFont = SubtitleFont.Sans,
    /** Darkness of the box behind the text, 0–100 %, when the edge is Box. */
    val boxOpacity: Int = 60,
    /** Height above the bottom edge, 0–30 % of the picture. */
    val position: Int = 8,
    /** Bold text (the default) or regular weight. */
    val bold: Boolean = true,
    val box: SubtitleBox = SubtitleBox.Black,
    val spacing: SubtitleSpacing = SubtitleSpacing.Normal,
) {
    companion object { const val MAX_POSITION = 30 }
}

/** Sound settings (Settings → Sound, and Sound in the player's Cinema Tools). */
enum class EqPreset(val label: String, val line: String) {
    Flat("Flat", "As mixed"), Movie("Movie", "Fuller sound, clearer voices"), Music("Music", "Warm lows, bright highs"), Voice("Voice", "Speech forward"),
}

data class AudioPrefs(
    val eq: EqPreset = EqPreset.Flat,
    /** Extra bass, 0–100. */
    val bass: Int = 0,
    /** Loudness boost, 0–100 (up to +10 dB), limited so it doesn't distort. */
    val boost: Int = 0,
    /** Evens out loud and quiet parts. */
    val night: Boolean = false,
    /** Lifts voices over music and effects. */
    val dialogue: Boolean = false,
    /** Mixes 5.1 and 7.1 down to stereo with the dialogue channel kept clear. */
    val downmix: Boolean = true,
    val skipSilence: Boolean = false,
    /** Keep each series' audio and subtitle choice. */
    val rememberTracks: Boolean = true,
)

/** The audio language and subtitle choice kept for one series or film. [text] is a language, or null for off. */
data class TrackChoice(val audio: String?, val text: String?, val textOn: Boolean) {
    fun encode() = "${audio.orEmpty()}|${if (textOn) text ?: "*" else "-"}"
    companion object {
        fun decode(s: String?): TrackChoice? {
            val parts = s?.split('|')?.takeIf { it.size == 2 } ?: return null
            return TrackChoice(parts[0].ifEmpty { null }, parts[1].takeIf { it != "-" && it != "*" }, parts[1] != "-")
        }
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.Obsidian,
    val accent: Accent = Accent.Signature,
    /** Mode (Light, Dark, Black, Auto) and the palette kept for each of dark and light. [themeMode] is its nearest older name. */
    val look: com.dipash.app.core.design.Look = com.dipash.app.core.design.Look(),
    val subtitles: SubtitleStyle = SubtitleStyle(),
    /** Which debrid service to use for torrents when more than one is connected ("rd" / "tb"). */
    val preferredDebrid: String? = null,
    /** Country for "where to watch" lists; null means the phone's own country. */
    val watchRegion: String? = null,
    /** Audio languages in order of preference (ISO 639-1): the original, then a dub. */
    val audioLanguages: List<String> = listOf("en", "hi"),
    /** Turn on subtitles in the preferred languages when a video has them. */
    val autoSubtitles: Boolean = false,
    /** Safe Story Mode: hide names, descriptions and pictures of episodes past where you are. */
    val safeStory: Boolean = false,
    /** Settings → Diagnostics: the frame meter readout (how smoothly this device draws Dipash). */
    val frameMeter: Boolean = false,
    /** Settings → Appearance: the Cinema Journal design (phones and tablets; this device only). */
    val journal: Boolean = false,
    /** The Journal's colours while it is on. */
    val journalPalette: JournalPalette = JournalPalette.Ink,
    /** Settings → Appearance: the silent trailer on phone title pages (this device only, like the Journal). */
    val silentTrailer: com.dipash.app.feature.trailer.SilentTrailerMode = com.dipash.app.feature.trailer.SilentTrailerMode.DEFAULT,
    /** Settings → Appearance: the opt-in zoomed trailer (off by default; departs from YouTube's player rules). This device only. */
    val zoomedTrailer: Boolean = false,
    val player: PlayerPrefs = PlayerPrefs(),
    val audio: AudioPrefs = AudioPrefs(),
    /** One-tap Play's order as step codes ("TB:1080p,RD:720p"); empty means the default order (see StreamPicker). */
    val oneTapOrder: String = "",
    /** One-tap Play may pick REMUX files. */
    val oneTapRemux: Boolean = false,
    /** One-tap Play may pick 4K files. */
    val oneTap4K: Boolean = false,
    /** One-tap Play may pick WEB releases on Real-Debrid (which often refuses them). */
    val oneTapWebOnRd: Boolean = false,
    /** Stream filters (Settings → Streaming): on this device only, never in backups, sync or setup transfers. */
    val streamFilter: com.dipash.app.feature.streams.StreamFilter = com.dipash.app.feature.streams.StreamFilter(),
    /** Organise Home rows: order, names and hidden rows (one layout for this device; travels in backups and setup). */
    val homeLayout: com.dipash.app.core.data.home.HomeLayout = com.dipash.app.core.data.home.HomeLayout(),
)

/** Player behaviour the user can change (Settings → Player). */
data class PlayerPrefs(
    /** Double-tap and button seek, in seconds: 5, 10, 15 or 30. */
    val seekStepSec: Int = 10,
    val swipeSeek: Boolean = true,
    val holdBoost: Boolean = true,
    val pinchZoom: Boolean = true,
    val twoFingerPause: Boolean = true,
    val threeFingerSubtitles: Boolean = true,
    val brightnessVolume: Boolean = true,
    /** Keep each show's (or film's) speed; off means every video starts at 1×. */
    val rememberSpeed: Boolean = true,
    /** Prefer software decoders (slower, but plays some files hardware decoders reject). */
    val softwareDecoder: Boolean = false,
    /** Fit, Fill, Zoom, Stretch, 16:9, 4:3, Original size or Custom. */
    val pictureMode: String = "Fit",
    /** Simple, Cinema or Power: how many buttons the player shows. */
    val controls: String = "Cinema",
    /** Count down and open the next episode at the end of one. Off unless the user turns it on. */
    val autoNext: Boolean = false,
    /** Immersive Cinema Mode: no title bar, quicker-hiding controls, no info notes. */
    val immersive: Boolean = false,
    /** Go to picture-in-picture when leaving the player while a video plays. */
    val pipOnLeave: Boolean = true,
    /** The small live stats box in the corner (Expert). */
    val statsOverlay: Boolean = false,
    /** Picture colour, see ColorAdjust; off by default. */
    val color: String = "",
    /** Carry on playing when headphones that paused the video reconnect (within 10 minutes, player still open). */
    val resumeOnHeadphones: Boolean = true,
    /** Offer to play on a USB-C / HDMI screen when one is connected. */
    val secondScreen: Boolean = true,
    /** Up to three speeds of the user's own, see SpeedPresets ("1.25,1.5"). */
    val speedPresets: String = "",
    /** SwipeDownAction name; Off by default. */
    val swipeDown: String = "Off",
    /** BufferSize name: Normal or Large. */
    val buffer: String = "Normal",
    /** Invisible Assistant: learns audio language, speed and intro skipping on this phone. */
    val assistant: Boolean = true,
    /** Line up added subtitles with the dialogue by themselves (SubtitleAutoSync). */
    val autoSyncSubtitles: Boolean = true,
    /** The current time in the player's top bar. */
    val showClock: Boolean = false,
    /** What the time right of the timeline shows: TimeLabel name (Remaining, Total or EndsAt). */
    val timeLabel: String = "Remaining",
    /** Batch G, Who's who on screen: WhoCardsMode key, "slide" (default), "ring" or "off". Shared as "whoCards". */
    val whoCards: String = "slide",
) {
    companion object { val SEEK_STEPS = listOf(5, 10, 15, 30) }
}

private val Context.dataStore by preferencesDataStore("settings")

class SettingsRepository(
    private val context: Context,
    /** New installs start with Cinema Journal on (see [FirstStart]); null (tests): nothing is decided. */
    private val firstStart: FirstStart? = null,
    private val store: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> = context.dataStore,
) {
    private val themeKey = stringPreferencesKey("theme")
    private val accentKey = stringPreferencesKey("accent")
    private val lookModeKey = stringPreferencesKey("look_mode")
    private val paletteDarkKey = stringPreferencesKey("palette_dark")
    private val paletteLightKey = stringPreferencesKey("palette_light")
    private val subSizeKey = stringPreferencesKey("sub_size")
    private val subColorKey = stringPreferencesKey("sub_color")
    private val subEdgeKey = stringPreferencesKey("sub_edge")
    private val subFontKey = stringPreferencesKey("sub_font")
    private val subBoxKey = androidx.datastore.preferences.core.intPreferencesKey("sub_box_opacity")
    private val subPosKey = androidx.datastore.preferences.core.intPreferencesKey("sub_position")
    private val subBoldKey = androidx.datastore.preferences.core.booleanPreferencesKey("sub_bold")
    private val subBoxColorKey = stringPreferencesKey("sub_box_color")
    private val subSpacingKey = stringPreferencesKey("sub_spacing")
    private val eqKey = stringPreferencesKey("audio_eq")
    private val bassKey = androidx.datastore.preferences.core.intPreferencesKey("audio_bass")
    private val boostKey = androidx.datastore.preferences.core.intPreferencesKey("audio_boost")
    private val nightKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_night")
    private val dialogueKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_dialogue")
    private val downmixKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_downmix")
    private val skipSilenceKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_skip_silence")
    private val rememberTracksKey = androidx.datastore.preferences.core.booleanPreferencesKey("audio_remember_tracks")
    private fun tracksKey(show: String) = stringPreferencesKey("tracks_" + show.trim().lowercase().hashCode())
    private fun fileDelayKey(file: String) = androidx.datastore.preferences.core.longPreferencesKey("sub_delay_file_" + file.hashCode())
    private val debridKey = stringPreferencesKey("debrid_pref")
    private val regionKey = stringPreferencesKey("watch_region")
    private val langKey = stringPreferencesKey("audio_languages")
    private val autoSubKey = androidx.datastore.preferences.core.booleanPreferencesKey("auto_subtitles")
    private val safeStoryKey = androidx.datastore.preferences.core.booleanPreferencesKey("safe_story")
    private val frameMeterKey = androidx.datastore.preferences.core.booleanPreferencesKey("frame_meter")
    private val journalKey = androidx.datastore.preferences.core.booleanPreferencesKey("journal_design")
    private val journalPaletteKey = androidx.datastore.preferences.core.stringPreferencesKey("journal_palette")
    private val silentTrailerKey = stringPreferencesKey("silent_trailer")
    private val zoomedTrailerKey = androidx.datastore.preferences.core.booleanPreferencesKey("zoomed_trailer")
    private val oneTapOrderKey = stringPreferencesKey("one_tap_order")
    private val oneTapRemuxKey = androidx.datastore.preferences.core.booleanPreferencesKey("one_tap_remux")
    private val oneTap4KKey = androidx.datastore.preferences.core.booleanPreferencesKey("one_tap_4k")
    private val oneTapWebOnRdKey = androidx.datastore.preferences.core.booleanPreferencesKey("one_tap_web_on_rd")
    private val filterHideKey = stringPreferencesKey("stream_filter_hide")
    private val filterPreferKey = stringPreferencesKey("stream_filter_prefer")
    private val filterMaxGbKey = androidx.datastore.preferences.core.doublePreferencesKey("stream_filter_max_gb")
    private val homeLayoutKey = stringPreferencesKey("home_layout")
    private fun bool(name: String) = androidx.datastore.preferences.core.booleanPreferencesKey(name)
    private val seekStepKey = androidx.datastore.preferences.core.intPreferencesKey("player_seek_step")
    private val swipeSeekKey = bool("player_swipe_seek")
    private val holdBoostKey = bool("player_hold_boost")
    private val pinchKey = bool("player_pinch")
    private val twoFingerKey = bool("player_two_finger")
    private val threeFingerKey = bool("player_three_finger")
    private val brightVolKey = bool("player_bright_vol")
    private val rememberSpeedKey = bool("player_remember_speed")
    private val softwareKey = bool("player_software")
    private val pictureKey = stringPreferencesKey("player_picture")
    private val controlsKey = stringPreferencesKey("player_controls")
    private val autoNextKey = bool("player_auto_next")
    private val immersiveKey = bool("player_immersive")
    private val pipLeaveKey = bool("player_pip_leave")
    private val headphoneKey = bool("player_headphone_resume")
    private val secondScreenKey = bool("player_second_screen")
    private val statsKey = bool("player_stats")
    private val colorKey = stringPreferencesKey("player_color")
    private val speedPresetsKey = stringPreferencesKey("player_speed_presets")
    private val swipeDownKey = stringPreferencesKey("player_swipe_down")
    private val bufferKey = stringPreferencesKey("player_buffer")
    private val assistantKey = bool("player_assistant")
    private val autoSyncKey = bool("player_auto_sync_subs")
    private val clockKey = bool("player_clock")
    private val timeLabelKey = stringPreferencesKey("player_time_label")
    private val whoCardsKey = stringPreferencesKey("player_who_cards")
    private fun bookmarksKey(file: String) = stringPreferencesKey("bookmarks_" + file.hashCode())
    private fun speedKey(show: String) = androidx.datastore.preferences.core.floatPreferencesKey("speed_" + show.trim().lowercase().hashCode())
    private fun delayKey(show: String) = androidx.datastore.preferences.core.longPreferencesKey("sub_delay_" + show.trim().lowercase().hashCode())

    /** Written once the new-install question is answered (see [FirstStart]); never in backups. */
    private val firstStartKey = bool("first_start_decided")
    @Volatile private var firstStartDone = firstStart == null
    private val firstStartLock = kotlinx.coroutines.sync.Mutex()

    /**
     * The first settings read of the process answers whether this is a new install, before the first value goes to
     * the screen, so a new phone's first frame is already the Journal. Off the main thread (DataStore's own, and IO
     * for the file checks); after the first time it costs one flag check.
     */
    private suspend fun decideFirstStart() {
        val fs = firstStart ?: return
        if (firstStartDone) return
        firstStartLock.withLock {
            if (firstStartDone) return
            // A failure here (a disk error) leaves things as they were: the settings still answer, nothing is decided.
            try {
                val p = store.data.first()
                if (p[firstStartKey] == null) {
                    val journal = if (p.asMap().isEmpty()) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { fs.journalIfNewInstall() } else null
                    store.edit { e ->
                        if (e[firstStartKey] == null) {
                            if (journal != null && e[journalKey] == null) e[journalKey] = journal
                            e[firstStartKey] = true
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
            firstStartDone = true
        }
    }

    val settings: Flow<AppSettings> = kotlinx.coroutines.flow.flow { decideFirstStart(); emitAll(store.data) }.map { p ->
        AppSettings(
            themeMode = ThemeMode.parse(p[themeKey]),
            accent = Accent.parse(p[accentKey]),
            look = lookOf(p),
            subtitles = SubtitleStyle(
                size = SubtitleSize.entries.firstOrNull { it.name == p[subSizeKey] } ?: SubtitleSize.Medium,
                color = SubtitleColor.entries.firstOrNull { it.name == p[subColorKey] } ?: SubtitleColor.White,
                edge = SubtitleEdge.entries.firstOrNull { it.name == p[subEdgeKey] } ?: SubtitleEdge.Shadow,
                font = SubtitleFont.entries.firstOrNull { it.name == p[subFontKey] } ?: SubtitleFont.Sans,
                boxOpacity = (p[subBoxKey] ?: 60).coerceIn(0, 100),
                position = (p[subPosKey] ?: 8).coerceIn(0, SubtitleStyle.MAX_POSITION),
                bold = p[subBoldKey] ?: true,
                box = SubtitleBox.entries.firstOrNull { it.name == p[subBoxColorKey] } ?: SubtitleBox.Black,
                spacing = SubtitleSpacing.entries.firstOrNull { it.name == p[subSpacingKey] } ?: SubtitleSpacing.Normal,
            ),
            audio = AudioPrefs(
                eq = EqPreset.entries.firstOrNull { it.name == p[eqKey] } ?: EqPreset.Flat,
                bass = (p[bassKey] ?: 0).coerceIn(0, 100),
                boost = (p[boostKey] ?: 0).coerceIn(0, 100),
                night = p[nightKey] ?: false,
                dialogue = p[dialogueKey] ?: false,
                downmix = p[downmixKey] ?: true,
                skipSilence = p[skipSilenceKey] ?: false,
                rememberTracks = p[rememberTracksKey] ?: true,
            ),
            preferredDebrid = p[debridKey],
            watchRegion = p[regionKey],
            audioLanguages = p[langKey]?.split(',')?.filter { it.isNotBlank() }?.ifEmpty { null } ?: listOf("en", "hi"),
            autoSubtitles = p[autoSubKey] ?: false,
            safeStory = p[safeStoryKey] ?: false,
            frameMeter = p[frameMeterKey] ?: false,
            journal = p[journalKey] ?: false,
            journalPalette = JournalPalette.from(p[journalPaletteKey]),
            silentTrailer = com.dipash.app.feature.trailer.SilentTrailerMode.parse(p[silentTrailerKey]),
            zoomedTrailer = p[zoomedTrailerKey] ?: false,
            oneTapOrder = p[oneTapOrderKey] ?: "",
            oneTapRemux = p[oneTapRemuxKey] ?: false,
            oneTap4K = p[oneTap4KKey] ?: false,
            oneTapWebOnRd = p[oneTapWebOnRdKey] ?: false,
            streamFilter = com.dipash.app.feature.streams.StreamFilter(
                com.dipash.app.feature.streams.StreamFilter.parseWords(p[filterHideKey].orEmpty()),
                com.dipash.app.feature.streams.StreamFilter.parseWords(p[filterPreferKey].orEmpty()),
                p[filterMaxGbKey]?.takeIf { it > 0 },
            ),
            homeLayout = com.dipash.app.core.data.home.HomeLayout.decode(p[homeLayoutKey]),
            player = PlayerPrefs(
                seekStepSec = p[seekStepKey]?.takeIf { it in PlayerPrefs.SEEK_STEPS } ?: 10,
                swipeSeek = p[swipeSeekKey] ?: true,
                holdBoost = p[holdBoostKey] ?: true,
                pinchZoom = p[pinchKey] ?: true,
                twoFingerPause = p[twoFingerKey] ?: true,
                threeFingerSubtitles = p[threeFingerKey] ?: true,
                brightnessVolume = p[brightVolKey] ?: true,
                rememberSpeed = p[rememberSpeedKey] ?: true,
                softwareDecoder = p[softwareKey] ?: false,
                pictureMode = p[pictureKey] ?: "Fit",
                controls = p[controlsKey] ?: "Cinema",
                autoNext = p[autoNextKey] ?: false,
                immersive = p[immersiveKey] ?: false,
                pipOnLeave = p[pipLeaveKey] ?: true,
                resumeOnHeadphones = p[headphoneKey] ?: true,
                secondScreen = p[secondScreenKey] ?: true,
                statsOverlay = p[statsKey] ?: false,
                color = p[colorKey] ?: "",
                speedPresets = p[speedPresetsKey] ?: "",
                swipeDown = p[swipeDownKey] ?: "Off",
                buffer = p[bufferKey] ?: "Normal",
                assistant = p[assistantKey] ?: true,
                autoSyncSubtitles = p[autoSyncKey] ?: true,
                showClock = p[clockKey] ?: false,
                timeLabel = p[timeLabelKey] ?: "Remaining",
                whoCards = com.dipash.app.core.player.WhoCardsMode.parse(p[whoCardsKey]).key,
            ),
        )
    }

    suspend fun setPlayer(pp: PlayerPrefs) {
        store.edit {
            it[seekStepKey] = pp.seekStepSec; it[swipeSeekKey] = pp.swipeSeek; it[holdBoostKey] = pp.holdBoost; it[pinchKey] = pp.pinchZoom
            it[twoFingerKey] = pp.twoFingerPause; it[threeFingerKey] = pp.threeFingerSubtitles; it[brightVolKey] = pp.brightnessVolume
            it[rememberSpeedKey] = pp.rememberSpeed; it[softwareKey] = pp.softwareDecoder; it[pictureKey] = pp.pictureMode
            it[controlsKey] = pp.controls; it[autoNextKey] = pp.autoNext
            it[immersiveKey] = pp.immersive; it[pipLeaveKey] = pp.pipOnLeave; it[headphoneKey] = pp.resumeOnHeadphones; it[secondScreenKey] = pp.secondScreen; it[statsKey] = pp.statsOverlay; it[colorKey] = pp.color
            it[speedPresetsKey] = pp.speedPresets; it[swipeDownKey] = pp.swipeDown; it[bufferKey] = pp.buffer; it[assistantKey] = pp.assistant
            it[autoSyncKey] = pp.autoSyncSubtitles; it[clockKey] = pp.showClock; it[timeLabelKey] = pp.timeLabel
            it[whoCardsKey] = com.dipash.app.core.player.WhoCardsMode.parse(pp.whoCards).key
        }
    }

    /** Bookmarks the user set in one video (Time Machine), as positions in ms. */
    suspend fun bookmarks(file: String): List<Long> =
        com.dipash.app.core.player.Bookmarks.decode(store.data.first()[bookmarksKey(file)])

    suspend fun setBookmarks(file: String, list: List<Long>) {
        store.edit {
            if (list.isEmpty()) it.remove(bookmarksKey(file)) else it[bookmarksKey(file)] = com.dipash.app.core.player.Bookmarks.encode(list)
        }
    }
    /** The age rating last seen for a title (by IMDb id), so resuming from Watch can show it too. "UA 16+|Violence|Language". */
    suspend fun ageRating(imdbId: String): String? = store.data.first()[androidx.datastore.preferences.core.stringPreferencesKey("age_$imdbId")]
    suspend fun setAgeRating(imdbId: String, encoded: String) {
        store.edit { it[androidx.datastore.preferences.core.stringPreferencesKey("age_$imdbId")] = encoded }
    }
    suspend fun setPictureMode(mode: String) { store.edit { it[pictureKey] = mode } }
    suspend fun setSoftwareDecoder(on: Boolean) { store.edit { it[softwareKey] = on } }

    /** Playback speed remembered per show (or film); 1× when none. */
    suspend fun speed(show: String): Float = store.data.first()[speedKey(show)] ?: 1f
    /** This show's own speed, or null when it has none (1× is stored as none). */
    suspend fun storedSpeed(show: String): Float? = store.data.first()[speedKey(show)]
    suspend fun setSpeed(show: String, speed: Float) {
        store.edit { if (speed == 1f) it.remove(speedKey(show)) else it[speedKey(show)] = speed }
    }

    suspend fun setAutoSubtitles(on: Boolean) { store.edit { it[autoSubKey] = on } }
    suspend fun setSafeStory(on: Boolean) { store.edit { it[safeStoryKey] = on } }
    suspend fun setFrameMeter(on: Boolean) { store.edit { it[frameMeterKey] = on } }
    suspend fun setJournal(on: Boolean) { store.edit { it[journalKey] = on } }
    suspend fun setJournalPalette(p: JournalPalette) { store.edit { it[journalPaletteKey] = p.name } }
    suspend fun setSilentTrailer(m: com.dipash.app.feature.trailer.SilentTrailerMode) { store.edit { it[silentTrailerKey] = m.name } }
    suspend fun setZoomedTrailer(on: Boolean) { store.edit { it[zoomedTrailerKey] = on } }
    /** Step codes in order; an empty list goes back to the default order. */
    suspend fun setOneTapOrder(codes: List<String>) {
        store.edit { if (codes.isEmpty()) it.remove(oneTapOrderKey) else it[oneTapOrderKey] = codes.distinct().joinToString(",") }
    }
    suspend fun setOneTapRemux(on: Boolean) { store.edit { it[oneTapRemuxKey] = on } }
    suspend fun setOneTap4K(on: Boolean) { store.edit { it[oneTap4KKey] = on } }
    /** The default layout is stored as nothing, so Reset leaves no trace. */
    suspend fun setHomeLayout(l: com.dipash.app.core.data.home.HomeLayout) {
        store.edit { if (l.isDefault) it.remove(homeLayoutKey) else it[homeLayoutKey] = l.encode() }
    }
    suspend fun setOneTapWebOnRd(on: Boolean) { store.edit { it[oneTapWebOnRdKey] = on } }
    suspend fun setStreamFilter(f: com.dipash.app.feature.streams.StreamFilter) {
        store.edit { p ->
            if (f.hide.isEmpty()) p.remove(filterHideKey) else p[filterHideKey] = f.hide.joinToString(", ")
            if (f.prefer.isEmpty()) p.remove(filterPreferKey) else p[filterPreferKey] = f.prefer.joinToString(", ")
            val max = f.maxGb
            if (max == null) p.remove(filterMaxGbKey) else p[filterMaxGbKey] = max
        }
    }

    /** Subtitle delay remembered per show (or film), in milliseconds. */
    suspend fun subtitleDelay(show: String): Long = store.data.first()[delayKey(show)] ?: 0L
    suspend fun setSubtitleDelay(show: String, ms: Long) {
        store.edit { if (ms == 0L) it.remove(delayKey(show)) else it[delayKey(show)] = ms }
    }

    private fun lookOf(p: androidx.datastore.preferences.core.Preferences) =
        com.dipash.app.core.design.Look.read(p[lookModeKey], p[paletteDarkKey], p[paletteLightKey], ThemeMode.parse(p[themeKey]))

    /** The older single choice (backups from older versions, the iPhone app): becomes the look, keeping the other side's palette. */
    suspend fun setThemeMode(mode: ThemeMode, pick: LookPick = LookPick.Keep) {
        store.edit { writeLook(it, com.dipash.app.core.design.Look.fromLegacy(mode, lookOf(it))); pick.apply(it) }
    }

    /** The look, and the accent with it when given (a palette that brings its own accent, the dice, going back). */
    suspend fun setLook(look: com.dipash.app.core.design.Look, accent: Accent? = null, pick: LookPick = LookPick.Keep) {
        store.edit { writeLook(it, look); if (accent != null) it[accentKey] = accent.name; pick.apply(it) }
    }

    /** The user's own pick of a look (Settings, or the theme dice in Settings and on Home): see [LookPick.Chosen]. */
    suspend fun chooseLook(look: com.dipash.app.core.design.Look, accent: Accent?) = setLook(look, accent, LookPick.Chosen)

    /** The theme dice's Undo and long-press: the look, accent and, when saved, the Journal colours from before the roll. */
    suspend fun restoreLook(look: com.dipash.app.core.design.Look, accent: Accent, journal: JournalPalette?) =
        setLook(look, accent, journal?.let { LookPick.Restore(it) } ?: LookPick.Keep)

    /**
     * What a theme choice does to the Journal's colours, in the same write (no frame in between). [Keep] for
     * restores and sync; [Chosen] when the user picks a theme, accent or mode or rolls the dice, so with the Journal
     * on it switches to "Your theme" (a theme picked under Ink used to change nothing visible); [Restore] for the
     * dice's Undo, bringing back the Journal palette from before the roll.
     */
    sealed interface LookPick {
        data object Keep : LookPick
        data object Chosen : LookPick
        data class Restore(val journal: JournalPalette) : LookPick
    }

    private fun LookPick.apply(p: androidx.datastore.preferences.core.MutablePreferences) {
        when (this) {
            LookPick.Keep -> Unit
            LookPick.Chosen -> if (p[journalKey] == true) p[journalPaletteKey] = JournalPalette.Yours.name
            is LookPick.Restore -> p[journalPaletteKey] = journal.name
        }
    }

    private fun writeLook(p: androidx.datastore.preferences.core.MutablePreferences, look: com.dipash.app.core.design.Look) {
        p[lookModeKey] = look.mode.name; p[paletteDarkKey] = look.dark.name; p[paletteLightKey] = look.light.name
        // Older versions read only this: the nearest of their four (unknown palettes there fall back to Obsidian).
        p[themeKey] = look.legacy().name
    }
    suspend fun setAudioLanguages(codes: List<String>) { store.edit { it[langKey] = codes.distinct().joinToString(",") } }
    suspend fun setWatchRegion(code: String) { store.edit { it[regionKey] = code } }
    suspend fun setAccent(accent: Accent, pick: LookPick = LookPick.Keep) { store.edit { it[accentKey] = accent.name; pick.apply(it) } }
    suspend fun setPreferredDebrid(id: String) { store.edit { it[debridKey] = id } }
    suspend fun setSubtitleStyle(s: SubtitleStyle) {
        store.edit {
            it[subSizeKey] = s.size.name; it[subColorKey] = s.color.name; it[subEdgeKey] = s.edge.name
            it[subFontKey] = s.font.name; it[subBoxKey] = s.boxOpacity; it[subPosKey] = s.position
            it[subBoldKey] = s.bold; it[subBoxColorKey] = s.box.name; it[subSpacingKey] = s.spacing.name
        }
    }

    suspend fun setAudio(a: AudioPrefs) {
        store.edit {
            it[eqKey] = a.eq.name; it[bassKey] = a.bass; it[boostKey] = a.boost; it[nightKey] = a.night; it[dialogueKey] = a.dialogue
            it[downmixKey] = a.downmix; it[skipSilenceKey] = a.skipSilence; it[rememberTracksKey] = a.rememberTracks
        }
    }

    /** Audio and subtitle choice kept for a series or film. */
    suspend fun tracks(show: String): TrackChoice? = TrackChoice.decode(store.data.first()[tracksKey(show)])
    suspend fun setTracks(show: String, choice: TrackChoice) { store.edit { it[tracksKey(show)] = choice.encode() } }

    /** A subtitle delay set for one file only; null when none (then the series' delay applies). */
    suspend fun fileSubtitleDelay(file: String): Long? = store.data.first()[fileDelayKey(file)]
    suspend fun setFileSubtitleDelay(file: String, ms: Long?) {
        store.edit { if (ms == null) it.remove(fileDelayKey(file)) else it[fileDelayKey(file)] = ms }
    }
}

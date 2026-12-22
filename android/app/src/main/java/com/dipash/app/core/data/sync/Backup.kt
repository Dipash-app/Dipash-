package com.dipash.app.core.data.sync

import com.dipash.app.core.data.addons.AddonRepository
import com.dipash.app.core.data.library.LibraryEntry
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.design.Accent
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.data.settings.SubtitleColor
import com.dipash.app.core.data.settings.SubtitleEdge
import com.dipash.app.core.data.settings.SubtitleSize
import com.dipash.app.core.data.settings.ThemeMode
import com.dipash.app.core.data.sources.PlaylistRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

/** What a restore changed. */
data class RestoreResult(val library: Int, val history: Int, val addons: Int, val addonsFailed: Int, val playlists: Int, val settings: Boolean, val capsules: Int = 0, val moments: Int = 0) {
    fun summary(): String = buildList {
        add("$library library titles")
        add("$history watch-history entries")
        if (moments > 0) add("$moments saved moment" + if (moments == 1) "" else "s")
        if (capsules > 0) add("$capsules memory capsule" + if (capsules == 1) "" else "s")
        if (addons + addonsFailed > 0) add("$addons add-ons" + if (addonsFailed > 0) " ($addonsFailed couldn't be reached)" else "")
        if (playlists > 0) add("$playlists playlists")
        if (settings) add("your settings")
    }.joinToString(", ", prefix = "Restored ") + "."
}

/**
 * One file with the user's library, watch history and settings, to keep or move to another device.
 * API keys, tokens and logins are never written. Add-on and playlist addresses are left out unless the user
 * asks, because those addresses can contain their own keys (e.g. a configured debrid add-on).
 * Stream addresses (which expire and can carry tokens) are never written either.
 */
class Backup(
    private val library: LibraryRepository,
    private val playback: PlaybackRepository,
    private val settings: SettingsRepository?,
    private val addons: AddonRepository?,
    private val playlists: PlaylistRepository?,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Batch F: memory capsules travel in every kind of file (backup, setup transfer, sync file) as "capsules". */
    private val capsules: com.dipash.app.core.data.capsules.CapsuleRepository? = null,
    /** Saved moments travel in backups and Send my setup (not the sync file), as "moments". */
    private val moments: com.dipash.app.core.data.moments.MomentsRepository? = null,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Library and watch history only (no settings, no addresses): what Continuity sync exchanges. */
    suspend fun exportSync(): String = export(includeAddresses = false, includeSettings = false)

    /**
     * [includeMoments]: saved moments (film, place, note, line, scene words) of titles with an IMDb id; never their
     * stream link, add-on name, or moments of local files and playlists (whose addresses can carry keys).
     * [pictureBudget]: how many bytes of their frame pictures to add (newest moments first); 0 for none.
     */
    suspend fun export(includeAddresses: Boolean, includeSettings: Boolean = true, includeMoments: Boolean = includeSettings, pictureBudget: Long = 0): String {
        val libraryRows = library.all()
        val historyRows = playback.portable()
        val finishRows = playback.finishes().filter { it.key.startsWith("tt") }
        val prefs = if (includeSettings) settings?.settings?.first() else null
        val addonRows = if (includeAddresses) addons?.addons?.first() else null
        val playlistRows = if (includeAddresses) playlists?.playlists?.value else null
        val capsuleRows = capsules?.all()
        val momentRows = if (includeMoments) portableMoments(pictureBudget) else null
        return buildJsonObject {
        put("app", "Dipash"); put("format", FORMAT); put("exportedAt", clock())
        putJsonArray("library") {
            libraryRows.forEach { e ->
                add(buildJsonObject {
                    put("id", e.id); put("type", e.type); put("name", e.name); put("poster", e.poster); put("background", e.background)
                    put("year", e.year); put("rating", e.rating); put("watchlist", e.watchlist); put("favourite", e.favourite); put("updatedAt", e.updatedAt)
                })
            }
        }
        putJsonArray("history") {
            historyRows.forEach { e ->
                add(buildJsonObject {
                    put("key", e.key); put("title", e.title); put("positionMs", e.positionMs); put("durationMs", e.durationMs)
                    put("finished", e.finished); put("updatedAt", e.updatedAt)
                })
            }
        }
        // Your Year in Film: each time a title was played to the end (history keeps only the last).
        if (finishRows.isNotEmpty()) putJsonArray("finishes") {
            finishRows.forEach { f -> add(buildJsonObject { put("key", f.key); put("at", f.at); put("title", f.title); put("minutes", f.minutes) }) }
        }
        capsuleRows?.let { put("capsules", com.dipash.app.core.data.capsules.CapsuleJson.encode(it)) }
        momentRows?.takeIf { it.isNotEmpty() }?.let { rows -> put("moments", JsonArray(rows)) }
        prefs?.let { s ->
            putJsonObject("settings") {
                // "theme" stays the older four (Obsidian, Midnight, Lumiere, System: the nearest one), read by older
                // versions and the iPhone app; the look itself travels in three more keys they ignore. A new accent's
                // name falls back to Signature there.
                put("theme", s.look.legacy().name); put("accent", s.accent.name)
                put("lookMode", s.look.mode.name); put("paletteDark", s.look.dark.name); put("paletteLight", s.look.light.name)
                put("subSize", s.subtitles.size.name); put("subColor", s.subtitles.color.name); put("subEdge", s.subtitles.edge.name)
                put("debrid", s.preferredDebrid); put("region", s.watchRegion); put("languages", s.audioLanguages.joinToString(","))
                put("autoSubtitles", s.autoSubtitles)
                // One-tap order and its rules, named like the iPhone's settings (oneTapOrder is a list of step
                // codes such as "TB:1080p"; empty means the default order).
                putJsonArray("oneTapOrder") { s.oneTapOrder.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(JsonPrimitive(it)) } }
                put("oneTapRemux", s.oneTapRemux); put("oneTap4K", s.oneTap4K); put("oneTapWebOnRd", s.oneTapWebOnRd)
                // Batch G: Who's who on screen, "slide" | "ring" | "off" (same name and values as the iPhone's).
                put("whoCards", com.dipash.app.core.player.WhoCardsMode.parse(s.player.whoCards).key)
            }
        }
        // Organise Home rows: in backups and Send my setup, but outside "settings", which the sync file copies to every
        // device automatically (each device keeps its own order once set up: a phone and a TV are used differently).
        prefs?.homeLayout?.takeIf { !it.isDefault }?.let { put("homeRows", json.parseToJsonElement(it.encode())) }
        if (includeAddresses) {
            addonRows?.let { list ->
                putJsonArray("addons") { list.forEach { a -> add(buildJsonObject { put("url", a.entry.manifestUrl); put("enabled", a.entry.enabled) }) } }
            }
            playlistRows?.let { list ->
                putJsonArray("playlists") { list.forEach { p -> add(buildJsonObject { put("name", p.name); put("url", p.url) }) } }
            }
        }
        }.toString()
    }

    suspend fun restore(text: String): RestoreResult {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        // Backups from Cinemora (Dipash's name before 1.9.0) restore too, so a library comes across the rename.
        if (root == null || root.s("app") !in ACCEPTED_APPS) throw IOException("That file isn't a Dipash backup")
        val format = (root["format"] as? JsonPrimitive)?.longOrNull ?: 0
        if (format > FORMAT) throw IOException("This backup is from a newer Dipash. Update the app first.")

        var lib = 0
        root.arr("library").forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val id = o.s("id") ?: return@forEach
            library.import(
                LibraryEntry(id, o.s("type") ?: "movie", o.s("name") ?: id, o.s("poster"), o.s("background"), o.s("year"),
                    (o["rating"] as? JsonPrimitive)?.doubleOrNull, o.b("watchlist"), o.b("favourite"), o.l("updatedAt"))
            ); lib++
        }
        var hist = 0
        root.arr("history").forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val key = o.s("key")?.takeIf { it.startsWith("tt") } ?: return@forEach
            playback.import(PlaybackEntry(key, "", o.s("title") ?: key, "Backup", o.l("positionMs"), o.l("durationMs"), o.b("finished"), o.l("updatedAt"))); hist++
        }
        // Finishes merge without duplicates (same title, same moment). A file from before they existed: its
        // finished, dated history entries stand in, as the record itself was first made.
        val finishes = (root["finishes"] as? JsonArray)?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val key = o.s("key")?.takeIf { it.startsWith("tt") } ?: return@mapNotNull null
            com.dipash.app.core.data.playback.Finish(key, o.l("at").takeIf { it > 0 } ?: return@mapNotNull null, (o.s("title") ?: key).take(300), o.l("minutes").toInt().coerceIn(0, 100_000))
        } ?: root.arr("history").mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val key = o.s("key")?.takeIf { it.startsWith("tt") } ?: return@mapNotNull null
            // Marked watched by hand: no running time. Those never counted as finishes.
            if (!o.b("finished") || o.l("updatedAt") <= 0 || o.l("durationMs") <= 0) return@mapNotNull null
            com.dipash.app.core.data.playback.Finish(key, o.l("updatedAt"), (o.s("title") ?: key).take(300), (o.l("durationMs") / 60_000).toInt())
        }
        playback.importFinishes(finishes)
        (root["homeRows"] as? JsonArray)?.let { rows -> settings?.setHomeLayout(com.dipash.app.core.data.home.HomeLayout.decode(rows.toString())) }
        var restoredSettings = false
        (root["settings"] as? JsonObject)?.let { s -> settings?.let { repo ->
            if (s.s("lookMode") != null) repo.setLook(com.dipash.app.core.design.Look.read(s.s("lookMode"), s.s("paletteDark"), s.s("paletteLight"), ThemeMode.parse(s.s("theme"))))
            else s.s("theme")?.let { repo.setThemeMode(ThemeMode.parse(it)) }
            s.s("accent")?.let { repo.setAccent(Accent.parse(it)) }
            // Only size, colour and edge travel in a backup: the font, box darkness, height, weight and spacing
            // set on this device are kept, and a value this device doesn't know leaves its own choice alone.
            val current = repo.settings.first().subtitles
            repo.setSubtitleStyle(current.copy(
                size = SubtitleSize.entries.firstOrNull { it.name == s.s("subSize") } ?: current.size,
                color = SubtitleColor.entries.firstOrNull { it.name == s.s("subColor") } ?: current.color,
                edge = SubtitleEdge.entries.firstOrNull { it.name == s.s("subEdge") } ?: current.edge,
            ))
            s.s("debrid")?.let { repo.setPreferredDebrid(it) }
            s.s("region")?.let { repo.setWatchRegion(it) }
            s.s("languages")?.split(',')?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let { repo.setAudioLanguages(it) }
            (s["autoSubtitles"] as? JsonPrimitive)?.booleanOrNull?.let { repo.setAutoSubtitles(it) }
            // One-tap order: a list of step codes (or a comma-separated string); unknown codes are dropped, and a
            // backup without these fields (older files) leaves this device's choices alone.
            when (val order = s["oneTapOrder"]) {
                is JsonArray -> order.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                is JsonPrimitive -> order.contentOrNull?.split(',')
                else -> null
            }?.let { codes -> repo.setOneTapOrder(codes.mapNotNull { com.dipash.app.feature.streams.StreamPicker.Step.parse(it)?.code }) }
            (s["oneTapRemux"] as? JsonPrimitive)?.booleanOrNull?.let { repo.setOneTapRemux(it) }
            (s["oneTap4K"] as? JsonPrimitive)?.booleanOrNull?.let { repo.setOneTap4K(it) }
            (s["oneTapWebOnRd"] as? JsonPrimitive)?.booleanOrNull?.let { repo.setOneTapWebOnRd(it) }
            // Who's who on screen: a value this version doesn't know (or none, older files) leaves the device's choice.
            com.dipash.app.core.player.WhoCardsMode.known(s.s("whoCards"))?.let { mode ->
                val pp = repo.settings.first().player
                if (pp.whoCards != mode.key) repo.setPlayer(pp.copy(whoCards = mode.key))
            }
            restoredSettings = true
        } }
        var ok = 0; var failed = 0
        root.arr("addons").forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val url = o.s("url") ?: return@forEach
            val repo = addons ?: return@forEach
            try {
                repo.install(url)
                if ((o["enabled"] as? JsonPrimitive)?.booleanOrNull == false) repo.setEnabled(repo.normalise(url), false)
                ok++
            } catch (e: Exception) { failed++ }
        }
        var pls = 0
        root.arr("playlists").forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val url = o.s("url") ?: return@forEach
            if (runCatching { playlists?.add(o.s("name").orEmpty(), url) }.isSuccess && playlists != null) pls++
        }
        // Memory capsules: merged by key, the newer updatedAt wins; files without "capsules" change nothing.
        val caps = root["capsules"]?.let { e -> capsules?.import(com.dipash.app.core.data.capsules.CapsuleJson.decode(e)) } ?: 0
        // Saved moments: added, never replacing or removing one already here; a bad entry or picture is skipped alone.
        val moms = moments?.let { repo -> repo.import(root.arr("moments").mapNotNull(::readMoment)) } ?: 0
        return RestoreResult(lib, hist, ok, failed, pls, restoredSettings, caps, moms)
    }

    /** How many bytes the pictures of the moments a backup carries would add (before base64, which adds a third). */
    suspend fun momentPictureBytes(): Long = moments?.let { repo -> repo.pictureBytes(repo.load().filter { it.imdbId != null }.map { it.id }) } ?: 0L

    /** Saved moments of local files and playlists, which a backup leaves out (their addresses can carry keys). */
    suspend fun momentsLeftOut(): Int = moments?.load()?.count { it.imdbId == null } ?: 0

    /** The moments a file may carry, newest first, with pictures while [budget] lasts. */
    private suspend fun portableMoments(budget: Long): List<JsonObject> {
        val repo = moments ?: return emptyList()
        var left = budget
        return repo.load().filter { it.imdbId != null }.map { m ->
            val o = m.toJson().apply { remove("uri"); remove("origin") }
            val pic = if (left > 0) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                repo.picture(m.id).takeIf { it.isFile && it.length() <= left }?.let { f -> runCatching { f.readBytes() }.getOrNull() }
            } else null
            if (pic != null && com.dipash.app.core.data.moments.MomentsRepository.isJpeg(pic)) {
                left -= pic.size
                o.put("picture", java.util.Base64.getEncoder().encodeToString(pic))
            }
            json.parseToJsonElement(o.toString()).jsonObject
        }
    }

    private fun readMoment(e: kotlinx.serialization.json.JsonElement): Pair<com.dipash.app.core.data.moments.Moment, ByteArray?>? = runCatching {
        val o = e as? JsonObject ?: return null
        val m = com.dipash.app.core.data.moments.Moment.fromJson(org.json.JSONObject(JsonObject(o - "picture").toString())) ?: return null
        if (m.imdbId == null) return null
        val pic = o.s("picture")?.let { runCatching { java.util.Base64.getDecoder().decode(it) }.getOrNull() }
        // Nothing from the file is trusted as a link: the moment is played again from its title, like a fresh search.
        m.copy(uri = "", origin = "Backup") to pic
    }.getOrNull()

    /** Makes the installed add-ons match [wanted] (address, enabled); with [removeOthers], others are removed. */
    suspend fun setAddons(wanted: List<Pair<String, Boolean>>, removeOthers: Boolean) {
        val repo = addons ?: return
        val have = repo.addons.first().associate { it.entry.manifestUrl to it.entry.enabled }
        val keep = HashSet<String>()
        wanted.forEach { (url, enabled) ->
            val n = runCatching { repo.normalise(url) }.getOrNull() ?: return@forEach
            keep += n
            if (n !in have) runCatching { repo.install(url) }.onSuccess { if (!enabled) repo.setEnabled(n, false) }
            else if (have[n] != enabled) repo.setEnabled(n, enabled)
        }
        if (removeOthers) have.keys.filter { it !in keep }.forEach { repo.remove(it) }
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull ?: false
    private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.longOrNull ?: 0L
    private fun JsonObject.arr(k: String): List<kotlinx.serialization.json.JsonElement> = (this[k] as? JsonArray) ?: emptyList()

    companion object {
        const val FORMAT = 1L
        /** Far above any real backup (200 moments with pictures are about 8 MB), so a wrong file can't fill memory. */
        const val MAX_FILE = 64L * 1024 * 1024

        /** Reads a backup file, refusing one over [MAX_FILE] with a clear message. */
        fun read(input: java.io.InputStream): String {
            // A plain loop: InputStream.readNBytes is API 33, and the app runs from API 26.
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (out.size() <= MAX_FILE) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n) }
            val bytes = out.toByteArray()
            if (bytes.size > MAX_FILE) throw IOException("That file is over ${MAX_FILE / 1024 / 1024} MB, too large to be a Dipash backup.")
            return bytes.toString(Charsets.UTF_8)
        }
        val ACCEPTED_APPS = setOf("Dipash", "Cinemora")
    }
}

/** Brings Trakt's watched history and watchlist into Dipash, and passes Dipash's changes back. */
class TraktSync(
    private val trakt: Trakt,
    private val library: LibraryRepository,
    private val playback: PlaybackRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Volatile private var lastImport = 0L

    data class ImportResult(val watched: Int, val watchlist: Int) {
        fun summary() = "Imported $watched watched and $watchlist watchlist titles from Trakt."
    }

    suspend fun importAll(): ImportResult {
        var w = 0
        trakt.watched().forEach { item ->
            if (playback.get(item.key)?.finished != true) { playback.setWatched(item.key, item.title, true); w++ }
        }
        var l = 0
        trakt.watchlist().forEach { t ->
            val title = com.dipash.app.core.model.Title(
                t.imdbId, t.type, t.title,
                poster = "https://images.metahub.space/poster/medium/${t.imdbId}/img",
                background = "https://images.metahub.space/background/medium/${t.imdbId}/img",
                year = t.year,
            )
            if (library.addToWatchlist(title)) l++
        }
        lastImport = clock()
        return ImportResult(w, l)
    }

    /** At most every six hours, when the app opens. */
    suspend fun importIfDue() {
        if (!trakt.isConnected || clock() - lastImport < 6 * 3_600_000L) return
        runCatching { importAll() }
    }

    suspend fun watchedChanged(key: String, watched: Boolean) {
        if (trakt.isConnected) runCatching { trakt.setWatched(listOf(key), watched) }
    }

    suspend fun watchlistChanged(id: String, type: com.dipash.app.core.model.TitleType, listed: Boolean) {
        if (trakt.isConnected && id.startsWith("tt")) runCatching { trakt.setWatchlisted(id, type, listed) }
    }
}

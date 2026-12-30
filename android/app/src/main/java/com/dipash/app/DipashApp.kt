package com.dipash.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import okio.Path.Companion.toOkioPath
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.dipash.app.core.data.addons.AddonRepository
import com.dipash.app.core.data.debrid.RealDebrid
import com.dipash.app.core.data.debrid.TorBox
import com.dipash.app.core.data.debrid.DebridRegistry
import com.dipash.app.core.security.KeystoreSecretStore
import com.dipash.app.core.security.SecretStore
import com.dipash.app.core.data.library.DipashDatabase
import com.dipash.app.core.data.library.LibraryRepository
import com.dipash.app.core.data.metadata.CinemetaProvider
import com.dipash.app.core.data.metadata.MetadataProvider
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.settings.SettingsRepository
import com.dipash.app.core.network.Http
import com.dipash.app.core.data.playback.PlaybackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency container: small enough that a DI framework would add more than it saves.
 * Almost everything is created on first use, so launching the app builds only the HTTP client and settings;
 * the rest (database, Keystore-backed secrets, servers, debrid) is made when a screen first needs it.
 */
class AppContainer(context: Context) {
    private val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1"
    /** Address lookups for all of Dipash (OpenDNS by default, phone DNS as fallback); see Settings → Network. */
    val dns = com.dipash.app.core.network.SwitchableDns(com.dipash.app.core.network.PrefsDnsChoiceStore(context))
    val http = Http.client(context, dns)
    val playerHttp by lazy { Http.playerClient(http) }
    // Artwork from the user's own servers (e.g. Plex) needs the server's session header; other images get none.
    val imageHttp by lazy { Http.imageClient(http).newBuilder().addInterceptor { chain ->
        val req = chain.request()
        val extra = sources.headersFor(req.url.toString())
        chain.proceed(if (extra.isEmpty()) req else req.newBuilder().apply { extra.forEach { (k, v) -> header(k, v) } }.build())
    }.addNetworkInterceptor { chain ->
        // Wikimedia Commons photos (Batch E) get the descriptive agent Wikimedia asks for.
        val req = chain.request()
        val wiki = req.url.host.endsWith("wikimedia.org")
        chain.proceed(if (wiki) req.newBuilder().header("User-Agent", com.dipash.app.core.data.metadata.WikidataQueries.userAgent(version)).build() else req)
    }.build() }
    val metadata: MetadataProvider by lazy { CinemetaProvider(http) }
    /** The last Home that loaded, shown at once on the next launch (catalogue data only, this device only). */
    val homeFeeds by lazy { com.dipash.app.feature.home.HomeFeedCache(context.filesDir.resolve("home/feeds.json")) }
    private val db by lazy { DipashDatabase.create(context) }
    val library by lazy { LibraryRepository(db.library()) }
    val playback: PlaybackRepository by lazy {
        PlaybackRepository(db.playback(), db.finishes()).also { repo ->
            repo.listener = object : com.dipash.app.core.data.playback.PlaybackListener {
                override fun onEntryChanged(key: String, deleted: Boolean) = watchNext.onEntryChanged(key, deleted)
                override fun onHistoryCleared() = watchNext.onHistoryCleared()
            }
            // Déjà vu: a finished title's TMDB keywords are kept (once per title, only with a TMDB key).
            repo.onFinished = { key, title -> appScope.launch { if (tmdb.isConnected) runCatching { keywords.recordFinished(key, title) } } }
            // Batch F: a film or episode played to the end may ask "Save a memory of <Title>?" once, later.
            repo.onPlayedToEnd = { key -> appScope.launch { runCatching { capsules.onFinished(key) } } }
        }
    }
    /** The TV home screen's Watch Next row (Android TV / Google TV only; does nothing elsewhere). */
    val watchNext: com.dipash.app.core.tv.WatchNext by lazy { com.dipash.app.core.tv.WatchNext(context.applicationContext, appScope, { playback }, { metadata }) }
    val addons by lazy { AddonRepository(db.addons(), http) }
    private val secrets: SecretStore by lazy { KeystoreSecretStore(context) }
    val realDebrid by lazy { RealDebrid(http, secrets) }
    val torBox by lazy { TorBox(http, secrets) }
    val allDebrid by lazy { com.dipash.app.core.data.debrid.AllDebrid(http, secrets) }
    val premiumize by lazy { com.dipash.app.core.data.debrid.Premiumize(http, secrets) }
    val debrid by lazy { DebridRegistry(listOf(torBox, realDebrid, allDebrid, premiumize)) } // TorBox first when several are connected
    /** Optional: only used once the user adds their own TMDB key. */
    /** One film tonight: the evening's choice, kept on this device only (not backed up: it's only tonight's). */
    val tonightStore by lazy { com.dipash.app.core.data.home.TonightStore(java.io.File(context.filesDir, "tonight.json")) }
    /** The Daily Edition's recent leads (dates and title ids), on this device only. */
    val dailyLeads by lazy { com.dipash.app.feature.home.DailyLeadStore(context.filesDir.resolve("home/leads.json")) }

    /** Ready-made rows Home has loaded but isn't showing, because their titles are all on Home already. */
    val readyHiddenNow = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())

    /**
     * Counts each return of a working connection: once the default network is validated (it really reaches the
     * internet), once per return. A network that only connected, or stays validated, doesn't count again.
     */
    val networkReturns: kotlinx.coroutines.flow.StateFlow<Int> by lazy {
        val count = kotlinx.coroutines.flow.MutableStateFlow(0)
        runCatching {
            context.getSystemService(android.net.ConnectivityManager::class.java)?.registerDefaultNetworkCallback(com.dipash.app.core.network.NetworkReturns { count.value++ })
        }
        count
    }

    /** Ready-made Home rows: loaded only when added and near the screen, kept on the phone for a day. */
    val readyRows by lazy {
        com.dipash.app.core.data.home.ReadyRowsRepository(context.cacheDir.resolve("ready-rows"),
            { type, id, extras -> (metadata as? CinemetaProvider)?.catalog(type, id, extras).orEmpty() },
            { tmdb.isConnected }, { q -> com.dipash.app.core.data.home.ReadyRowsRepository.tmdbQuery(tmdb, q) })
    }
    val tmdb by lazy { Tmdb(http, secrets, dir = context.cacheDir.resolve("tmdb-people")) }
    /** Batch E: keywords of finished titles (Déjà vu), kept on this device. */
    val keywords by lazy { com.dipash.app.core.data.metadata.KeywordStore(context.filesDir.resolve("dejavu/keywords.json")) { tmdb } }
    /** Batch E: people's photos from Wikidata (no key; cached on disk). */
    /** Cinema Journal's Beyond the Frame: the film's Wikipedia article and Wikidata facts (no key; cached a week). */
    val frame by lazy { com.dipash.app.core.data.metadata.BeyondTheFrame(http, version, context.cacheDir.resolve("frame")) }
    val wikidata by lazy { com.dipash.app.core.data.metadata.Wikidata(http, version, context.cacheDir.resolve("wikidata")) }
    val mdbList by lazy { com.dipash.app.core.data.metadata.MdbList(http, secrets, dir = context.cacheDir.resolve("ratings")) }
    val playlists by lazy { com.dipash.app.core.data.sources.PlaylistRepository(http, secrets) }
    val jellyfin by lazy { com.dipash.app.core.data.sources.Jellyfin(http, secrets, version) }
    val emby by lazy { com.dipash.app.core.data.sources.Jellyfin(http, secrets, version, com.dipash.app.core.data.sources.MediaServerKind.Emby) }
    val plex by lazy { com.dipash.app.core.data.sources.Plex(http, secrets, version) }
    val webDav by lazy { com.dipash.app.core.data.sources.WebDav(http, secrets) }
    val smb by lazy { com.dipash.app.core.data.sources.Smb(secrets) }
    /** The user's own servers and folders, for the Watch tab, the player (headers, progress) and artwork. */
    val sources by lazy { com.dipash.app.core.data.sources.SourceRegistry(listOf(jellyfin, emby, plex, webDav, smb)) }
    val epg by lazy { com.dipash.app.core.data.sources.Epg(http) }
    val openSubtitles by lazy { com.dipash.app.core.data.subtitles.OpenSubtitles(http, secrets, version) }
    val trakt by lazy { com.dipash.app.core.data.sync.Trakt(http, secrets) }
    val traktSync by lazy { com.dipash.app.core.data.sync.TraktSync(trakt, library, playback) }
    val backup by lazy { com.dipash.app.core.data.sync.Backup(library, playback, settings, addons, playlists, capsules = capsules, moments = moments) }
    val subtitleFinder by lazy { com.dipash.app.core.data.subtitles.SubtitleFinder(addons, openSubtitles) }
    /** For work that must finish even if the screen that started it closes (e.g. saving playback position). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** A screen the player asks the app to open (e.g. an actor's page from "Who's in this"). */
    val pendingRoute = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** Search asked for from outside the screen (the remote's search key, the system search): the text, "" to just open it. */
    val pendingSearch = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** Where your watched titles come from, for the Passport (looked up once with the user's TMDB key). */
    /** Your Year in Film: genres (Cinemeta, no key) and, with a TMDB key, films' directors and cast; kept on the phone. */
    val yearFacts by lazy {
        com.dipash.app.feature.memories.YearFactsStore(
            context.filesDir.resolve("year/facts.json"),
            details = { t, id ->
                val d = metadata.details(t, id)
                com.dipash.app.feature.memories.YearFacts(
                    name = d.title.name, genres = d.title.genres, poster = d.title.poster, backdrop = d.title.background,
                    runtimeMin = d.runtime?.let { Regex("\\d+").find(it)?.value?.toIntOrNull() }?.takeIf { t == com.dipash.app.core.model.TitleType.Movie },
                )
            },
            people = people@{ id ->
                if (!tmdb.isConnected) return@people null
                val directors = tmdb.factsFor(com.dipash.app.core.model.TitleType.Movie, id)?.directors.orEmpty().map { (pid, n) -> com.dipash.app.feature.memories.FactPerson(pid, n, null) }
                val cast = tmdb.castFor(com.dipash.app.core.model.TitleType.Movie, id).take(5).map { com.dipash.app.feature.memories.FactPerson(it.id, it.name, it.photo) }
                directors to cast
            },
        )
    }
    val yearOffer by lazy { com.dipash.app.feature.memories.YearOffer(context.getSharedPreferences("year_in_film", android.content.Context.MODE_PRIVATE), playback) }
    val passport by lazy { com.dipash.app.core.data.passport.PassportRepository(context.filesDir.resolve("passport")) { t, id -> tmdb.factsFor(t, id) } }
    /** Cinema Journal Home extras (Double Feature, Unexpected Pick, Three Reasons, Somewhere on Earth, anniversaries). */
    val journalEditions by lazy { com.dipash.app.core.data.journal.JournalEditions(tmdb, frame, passport, playback) }
    /** Saved moments (scene bookmarks), kept on this device. */
    val moments by lazy { com.dipash.app.core.data.moments.MomentsRepository(context.filesDir.resolve("moments")) }
    /** Batch F: memory capsules (synced) and the prompt state (this device only). */
    val capsules by lazy { com.dipash.app.core.data.capsules.CapsuleRepository(context.filesDir.resolve("capsules")) }
    val assistant by lazy { com.dipash.app.core.player.AssistantStore(context.filesDir.resolve("assistant/habits.json")) }
    val settings = SettingsRepository(context, com.dipash.app.core.data.settings.FirstStart.of(context))
    /** Chromecast; started on first use (main thread). Progress while casting is saved like local playback. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    val cast by lazy {
        com.dipash.app.core.cast.CastHub(context.applicationContext) { m, pos, dur, ended ->
            appScope.launch { playback.save(m.key, m.uri, m.title, m.origin, pos, dur, ended) }
        }
    }
    /** Dipash Connect: remote, handoff and sync between the user's own devices on the same Wi-Fi. */
    val connect by lazy { com.dipash.app.core.connect.Connect(context.applicationContext, secrets, appScope, { playback }, { backup }, { setupBundle }) }
    val setupBundle by lazy { com.dipash.app.core.data.sync.SetupBundle(secrets) { backup } }
    /** Continuity sync (and the key vault) through an encrypted file in the user's own WebDAV folder or Dropbox. */
    val syncFile by lazy { com.dipash.app.core.data.sync.SyncFile(http, secrets) { backup } }
    /** Stream answers shared by title pages, one-tap Play and the source list. */
    val streamPrefetch by lazy { com.dipash.app.core.data.addons.StreamPrefetch(addons, debrid, settings, appScope) }
    /** Offline downloads (only ever started by the user tapping Download); files stay in the app's own folder. */
    val downloads by lazy { com.dipash.app.core.data.downloads.DownloadManager(context.applicationContext, { debrid }, settings, { streamPrefetch }, appScope) }
}

class DipashApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.dipash.app.core.diagnostics.CrashLog.install(this)
        container = AppContainer(this)
        // Moment cards shared earlier: the app that took one has long finished reading it.
        container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.dipash.app.feature.memories.MomentCards.cleanUp(this@DipashApp) } }
        // Check the encrypted DNS again when the phone moves to another network (the launch network is skipped).
        com.dipash.app.core.network.DnsNetworkWatcher(container.dns).start(this)
        // Open the user's servers off the main thread (it reads Keystore secrets), so the first artwork request
        // with a server header doesn't wait for it.
        container.appScope.launch { container.sources; container.debrid }
        // Covers Cinemeta's image server lacks come from TMDB when the user has added a key.
        com.dipash.app.core.design.components.ArtworkFallback.resolver = { id, kind -> container.tmdb.artworkFor(id, kind) }
        // Dipash Connect listens only while the app is on screen; the sync file is checked when it opens.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(a: android.app.Activity) {
                if (started++ == 0) {
                    container.appScope.launch {
                        container.connect.onForeground()
                        runCatching { container.syncFile.syncIfDue() }
                    }
                }
            }
            override fun onActivityStopped(a: android.app.Activity) { if (--started == 0) container.appScope.launch { container.connect.onBackground() } }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
        // Downloads the user started that hadn't finished when the app was closed carry on (nothing new is started).
        container.appScope.launch { runCatching { container.downloads.restore() } }
        // Trakt history and watchlist, at most every six hours, only when signed in.
        container.appScope.launch { container.traktSync.importIfDue() }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.imageHttp })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
        .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("artwork").toOkioPath()).maxSizeBytes(400L * 1024 * 1024).build() }
        // No Coil crossfade: Artwork fades images in itself, which also keeps screenshot tests deterministic.
        .build()
}

val Context.container: AppContainer get() = (applicationContext as DipashApp).container

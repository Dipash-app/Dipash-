package com.dipash.app

import com.dipash.app.core.data.metadata.Connections
import com.dipash.app.core.data.metadata.CreditEntry
import com.dipash.app.core.data.metadata.DejaVu
import com.dipash.app.core.data.metadata.FinishedKeywords
import com.dipash.app.core.data.metadata.FinishedRef
import com.dipash.app.core.data.metadata.FinishedTitle
import com.dipash.app.core.data.metadata.Keyword
import com.dipash.app.core.data.metadata.KeywordStore
import com.dipash.app.core.data.metadata.PeopleOrder
import com.dipash.app.core.data.metadata.Person
import com.dipash.app.core.data.metadata.PersonCredits
import com.dipash.app.core.data.metadata.SharedPerson
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.data.metadata.Wikidata
import com.dipash.app.core.data.metadata.WikidataQueries
import com.dipash.app.core.data.playback.PlaybackDao
import com.dipash.app.core.data.playback.PlaybackEntry
import com.dipash.app.core.data.playback.PlaybackRepository
import com.dipash.app.core.model.TitleType
import com.dipash.app.core.security.MemorySecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

/** Batch E: Connections, Déjà vu, Behind the film (Wikidata) and Wikidata photos. */
class BatchETest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private var routes: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }
    private lateinit var tmp: File

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse { requests += request; return routes(request) }
        }
        server.start()
        tmp = Files.createTempDirectory("batchE").toFile()
    }

    @After fun stop() { server.shutdown(); tmp.deleteRecursively() }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    // ---------- Connections ----------

    private fun c(media: String, id: Int, name: String, pop: Double = 1.0, votes: Int = 10, role: String? = "Role") =
        CreditEntry(media, id, name, null, "2010", pop, votes, role)

    @Test fun picksDirectorTopSixCastThenWriterComposerCinematographerMaxEight() {
        val cast = (1..9).map { Person(it, "Actor $it", "Char $it", null) }
        val crew = listOf(
            Person(100, "Hoyte", "Director of Photography", null), Person(101, "Hans", "Original Music Composer", null),
            Person(102, "Chris", "Director", null), Person(103, "Jonathan", "Screenplay", null),
        )
        val picked = Connections.pickPeople(cast, crew)
        assertEquals(8, picked.size)
        assertEquals(listOf(102, 1, 2, 3, 4, 5, 6, 103), picked.map { it.id })
        // Fewer cast: composer and cinematographer fit too; a director who also acts counts once.
        val small = Connections.pickPeople(listOf(Person(102, "Chris", "Himself", null), Person(2, "B", "x", null)), crew)
        assertEquals(listOf(102, 2, 103, 101, 100), small.map { it.id })
    }

    @Test fun togetherNeedsTwoPeopleExcludesThisTitleAndRanksBySharedThenPopularity() {
        val nolan = PersonCredits(1, "Christopher Nolan", listOf(c("movie", 10, "Inception", 50.0), c("movie", 11, "The Prestige", 30.0), c("movie", 99, "This One"), c("movie", 12, "Memento", 20.0)))
        val caine = PersonCredits(2, "Michael Caine", listOf(c("movie", 10, "Inception", 50.0), c("movie", 11, "The Prestige", 30.0), c("movie", 99, "This One"), c("movie", 13, "Alfie", 90.0)))
        val bale = PersonCredits(3, "Christian Bale", listOf(c("movie", 11, "The Prestige", 30.0), c("movie", 99, "This One"), c("movie", 13, "Alfie", 90.0)))
        val list = Connections.togetherIn(listOf(nolan, caine, bale), setOf("movie:99"))
        assertEquals(listOf("The Prestige", "Alfie", "Inception"), list.map { it.entry.name })
        assertEquals("Christopher Nolan · Michael Caine · Christian Bale", list[0].line)
        assertEquals("Christopher Nolan · Michael Caine", list[2].line)
        assertTrue(list.none { it.entry.key == "movie:99" })
        assertTrue(list.none { it.entry.name == "Memento" }) // one person only
        // Same id, different media type: not the same title.
        val tv = PersonCredits(4, "X", listOf(c("tv", 10, "Inception the Show")))
        assertTrue(Connections.togetherIn(listOf(tv, PersonCredits(5, "Y", listOf(c("movie", 10, "Inception")))), emptySet()).isEmpty())
    }

    @Test fun togetherCapsAtTenAndTiesGoToVotes() {
        val a = PersonCredits(1, "A", (1..15).map { c("movie", it, "T$it", 5.0, it) })
        val b = PersonCredits(2, "B", (1..15).map { c("movie", it, "T$it", 5.0, it) })
        val list = Connections.togetherIn(listOf(a, b), emptySet())
        assertEquals(10, list.size)
        assertEquals("T15", list.first().entry.name)
    }

    @Test fun combinedCreditsDropSelfTalkShowsAndAwardsAndMergeRoles() {
        val root = Json.parseToJsonElement(
            """{"cast":[
              {"id":1,"media_type":"movie","title":"Inception","character":"Cobb","popularity":40.5,"vote_count":30000,"release_date":"2010-07-15","poster_path":"/p.jpg"},
              {"id":2,"media_type":"tv","name":"The Tonight Show","character":"Self","genre_ids":[10767]},
              {"id":3,"media_type":"movie","title":"Making Inception","character":"Himself"},
              {"id":4,"media_type":"tv","name":"Talk Talk","character":"Guest star","genre_ids":[10767]},
              {"id":5,"media_type":"movie","title":"The 83rd Academy Awards","character":"Presenter"},
              {"id":6,"media_type":"tv","name":"Peaky Blinders","character":"Tommy Shelby","first_air_date":"2013-09-12","genre_ids":[80,18]}
            ],"crew":[{"id":1,"media_type":"movie","title":"Inception","job":"Producer"}]}"""
        ).jsonObject
        val list = Tmdb.parseCombinedCredits(root)
        assertEquals(listOf("movie:1", "tv:6"), list.map { it.key })
        assertEquals("Cobb · Producer", list[0].role)
        assertEquals("https://image.tmdb.org/t/p/w342/p.jpg", list[0].poster)
        assertEquals("2013", list[1].year)
        assertEquals("tmdb:series:6", list[1].toTitle().id)
    }

    @Test fun historyLinesUseFinishedTitlesOnly() {
        val murphy = PersonCredits(1, "Cillian Murphy", listOf(c("tv", 6, "Peaky Blinders"), c("movie", 1, "Inception"), c("movie", 99, "Oppenheimer")))
        val hardy = PersonCredits(2, "Tom Hardy", listOf(c("tv", 6, "Peaky Blinders")))
        val none = PersonCredits(3, "Nobody", listOf(c("movie", 50, "Unseen")))
        val finished = listOf(FinishedRef("tv:6", "Peaky Blinders"), FinishedRef("movie:1", "Inception"), FinishedRef("movie:99", "Oppenheimer"))
        val lines = Connections.fromHistory(listOf(murphy, hardy, none), finished, setOf("movie:99"))
        assertEquals(listOf("Cillian Murphy was also in Peaky Blinders and Inception, which you finished", "Tom Hardy was also in Peaky Blinders, which you finished"), lines)
        assertTrue(Connections.fromHistory(listOf(murphy), emptyList(), emptySet()).isEmpty())
        val many = (1..8).map { PersonCredits(it, "P$it", listOf(c("tv", 6, "Peaky Blinders"))) }
        assertEquals(5, Connections.fromHistory(many, finished, emptySet()).size)
    }

    @Test fun directLinkNamesRolesInEach() {
        val a = listOf(Person(1, "Michael Caine", "Alfred", null), Person(2, "Bale", "Bruce", null))
        val b = listOf(Person(1, "Michael Caine", "Jasper", null), Person(3, "Owen", "Theo", null))
        val shared = Connections.shared(a, b)
        assertEquals(listOf(SharedPerson("Michael Caine", "Alfred", "Jasper")), shared)
        val lines = Connections.linkLines(shared, emptyList(), "Batman Begins", "Children of Men")
        assertEquals("Michael Caine was in both" to "Alfred in Batman Begins · Jasper in Children of Men", lines.single())
    }

    @Test fun oneStepLinkOnlyWhenTrueFromTheData() {
        val hardy = PersonCredits(1, "Tom Hardy", listOf(c("movie", 10, "Inception"), c("movie", 30, "The Italian Job", 5.0), c("movie", 31, "Warrior", 9.0)))
        val theron = PersonCredits(2, "Charlize Theron", listOf(c("movie", 20, "Mad Max: Fury Road"), c("movie", 30, "The Italian Job", 7.0)))
        val links = Connections.oneStep(listOf(hardy), listOf(theron), "movie:10", "movie:20")
        assertEquals("Tom Hardy (Inception) and Charlize Theron (Mad Max: Fury Road) were both in The Italian Job", links.single().line)
        // Nothing shared: no link line, the honest answer instead.
        val alone = PersonCredits(3, "Someone", listOf(c("movie", 20, "Mad Max: Fury Road"), c("movie", 40, "Other")))
        val none = Connections.oneStep(listOf(hardy), listOf(alone), "movie:10", "movie:20")
        assertTrue(none.isEmpty())
        assertEquals(listOf(Connections.NO_LINK to null), Connections.linkLines(emptyList(), none, "A", "B"))
        assertEquals("No direct link found between these two.", Connections.NO_LINK)
        // A person in both titles isn't a one-step link.
        val both = PersonCredits(1, "Tom Hardy", listOf(c("movie", 10, "Inception"), c("movie", 20, "Mad Max: Fury Road"), c("movie", 30, "The Italian Job")))
        assertTrue(Connections.oneStep(listOf(both), listOf(both), "movie:10", "movie:20").isEmpty())
    }

    @Test fun combinedCreditsAreCachedOnDiskAndInMemory() = runBlocking {
        routes = { json("""{"cast":[{"id":1,"media_type":"movie","title":"Inception","character":"Cobb"}],"crew":[]}""") }
        val secrets = MemorySecretStore().apply { put("tmdb_key", "0123456789abcdef0123456789abcdef") }
        val api = Tmdb(OkHttpClient(), secrets, server.url("/3").toString().trimEnd('/'), dir = tmp)
        assertEquals("Inception", api.combinedCredits(7).single().name)
        api.combinedCredits(7)
        assertEquals(1, requests.size)
        assertEquals("/3/person/7/combined_credits", requests.single().requestUrl!!.encodedPath)
        // A fresh client (next launch) reads the disk copy, which holds no key.
        val again = Tmdb(OkHttpClient(), secrets, server.url("/3").toString().trimEnd('/'), dir = tmp)
        assertEquals("Inception", again.combinedCredits(7).single().name)
        assertEquals(1, requests.size)
        assertFalse(File(tmp, "credits_7.json").readText().contains("0123456789abcdef"))
    }

    // ---------- Déjà vu ----------

    private fun kw(vararg pairs: Pair<Int, String>) = pairs.map { Keyword(it.first, it.second) }

    @Test fun reasonNamesTwoRarestSharedKeywordsAndUpToTwoTitles() {
        val candidate = kw(1 to "heist", 2 to "dream", 3 to "sequel", 4 to "subconscious", 5 to "new york city")
        val finished = listOf(
            FinishedKeywords("tt1", "Inception", 300, kw(1 to "heist", 2 to "dream", 4 to "subconscious", 5 to "new york city")),
            FinishedKeywords("tt2", "Paprika", 200, kw(2 to "dream", 4 to "subconscious")),
            FinishedKeywords("tt3", "Heat", 100, kw(1 to "heist", 5 to "new york city")),
            FinishedKeywords("tt4", "Taxi Driver", 50, kw(5 to "new york city")),
        )
        // heist: 2 titles, dream: 2, subconscious: 2, new york city: 3. Rarest pair with a title having both: dream + heist (Inception).
        assertEquals("Shares dream and heist with Inception, which you finished", DejaVu.reason(candidate, finished))
        val two = listOf(
            FinishedKeywords("tt1", "Inception", 300, kw(1 to "heist", 2 to "dream")),
            FinishedKeywords("tt2", "Paprika", 200, kw(1 to "heist", 2 to "dream")),
            FinishedKeywords("tt3", "Heat", 100, kw(1 to "heist", 2 to "dream")),
        )
        assertEquals("Shares dream and heist with Inception and Paprika, which you finished", DejaVu.reason(candidate, two))
    }

    @Test fun reasonNeedsTwoRealSharedKeywordsWithOneTitle() {
        val candidate = kw(1 to "heist", 3 to "sequel", 6 to "duringcreditsstinger", 7 to "based on novel or book")
        val finished = listOf(FinishedKeywords("tt1", "Inception", 1, kw(1 to "heist", 3 to "sequel", 6 to "duringcreditsstinger", 7 to "based on novel or book")))
        assertNull(DejaVu.reason(candidate, finished)) // only one non-generic keyword
        // Two keywords split over two titles is not an overlap.
        val split = listOf(FinishedKeywords("tt1", "A", 1, kw(1 to "heist")), FinishedKeywords("tt2", "B", 1, kw(2 to "dream")))
        assertNull(DejaVu.reason(kw(1 to "heist", 2 to "dream"), split))
        // The candidate itself (if finished) is never its own reason.
        assertNull(DejaVu.reason(kw(1 to "heist", 2 to "dream"), listOf(FinishedKeywords("tt9", "Self", 1, kw(1 to "heist", 2 to "dream"))), exclude = "tt9"))
        assertNull(DejaVu.reason(emptyList(), split))
    }

    @Test fun stopListCoversTheSpec() {
        listOf("based on novel or book", "sequel", "duringcreditsstinger", "aftercreditsstinger", "woman director", "remake", "biography", "3d", "anime", "live action")
            .forEach { assertTrue(it, DejaVu.isStop(Keyword(0, it))) }
        assertFalse(DejaVu.isStop(Keyword(0, "heist")))
        assertTrue(DejaVu.isStop(Keyword(0, "Sequel")))
    }

    @Test fun finishedTitlesFromHistoryNewestFirst() {
        fun e(key: String, title: String, finished: Boolean, at: Long) = PlaybackEntry(key, "", title, "x", 0, 0, finished, at)
        val list = DejaVu.finishedTitles(listOf(
            e("tt0000001", "Inception", true, 10), e("tt0000002:1:1", "Peaky Blinders · S1 E1 · Ep", true, 30), e("tt0000002:1:2", "Peaky Blinders · S1 E2", false, 40),
            e("tt0000003", "Unfinished", false, 50), e("file://x", "Local", true, 60),
        ))
        assertEquals(listOf(FinishedTitle("tt0000002", TitleType.Series, "Peaky Blinders", 30), FinishedTitle("tt0000001", TitleType.Movie, "Inception", 10)), list)
    }

    @Test fun keywordsParseForFilmsAndSeries() {
        val movie = Json.parseToJsonElement("""{"id":1,"keywords":[{"id":10,"name":"heist"},{"id":11,"name":"dream"}]}""").jsonObject
        val tv = Json.parseToJsonElement("""{"id":2,"results":[{"id":12,"name":"gang"},{"id":12,"name":"gang"}]}""").jsonObject
        assertEquals(kw(10 to "heist", 11 to "dream"), Tmdb.parseKeywords(movie))
        assertEquals(kw(12 to "gang"), Tmdb.parseKeywords(tv))
    }

    @Test fun keywordStoreFetchesOncePerTitleAndKeepsIt() = runBlocking {
        routes = { r ->
            val p = r.requestUrl!!.encodedPath
            when {
                p == "/3/find/tt1" -> json("""{"movie_results":[{"id":27205,"title":"Inception"}],"tv_results":[]}""")
                p == "/3/find/tt2" -> json("""{"movie_results":[],"tv_results":[{"id":60574,"name":"Peaky Blinders"}]}""")
                p == "/3/movie/27205/keywords" -> json("""{"id":27205,"keywords":[{"id":1,"name":"heist"},{"id":2,"name":"dream"}]}""")
                p == "/3/tv/60574/keywords" -> json("""{"id":60574,"results":[{"id":3,"name":"gang"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val secrets = MemorySecretStore().apply { put("tmdb_key", "0123456789abcdef0123456789abcdef") }
        val api = Tmdb(OkHttpClient(), secrets, server.url("/3").toString().trimEnd('/'))
        val file = File(tmp, "kw.json")
        val store = KeywordStore(file) { api }
        val finished = listOf(FinishedTitle("tt1", TitleType.Movie, "Inception", 2), FinishedTitle("tt2", TitleType.Series, "Peaky Blinders", 1))
        store.backfill(finished)
        assertEquals(4, requests.size)
        store.backfill(finished) // once per session
        store.recordFinished("tt1", "Inception") // already kept
        assertEquals(4, requests.size)
        val again = KeywordStore(file) { api } // next launch: from the file
        assertEquals(listOf("Inception", "Peaky Blinders"), again.withKeywords(finished).map { it.name })
        assertEquals(listOf(FinishedRef("movie:27205", "Inception"), FinishedRef("tv:60574", "Peaky Blinders")), again.refs(finished))
        assertEquals(4, requests.size)
        assertFalse(file.readText().contains("0123456789abcdef"))
    }

    @Test fun keywordStoreDoesNothingWithoutTmdbKey() = runBlocking {
        val api = Tmdb(OkHttpClient(), MemorySecretStore(), server.url("/3").toString().trimEnd('/'))
        val store = KeywordStore(File(tmp, "kw.json")) { api }
        store.recordFinished("tt1", "Inception")
        assertTrue(requests.isEmpty())
    }

    @Test fun finishingATitleTellsTheStoreOnce() = runBlocking {
        val dao = FakeDao()
        val repo = PlaybackRepository(dao)
        val told = mutableListOf<String>()
        repo.onFinished = { k, _ -> told += k }
        repo.save("tt1", "u", "Inception", "x", 1_000, 10_000, false)
        repo.save("tt1", "u", "Inception", "x", 9_500, 10_000, false)
        repo.save("tt1", "u", "Inception", "x", 9_800, 10_000, false)
        repo.setWatched("tt2", "Heat", true)
        repo.setWatched("tt2", "Heat", true)
        assertEquals(listOf("tt1", "tt2"), told)
    }

    private class FakeDao : PlaybackDao {
        val map = LinkedHashMap<String, PlaybackEntry>()
        override fun continueWatching(): Flow<List<PlaybackEntry>> = flowOf(emptyList())
        override fun recent(): Flow<List<PlaybackEntry>> = flowOf(map.values.toList())
        override fun forShow(prefix: String): Flow<List<PlaybackEntry>> = flowOf(emptyList())
        override fun episodes(): Flow<List<PlaybackEntry>> = flowOf(emptyList())
        override suspend fun get(key: String) = map[key]
        override suspend fun upsert(entry: PlaybackEntry) { map[entry.key] = entry }
        override suspend fun delete(key: String) { map.remove(key) }
        override suspend fun clear() = map.clear()
        override suspend fun portable() = map.values.toList()
    }

    // ---------- Behind the film (Wikidata) ----------

    @Test fun factsQueryOnlyForImdbIds() {
        val q = WikidataQueries.factsQuery("tt1160419")
        assertTrue(q.contains("wdt:P345 \"tt1160419\""))
        listOf("P144", "P941", "P915", "P840", "P921", "P364", "P495", "P50", "schema:about", "https://en.wikipedia.org/", "wikibase:label").forEach { assertTrue(it, q.contains(it)) }
        listOf("tt", "nm123", "tt12a", "tt1\" } DELETE {", "", " tt123").forEach { bad ->
            assertTrue(bad, runCatching { WikidataQueries.factsQuery(bad) }.isFailure)
        }
    }

    private val factsFixture = """
        {"head":{"vars":["item","prop","value","valueLabel","ownLabel","author","authorLabel","article"]},
         "results":{"bindings":[
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P144"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q190192"},"valueLabel":{"type":"literal","value":"Dune","xml:lang":"en"},"author":{"type":"uri","value":"http://www.wikidata.org/entity/Q7934"},"authorLabel":{"type":"literal","value":"Frank Herbert"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P144"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q190192"},"valueLabel":{"type":"literal","value":"Dune"},"author":{"type":"uri","value":"http://www.wikidata.org/entity/Q7934"},"authorLabel":{"type":"literal","value":"Frank Herbert"},"ownLabel":{"type":"literal","value":"Dune"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P915"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q1"},"valueLabel":{"type":"literal","value":"Wadi Rum"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P915"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q2"},"valueLabel":{"type":"literal","value":"Budapest"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P915"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q3"},"valueLabel":{"type":"literal","value":"Abu Dhabi"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P915"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q4"},"valueLabel":{"type":"literal","value":"Jordan"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P915"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q5"},"valueLabel":{"type":"literal","value":"Norway"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P915"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q6"},"valueLabel":{"type":"literal","value":"Origo Studios"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P840"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q7"},"valueLabel":{"type":"literal","value":"Q7"},"ownLabel":{"type":"literal","value":"Arrakis"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P921"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q8"},"valueLabel":{"type":"literal","value":"Q8"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P364"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q1860"},"valueLabel":{"type":"literal","value":"English"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P495"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q30"},"valueLabel":{"type":"literal","value":"United States"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q19544"},"article":{"type":"uri","value":"https://en.wikipedia.org/wiki/Dune_(2021_film)"}},
          {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q99"},"prop":{"type":"uri","value":"http://www.wikidata.org/prop/direct/P364"},"value":{"type":"uri","value":"http://www.wikidata.org/entity/Q150"},"valueLabel":{"type":"literal","value":"French"}}
         ]}}
    """.trimIndent()

    @Test fun factsParseDedupeOrderAndLabelFallback() {
        val f = WikidataQueries.parseFacts(factsFixture)!!
        assertEquals(listOf("Dune by Frank Herbert"), f.basedOn)
        assertEquals(listOf("Arrakis"), f.setIn) // no English label: the title's own language
        assertTrue(f.about.isEmpty()) // a bare Q-id is never shown
        assertEquals(listOf("English"), f.languages) // other items' rows ignored
        assertEquals(listOf("United States"), f.countries)
        assertEquals("https://en.wikipedia.org/wiki/Dune_(2021_film)", f.wikipedia)
        assertEquals(
            listOf(
                "Based on" to "Dune by Frank Herbert",
                "Filmed in" to "Wadi Rum, Budapest, Abu Dhabi, Jordan, Norway",
                "Set in" to "Arrakis",
                "Original language" to "English",
            ),
            f.lines,
        )
    }

    @Test fun emptyAnswerMeansNothingRecorded() {
        val f = WikidataQueries.parseFacts("""{"head":{"vars":["item"]},"results":{"bindings":[]}}""")!!
        assertTrue(f.isEmpty)
        assertNull(f.wikipedia)
        assertEquals("Nothing recorded for this title yet.", WikidataQueries.NOTHING)
        assertNull(WikidataQueries.parseFacts("<html>busy</html>"))
    }

    @Test fun factsRequestCarriesAgentAndIsCachedSevenDays() = runBlocking {
        routes = { json(factsFixture) }
        var now = 1_000_000_000_000L
        val wd = Wikidata(OkHttpClient(), "2.7.0", tmp, server.url("/sparql").toString(), clock = { now })
        assertEquals("Dune by Frank Herbert", wd.facts("tt1160419").basedOn.single())
        val r = requests.single()
        assertEquals("Dipash/2.7.0 (movie app)", r.getHeader("User-Agent"))
        assertEquals("application/sparql-results+json", r.getHeader("Accept"))
        assertEquals("json", r.requestUrl!!.queryParameter("format"))
        assertTrue(r.requestUrl!!.queryParameter("query")!!.contains("\"tt1160419\""))
        wd.facts("tt1160419")
        // Next launch, within 7 days: the disk copy, no request.
        Wikidata(OkHttpClient(), "2.7.0", tmp, server.url("/sparql").toString(), clock = { now }).facts("tt1160419")
        assertEquals(1, requests.size)
        File(tmp, "facts_tt1160419.json").setLastModified(now)
        now += WikidataQueries.FACTS_STORE_MS + 1
        Wikidata(OkHttpClient(), "2.7.0", tmp, server.url("/sparql").toString(), clock = { now }).facts("tt1160419")
        assertEquals(2, requests.size)
    }

    @Test fun agentOverridesTheAppsOwnAgent() = runBlocking {
        routes = { json("""{"head":{"vars":[]},"results":{"bindings":[]}}""") }
        val app = OkHttpClient.Builder().addInterceptor { it.proceed(it.request().newBuilder().header("User-Agent", "Mozilla/5.0 Dipash").build()) }.build()
        Wikidata(app, "2.7.0-noai", null, server.url("/sparql").toString()).facts("tt0133093")
        assertEquals("Dipash/2.7.0-noai (movie app)", requests.single().getHeader("User-Agent"))
    }

    // ---------- Wikidata photos ----------

    @Test fun photoQueryNumericIdsOnlyAtMostThirty() {
        val q = WikidataQueries.photoQuery(listOf("123", "456", "12a", "\"} ?x", "123", " 789 "))!!
        assertEquals("SELECT ?tmdb ?img WHERE { VALUES ?tmdb { \"123\" \"456\" \"789\" } ?p wdt:P4985 ?tmdb ; wdt:P18 ?img . }", q)
        assertNull(WikidataQueries.photoQuery(listOf("abc", "")))
        val big = WikidataQueries.photoQuery((1..50).map { it.toString() })!!
        assertEquals(30, Regex("\"\\d+\"").findAll(big).count())
    }

    @Test fun photosParseToCommonsFilePathUrls() {
        val body = """{"head":{"vars":["tmdb","img"]},"results":{"bindings":[
            {"tmdb":{"type":"literal","value":"2524"},"img":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/Tom%20Hardy%20by%20Gage%20Skidmore.jpg"}},
            {"tmdb":{"type":"literal","value":"2524"},"img":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/Second.jpg"}},
            {"tmdb":{"type":"literal","value":"6193"},"img":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/L%C3%A9a%20Seydoux%20%26%20Co.jpg"}}
        ]}}"""
        val m = WikidataQueries.parsePhotos(body)!!
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/Tom%20Hardy%20by%20Gage%20Skidmore.jpg?width=300", m["2524"])
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/L%C3%A9a%20Seydoux%20%26%20Co.jpg?width=300", m["6193"])
        assertEquals("Photo: Wikimedia Commons", WikidataQueries.PHOTO_CREDIT)
    }

    @Test fun photoCacheRulesKeepNoneAndExpireAfterThirtyDays() {
        val now = 100L * 24 * 3_600_000
        val saved = mapOf("1" to now - 1_000, "2" to now - WikidataQueries.PHOTO_STORE_MS - 1)
        assertEquals(listOf("2", "3"), WikidataQueries.idsToFetch(listOf(1, 2, 3, 3, 0, -4), saved, now))
        assertEquals(30, WikidataQueries.idsToFetch((1..40).toList(), emptyMap(), now).size)
        assertTrue(WikidataQueries.isFresh(now - 10, now))
        assertFalse(WikidataQueries.isFresh(now + 10, now)) // a clock that went back doesn't keep stale entries forever
    }

    @Test fun photosOneRequestThenCachedIncludingNone() = runBlocking {
        routes = { json("""{"head":{"vars":["tmdb","img"]},"results":{"bindings":[{"tmdb":{"type":"literal","value":"11"},"img":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/A.jpg"}}]}}""") }
        val wd = Wikidata(OkHttpClient(), "2.7.0", tmp, server.url("/sparql").toString())
        assertEquals(mapOf(11 to "https://commons.wikimedia.org/wiki/Special:FilePath/A.jpg?width=300"), wd.photos(listOf(11, 12)))
        assertEquals(1, requests.size)
        assertTrue(requests.single().requestUrl!!.queryParameter("query")!!.contains("\"11\" \"12\""))
        // 12 has no photo: remembered as "none", so neither is asked again (also after a restart).
        Wikidata(OkHttpClient(), "2.7.0", tmp, server.url("/sparql").toString()).photos(listOf(11, 12))
        assertEquals(1, requests.size)
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/A.jpg?width=300", wd.cachedPhoto(11))
        assertNull(wd.cachedPhoto(12))
    }

    @Test fun wikidataPhotosSortWithHasPhoto() {
        data class P(val name: String, val role: String, val photo: String?)
        val filled = listOf(P("NoPhoto", "Writer", null), P("Wiki", "Director", WikidataQueries.commonsUrl("A.jpg")), P("Tmdb", "Writer", "https://image.tmdb.org/x.jpg"))
        assertEquals(listOf("Wiki", "Tmdb", "NoPhoto"), PeopleOrder.sorted(filled, true, { it.role }, { it.photo != null }).map { it.name })
    }
}

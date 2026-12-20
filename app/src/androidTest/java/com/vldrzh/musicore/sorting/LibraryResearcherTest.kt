package com.vldrzh.musicore.sorting

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vldrzh.musicore.data.Album
import com.vldrzh.musicore.data.Artist
import com.vldrzh.musicore.data.ArtistProfile
import com.vldrzh.musicore.data.Confidence
import com.vldrzh.musicore.data.MusicDatabase
import com.vldrzh.musicore.data.Origin
import com.vldrzh.musicore.data.Track
import com.vldrzh.musicore.data.TrackProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryResearcherTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "research-test.db"
    private lateinit var db: MusicDatabase

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        db = MusicDatabase.open(context, name)
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    /** An artist with [unsure] songs the model guessed and [sure] it knew. Returns the artist ID. */
    private fun artist(artistName: String, unsure: Int, sure: Int = 0, origin: String = Origin.AI, album: Long? = null): Long =
        runBlocking {
            val id = db.musicDao().insert(Artist(name = artistName))
            songs(id, artistName, unsure, sure, origin, album)
            id
        }

    private fun songs(artistId: Long, prefix: String, unsure: Int, sure: Int, origin: String = Origin.AI, album: Long? = null) =
        runBlocking {
            repeat(unsure + sure) { n ->
                val track = db.musicDao().insert(
                    Track(videoId = "$prefix-$n", title = "$prefix song $n", artistId = artistId, albumId = album, trackNumber = n + 1),
                )
                db.sortDao().insert(TrackProfile(track, 3, 3, 3, 3, 3, "", certain = n >= unsure, origin = origin))
            }
        }

    private fun answer(
        summary: String = "Slow and heavy.",
        style: String = Confidence.HIGH,
        dynamicsConfidence: String = Confidence.MEDIUM,
    ) = JSONObject().put("summary", summary).put("styleConfidence", style).put("dynamics", "Builds slowly.")
        .put("dynamicsConfidence", dynamicsConfidence).toString()

    private fun researcher(model: ResearchModel, cap: Double = 1.0) =
        LibraryResearcher(db.researchDao(), model, "test/model", cap, retryDelayMs = 1, now = { 42L })

    @Test
    fun researchesTheArtistsWithTheMostUnsureSongsFirst() = runBlocking {
        artist("Few", unsure = 1)
        val many = artist("Many", unsure = 3, sure = 5)
        artist("Sure", unsure = 0, sure = 4)
        artist("Mine", unsure = 2, origin = Origin.USER)
        val asked = mutableListOf<String>()
        val model = ResearchModel { _, user, _, _, _ ->
            asked += user
            Completion(answer(), 0.0, listOf("https://a", "https://a", "https://b"))
        }

        val end = researcher(model).run(artists = 10, albums = 0)

        assertEquals(SortEnd.FINISHED, end)
        assertEquals(2, asked.size)
        assertTrue(asked[0].contains("\"Many\"") && asked[0].contains("Many song 0; Many song 1; Many song 2"))
        assertTrue(asked[1].contains("\"Few\""))
        val profile = db.researchDao().profile(many)!!
        assertEquals("Slow and heavy.", profile.summary)
        assertEquals(Confidence.HIGH, profile.confidence)
        assertEquals(Confidence.MEDIUM, profile.dynamicsConfidence)
        assertEquals("https://a\nhttps://b", profile.sources)
        assertEquals("test/model", profile.model)
        assertEquals(42L, profile.researchedAt)
        assertEquals(LibraryResearcher.METHOD, profile.method)
        assertEquals(2, db.researchDao().profileCount().first())
    }

    @Test
    fun researchesAlbumsToo() = runBlocking {
        val band = db.musicDao().insert(Artist(name = "Band"))
        val album = db.musicDao().insert(Album(title = "Record", artistId = band, browseId = "MPa"))
        songs(band, "Band", unsure = 2, sure = 1, album = album)
        val asked = mutableListOf<String>()
        val model = ResearchModel { _, user, _, _, _ -> asked += user; Completion(answer(), 0.0) }

        researcher(model).run(artists = 0, albums = 5)

        assertEquals(1, asked.size)
        assertTrue(asked.single().contains("\"Record\" by \"Band\""))
        assertEquals("Slow and heavy.", db.researchDao().albumProfile(album)!!.summary)
        assertEquals(1, db.researchDao().albumProfileCount().first())
        assertEquals(0, db.researchDao().profileCount().first())
    }

    @Test
    fun searchesReviewSitesFirstAndTheWholeWebWhenThoseSayLittle() = runBlocking {
        val weak = artist("Weak", unsure = 1)
        val good = artist("Good", unsure = 1)
        val searches = mutableListOf<Pair<String, Boolean>>()
        val model = ResearchModel { _, user, _, _, reviewSitesOnly ->
            searches += user.substringAfter('"').substringBefore('"') to reviewSitesOnly
            val style = if (user.contains("\"Weak\"") && reviewSitesOnly) Confidence.LOW else Confidence.MEDIUM
            Completion(answer(style = style), 0.0)
        }

        researcher(model).run(artists = 5, albums = 0)

        assertEquals(listOf("Good" to true, "Weak" to true, "Weak" to false).sortedBy { it.first + it.second },
            searches.sortedBy { it.first + it.second })
        assertEquals(Confidence.MEDIUM, db.researchDao().profile(weak)!!.confidence)
        assertEquals(Confidence.MEDIUM, db.researchDao().profile(good)!!.confidence)
    }

    @Test
    fun keepsTheBetterAnswerWhenTheWholeWebIsWorse() = runBlocking {
        val id = artist("Band", unsure = 1)
        val model = ResearchModel { _, _, _, _, reviewSitesOnly ->
            if (reviewSitesOnly) Completion(answer(summary = "From reviews.", style = Confidence.LOW, dynamicsConfidence = Confidence.MEDIUM), 0.0)
            else Completion(answer(summary = "From anywhere.", style = Confidence.LOW, dynamicsConfidence = Confidence.NONE), 0.0)
        }
        researcher(model).run(artists = 1, albums = 0)
        assertEquals("From reviews.", db.researchDao().profile(id)!!.summary)
    }

    @Test
    fun researchesProfilesOfAnOlderVersionAgainAndNeverTheCurrentOnes() = runBlocking {
        val old = artist("Old", unsure = 2)
        val current = artist("Current", unsure = 1)
        db.researchDao().save(ArtistProfile(old, "old", "old", Confidence.MEDIUM, sources = "", model = "m", researchedAt = 1, method = 1))
        db.researchDao().save(
            ArtistProfile(current, "current", "current", Confidence.HIGH, Confidence.HIGH, "", "m", 1, LibraryResearcher.METHOD),
        )
        var calls = 0
        val model = ResearchModel { _, _, _, _, _ -> calls++; Completion(answer(summary = "new"), 0.0) }

        researcher(model).run(artists = 10, albums = 0)

        assertEquals(1, calls)
        assertEquals("new", db.researchDao().profile(old)!!.summary)
        assertEquals("current", db.researchDao().profile(current)!!.summary)
    }

    @Test
    fun stopsBeforeTheCapAndCountsTheSearchFee() = runBlocking {
        repeat(5) { artist("Band $it", unsure = 1) }
        var last = SortProgress(0, 0, 0.0)
        // The model's own cost is tiny, so the search fee is added: 0.007 + 0.001 = 0.008 each.
        // The next one is only started while the spending plus a worst case of 0.03 fits the cap.
        val model = ResearchModel { _, _, _, _, _ -> Completion(answer(), 0.001) }

        val end = researcher(model, cap = 0.05).run(artists = 5, albums = 0) { last = it }

        assertEquals(SortEnd.CAP_REACHED, end)
        assertEquals(3, db.researchDao().profileCount().first())
        assertEquals(0.024, last.spent, 1e-9)
    }

    @Test
    fun aFeeAlreadyInTheReportedCostIsNotCountedTwice() {
        assertEquals(0.02, LibraryResearcher.charged(0.02), 1e-9)
        assertEquals(0.008, LibraryResearcher.charged(0.001), 1e-9)
    }

    @Test
    fun answersItCannotUseLeaveTheArtistForNextTime() = runBlocking {
        val ids = listOf(artist("A", unsure = 3), artist("B", unsure = 2), artist("C", unsure = 1))
        val answers = listOf(null, "not json", answer(style = "certain"))
        var n = 0
        // Each artist is asked about twice, since the first answer says too little.
        val model = ResearchModel { _, _, _, _, _ -> Completion(answers[(n++ / 2) % 3], 0.01) }

        researcher(model).run(artists = 10, albums = 0)

        ids.forEach { assertNull(db.researchDao().profile(it)) }
        assertEquals(3, db.researchDao().toResearch(10, LibraryResearcher.METHOD).size)
    }

    @Test
    fun savesAnArtistWithNothingFoundAsNone() = runBlocking {
        val id = artist("Obscure", unsure = 1)
        val text = answer(summary = "", style = Confidence.NONE, dynamicsConfidence = Confidence.NONE)
        researcher({ _, _, _, _, _ -> Completion("Here you go: $text", 0.01) }).run(artists = 1, albums = 0)
        assertEquals(Confidence.NONE, db.researchDao().profile(id)!!.confidence)
    }

    @Test
    fun retriesTroubleThatMayPass() = runBlocking {
        artist("Band", unsure = 1)
        var calls = 0
        val model = ResearchModel { _, _, _, _, _ ->
            if (++calls < 3) throw ModelException("busy", retry = true) else Completion(answer(), 0.0)
        }
        researcher(model).run(artists = 1, albums = 0)
        assertEquals(3, calls)
        assertEquals(1, db.researchDao().profileCount().first())
    }

    @Test
    fun readsCitationsFromASearchAnswer() {
        val body = """{"choices":[{"message":{"content":"{}","annotations":[
            {"type":"url_citation","url_citation":{"url":"https://example.org/review","title":"t"}},
            {"type":"other"}]}}],"usage":{"cost":0.009}}"""
        val completion = OpenRouter.parseCompletion(200, body)
        assertEquals(listOf("https://example.org/review"), completion.sources)
        assertEquals(0.009, completion.cost, 1e-9)
        assertTrue(OpenRouter.parseCompletion(200, """{"choices":[{"message":{"content":"x"}}]}""").sources.isEmpty())
    }
}

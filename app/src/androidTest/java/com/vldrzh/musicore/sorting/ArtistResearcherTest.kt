package com.vldrzh.musicore.sorting

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vldrzh.musicore.data.Artist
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArtistResearcherTest {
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
    private fun artist(artistName: String, unsure: Int, sure: Int = 0, origin: String = Origin.AI): Long = runBlocking {
        val id = db.musicDao().insert(Artist(name = artistName))
        repeat(unsure + sure) { n ->
            val track = db.musicDao().insert(Track(videoId = "$artistName-$n", title = "$artistName song $n", artistId = id))
            db.sortDao().insert(TrackProfile(track, 3, 3, 3, 3, 3, "", certain = n >= unsure, origin = origin))
        }
        id
    }

    private fun answer(summary: String = "Slow and heavy.", confidence: String = Confidence.HIGH) =
        JSONObject().put("summary", summary).put("dynamics", "Builds slowly.").put("confidence", confidence).toString()

    private fun researcher(model: ResearchModel, cap: Double = 1.0) =
        ArtistResearcher(db.researchDao(), model, "test/model", cap, retryDelayMs = 1, now = { 42L })

    @Test
    fun researchesTheArtistsWithTheMostUnsureSongsFirst() = runBlocking {
        artist("Few", unsure = 1)
        val many = artist("Many", unsure = 3, sure = 5)
        artist("Sure", unsure = 0, sure = 4)
        artist("Mine", unsure = 2, origin = Origin.USER)
        val asked = mutableListOf<String>()
        val model = ResearchModel { _, user, _, _ -> asked += user; Completion(answer(), 0.0, listOf("https://a", "https://a", "https://b")) }

        val end = researcher(model).run(limit = 10)

        assertEquals(SortEnd.FINISHED, end)
        assertEquals(listOf("Artist: Many\nSome of their songs in the library: Many song 0; Many song 1; Many song 2", "Artist: Few\nSome of their songs in the library: Few song 0"), asked)
        val profile = db.researchDao().profile(many)!!
        assertEquals("Slow and heavy.", profile.summary)
        assertEquals("https://a\nhttps://b", profile.sources)
        assertEquals("test/model", profile.model)
        assertEquals(42L, profile.researchedAt)
        assertEquals(2, db.researchDao().profileCount().first())
    }

    @Test
    fun neverResearchesAnArtistTwice() = runBlocking {
        artist("Band", unsure = 2)
        var calls = 0
        val model = ResearchModel { _, _, _, _ -> calls++; Completion(answer(), 0.0) }

        researcher(model).run(limit = 10)
        researcher(model).run(limit = 10)

        assertEquals(1, calls)
    }

    @Test
    fun stopsBeforeTheCapAndCountsTheSearchFee() = runBlocking {
        repeat(5) { artist("Band $it", unsure = 1) }
        var last = SortProgress(0, 0, 0.0)
        // The model's own cost is tiny, so the search fee is added: 0.007 + 0.001 = 0.008 each.
        // The next artist is only started while the spending plus a worst case of 0.03 fits the cap.
        val model = ResearchModel { _, _, _, _ -> Completion(answer(), 0.001) }

        val end = researcher(model, cap = 0.05).run(limit = 5) { last = it }

        assertEquals(SortEnd.CAP_REACHED, end)
        assertEquals(3, db.researchDao().profileCount().first())
        assertEquals(0.024, last.spent, 1e-9)
    }

    @Test
    fun aFeeAlreadyInTheReportedCostIsNotCountedTwice() {
        assertEquals(0.02, ArtistResearcher.charged(0.02), 1e-9)
        assertEquals(0.008, ArtistResearcher.charged(0.001), 1e-9)
    }

    @Test
    fun answersItCannotUseLeaveTheArtistForNextTime() = runBlocking {
        val a = artist("A", unsure = 3)
        val b = artist("B", unsure = 2)
        val c = artist("C", unsure = 1)
        val answers = listOf(null, "not json", answer(confidence = "certain"))
        var n = 0
        val model = ResearchModel { _, _, _, _ -> Completion(answers[n++], 0.01) }

        researcher(model).run(limit = 10)

        listOf(a, b, c).forEach { assertNull(db.researchDao().profile(it)) }
        assertEquals(3, db.researchDao().toResearch(10).size)
    }

    @Test
    fun savesAnArtistWithNothingFoundAsNone() = runBlocking {
        val id = artist("Obscure", unsure = 1)
        val text = JSONObject().put("summary", "").put("dynamics", "").put("confidence", "none").toString()
        researcher({ _, _, _, _ -> Completion("Here you go: $text", 0.01) }).run(limit = 1)
        assertEquals(Confidence.NONE, db.researchDao().profile(id)!!.confidence)
    }

    @Test
    fun retriesTroubleThatMayPass() = runBlocking {
        artist("Band", unsure = 1)
        var calls = 0
        val model = ResearchModel { _, _, _, _ -> if (++calls < 3) throw ModelException("busy", retry = true) else Completion(answer(), 0.0) }
        researcher(model).run(limit = 1)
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
        assertFalse(ArtistResearcher.SCHEMA.getJSONObject("properties").has("sources"))
    }
}

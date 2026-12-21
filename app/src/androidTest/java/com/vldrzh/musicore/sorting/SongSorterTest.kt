package com.vldrzh.musicore.sorting

import android.content.Context
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vldrzh.musicore.data.Artist
import com.vldrzh.musicore.data.ArtistProfile
import com.vldrzh.musicore.data.Confidence
import com.vldrzh.musicore.data.SongSort
import com.vldrzh.musicore.data.MusicDatabase
import com.vldrzh.musicore.data.Origin
import com.vldrzh.musicore.data.Track
import com.vldrzh.musicore.data.TrackProfile
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SongSorterTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val name = "sort-test.db"
    private lateinit var db: MusicDatabase
    private val free = Price(0.0, 0.0)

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

    private fun addSongs(count: Int): List<Long> = runBlocking {
        val artist = db.musicDao().insert(Artist(name = "Band"))
        (1..count).map { db.musicDao().insert(Track(videoId = "v$it", title = "Song $it", artistId = artist)) }
    }

    private fun song(n: Int, energy: Int = 2) = JSONObject()
        .put("n", n)
        .put("genres", JSONArray(listOf("Post-Rock ", "post-rock")))
        .put("moods", JSONArray(listOf("hypnotic", "made up")))
        .put("energy", energy).put("tempo", 2).put("complexity", 3).put("variation", 1).put("density", 5)
        .put("description", "Steady.").put("certain", true)

    private fun answer(vararg songs: JSONObject) = JSONObject().put("songs", JSONArray(songs.toList())).toString()

    /** An answer for every song the prompt lists. */
    private fun fullAnswer(user: String): String {
        val count = user.lines().count { it.startsWith("{") }
        return answer(*(1..count).map { song(it) }.toTypedArray())
    }

    private fun sorted() = runBlocking { db.sortDao().sortedCount().first() }

    @Test
    fun savesTagsAndScales() = runBlocking {
        val (id) = addSongs(1)
        val end = SongSorter(db.sortDao(), { _, user, _, _ -> Completion(fullAnswer(user), 0.01) }, free, cap = 1.0).run()

        assertEquals(SortEnd.FINISHED, end)
        assertEquals(listOf("genre" to "post-rock", "mood" to "hypnotic"), db.sortDao().tags(id).map { it.kind to it.name })
        assertEquals(TrackProfile(id, 2, 2, 3, 1, 5, "Steady.", true, Origin.AI), db.sortDao().profile(id))
        assertEquals("Song 1", db.sortDao().examples(5).first().single().title)
    }

    @Test
    fun sendsOnlyUnsortedSongsAndKeepsTheUsersOwn() = runBlocking {
        val (mine) = addSongs(3)
        val own = TrackProfile(mine, 5, 5, 5, 5, 5, "Mine.", true, Origin.USER)
        db.sortDao().insert(own)
        val sent = mutableListOf<String>()
        val model = ChatModel { _, user, _, _ -> sent += user; Completion(fullAnswer(user), 0.0) }

        SongSorter(db.sortDao(), model, free, cap = 1.0).run()
        SongSorter(db.sortDao(), model, free, cap = 1.0).run()

        assertEquals(1, sent.size)
        assertFalse(sent.single().contains("\"Song 1\""))
        assertEquals(own, db.sortDao().profile(mine))
        assertEquals(3, sorted())
    }

    @Test
    fun songsWithBadAnswersStayUnsorted() = runBlocking {
        addSongs(4)
        val text = answer(song(1), song(2, energy = 9), song(3).put("moods", JSONArray()), song(99))
        SongSorter(db.sortDao(), { _, _, _, _ -> Completion(text, 0.0) }, free, cap = 1.0).run()
        assertEquals(1, sorted())
    }

    @Test
    fun stopsBeforeTheCapAndCountsEarlierSpending() = runBlocking {
        addSongs(400)
        // The worst case for a batch of 40 is 1.00, so 3.00 for a round of three batches.
        val price = Price(0.0, 0.0001)
        val model = ChatModel { _, user, _, _ -> Completion(fullAnswer(user), 1.0) }
        var last = SortProgress(0, 0, 0.0)

        assertEquals(SortEnd.CAP_REACHED, SongSorter(db.sortDao(), model, price, cap = 6.5).run { last = it })
        assertEquals(240, sorted())
        assertEquals(6.0, last.spent, 1e-9)

        assertEquals(SortEnd.CAP_REACHED, SongSorter(db.sortDao(), model, price, cap = 6.5).run(spentBefore = 6.0))
        assertEquals(240, sorted())
    }

    @Test
    fun keepsFinishedBatchesWhenAnotherFails() {
        addSongs(120)
        var progress = SortProgress(0, 0, 0.0)
        val model = ChatModel { _, user, _, _ ->
            if (user.contains("\"Song 41\"")) throw ModelException("no", retry = false)
            Completion(fullAnswer(user), 0.5)
        }
        assertThrows(ModelException::class.java) {
            runBlocking { SongSorter(db.sortDao(), model, free, cap = 10.0).run { progress = it } }
        }
        assertEquals(80, sorted())
        assertEquals(1.0, progress.spent, 1e-9)
    }

    @Test
    fun retriesTroubleThatMayPass() = runBlocking {
        addSongs(1)
        var calls = 0
        val model = ChatModel { _, user, _, _ ->
            if (++calls < 3) throw ModelException("busy", retry = true)
            Completion(fullAnswer(user), 0.0)
        }
        SongSorter(db.sortDao(), model, free, cap = 1.0, retryDelayMs = 1).run()
        assertEquals(1, sorted())
    }

    @Test
    fun readsOpenRouterAnswers() {
        val good = """{"choices":[{"message":{"content":"hi"}}],"usage":{"cost":0.25}}"""
        assertEquals(Completion("hi", 0.25), OpenRouter.parseCompletion(200, good))

        val cutOff = """{"choices":[{"finish_reason":"length","message":{"content":null}}],"usage":{"cost":0.25}}"""
        assertEquals(Completion(null, 0.25), OpenRouter.parseCompletion(200, cutOff))

        val failedLate = assertThrows(ModelException::class.java) {
            OpenRouter.parseCompletion(200, """{"error":{"code":502,"message":"down"}}""")
        }
        assertTrue(failedLate.retry)
        val badKey = assertThrows(ModelException::class.java) { OpenRouter.parseCompletion(401, "{}") }
        assertFalse(badKey.retry)

        val prices = """{"data":[{"id":"a/b","pricing":{"prompt":"0.0000001","completion":"0.0000005"}}]}"""
        assertEquals(Price(0.0000001, 0.0000005), OpenRouter.parsePrice(prices, "a/b"))
        assertNull(OpenRouter.parsePrice(prices, "a/c"))
    }

    @Test
    fun storesTheApiKeyEncrypted() {
        val settings = SortSettings(context, "sorting-test")
        settings.apiKey = "test-value"
        assertEquals("test-value", SortSettings(context, "sorting-test").apiKey)
        val stored = context.getSharedPreferences("sorting-test", Context.MODE_PRIVATE).all.values
        assertTrue(stored.none { it.toString().contains("test-value") })
        context.deleteSharedPreferences("sorting-test")
    }

    private fun guess(vararg genres: String) =
        SongSort(genres.toList(), listOf("calm"), 3, 3, 3, 3, 3, "Guess.", certain = false)

    @Test
    fun rescoringReplacesOnlyTheModelsOwnGuessesAndNeverTwice() = runBlocking {
        val (unsure, sure, mine) = addSongs(3)
        val artist = db.musicDao().tracks().first().first().artistId
        db.sortDao().save(mapOf(unsure to guess("old genre"), sure to guess("kept genre").copy(certain = true)), "first/model")
        val own = TrackProfile(mine, 5, 5, 5, 5, 5, "Mine.", certain = false, origin = Origin.USER)
        db.sortDao().insert(own)
        db.researchDao().save(
            ArtistProfile(artist, "Slow and heavy.", "Builds for minutes.", Confidence.HIGH, Confidence.MEDIUM, "", "m", 1, 2),
        )
        val prompts = mutableListOf<String>()
        val model = ChatModel { _, user, _, _ -> prompts += user; Completion(fullAnswer(user), 0.0) }

        SongSorter(db.sortDao(), model, free, cap = 1.0, modelName = "second/model", rescore = true).run()
        SongSorter(db.sortDao(), model, free, cap = 1.0, modelName = "second/model", rescore = true).run()

        assertEquals(1, prompts.size)
        assertTrue(prompts.single().contains("Research notes:"))
        assertTrue(prompts.single().contains("Artist Band: Slow and heavy. How it moves (medium confidence): Builds for minutes."))
        assertEquals(1, prompts.single().lines().count { it.startsWith("{") })

        val rescored = db.sortDao().profile(unsure)!!
        assertEquals(2, rescored.pass)
        assertEquals("second/model", rescored.model)
        assertEquals(listOf("genre" to "post-rock", "mood" to "hypnotic"), db.sortDao().tags(unsure).map { it.kind to it.name })

        assertEquals(1, db.sortDao().profile(sure)!!.pass)
        assertEquals(listOf("kept genre"), db.sortDao().tags(sure).filter { it.kind == "genre" }.map { it.name })
        assertEquals(own, db.sortDao().profile(mine))
    }

    @Test
    fun aSongStillUnsureAfterRescoringIsNotAskedAgain() = runBlocking {
        val (id) = addSongs(1)
        db.sortDao().save(mapOf(id to guess("old genre")), "first/model")
        var calls = 0
        val model = ChatModel { _, user, _, _ ->
            calls++
            Completion(fullAnswer(user).replace("\"certain\":true", "\"certain\":false"), 0.0)
        }

        SongSorter(db.sortDao(), model, free, cap = 1.0, rescore = true).run()
        assertEquals(false, db.sortDao().profile(id)!!.certain)
        assertEquals(0, db.sortDao().unsureCount().first())
        SongSorter(db.sortDao(), model, free, cap = 1.0, rescore = true).run()

        assertEquals(1, calls)
    }

    @Test
    fun updatingFromVersion1KeepsTheLibrary() = runBlocking {
        db.close()
        context.deleteDatabase(name)
        val schema = instrumentation.context.assets.open("com.vldrzh.musicore.data.MusicDatabase/1.json")
            .use { JSONObject(it.readBytes().decodeToString()) }.getJSONObject("database")
        val file = context.getDatabasePath(name).also { File(it.parent!!).mkdirs() }
        val old = BundledSQLiteDriver().open(file.path)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            fun create(json: JSONObject) =
                old.execSQL(json.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
            create(entity)
            entity.optJSONArray("indices")?.let { for (j in 0 until it.length()) create(it.getJSONObject(j)) }
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
        old.execSQL("INSERT INTO artists (id, name) VALUES (1, 'Band')")
        old.execSQL("INSERT INTO tracks (id, videoId, title, artistId, liked) VALUES (1, 'v1', 'Song', 1, 1)")
        old.execSQL("PRAGMA user_version = 1")
        old.close()

        db = MusicDatabase.open(context, name)
        assertEquals("Song", db.musicDao().tracks().first().single().title)
        assertEquals(1, db.sortDao().unsorted().size)
    }
}

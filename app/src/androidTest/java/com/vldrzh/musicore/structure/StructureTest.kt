package com.vldrzh.musicore.structure

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vldrzh.musicore.data.Album
import com.vldrzh.musicore.data.Artist
import com.vldrzh.musicore.data.CollectionKind
import com.vldrzh.musicore.data.MusicDatabase
import com.vldrzh.musicore.data.Origin
import com.vldrzh.musicore.data.SongSort
import com.vldrzh.musicore.data.Track
import com.vldrzh.musicore.sorting.ChatModel
import com.vldrzh.musicore.sorting.Completion
import com.vldrzh.musicore.sorting.ModelException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StructureTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "structure-test.db"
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

    /** Three songs scored the same, on one album. Returns the artist ID. */
    private fun artist(artistName: String, energy: Int, variation: Int, density: Int, mood: String = "calm", genre: String = "doom metal"): Long =
        runBlocking {
            val artist = db.musicDao().insert(Artist(name = artistName))
            val album = db.musicDao().insert(Album(title = "$artistName album", artistId = artist, browseId = "MP$artistName"))
            songs(artist, album, artistName, 3, energy, variation, density, mood, genre)
            artist
        }

    private fun songs(artist: Long, album: Long?, prefix: String, count: Int, energy: Int, variation: Int, density: Int, mood: String = "calm", genre: String = "doom metal") =
        runBlocking {
            repeat(count) { n ->
                val id = db.musicDao().insert(Track(videoId = "$prefix-$album-$n", title = "$prefix $n", artistId = artist, albumId = album))
                db.sortDao().save(mapOf(id to SongSort(listOf(genre), listOf(mood), energy, 3, 3, variation, density, "", true)), "m")
            }
        }

    private fun model(vararg answers: String, onAsk: (String) -> Unit = {}): Pair<ChatModel, () -> Int> {
        var calls = 0
        val model = ChatModel { _, user, _, _ ->
            onAsk(user)
            Completion(answers[minOf(calls++, answers.size - 1)], 0.01)
        }
        return model to { calls }
    }

    private fun scales(vararg ranges: Triple<String, Double, Double>) =
        ranges.joinToString(",", "[", "]") { """{"scale":"${it.first}","min":${it.second},"max":${it.third}}""" }

    private fun category(name: String, scales: String = "[]", genres: String = "[]", moods: String = "[]") =
        """{"name":"$name","description":"$name.","scales":$scales,"anyGenres":$genres,"anyMoods":$moods}"""

    private fun collection(name: String, vararg categories: String) =
        """{"name":"$name","description":"$name.","categories":[${categories.joinToString(",")}]}"""

    private fun answer(vararg collections: String) = """{"collections":[${collections.joinToString(",")}]}"""

    private fun proposer(model: ChatModel, minCategoryItems: Int = 1, candidates: Int = 1) =
        StructureProposer(db.structureDao(), model, retryDelayMs = 1, minCategoryItems = minCategoryItems, candidates = candidates)

    @Test
    fun splitsAnArtistIntoAlbumsOnlyWhenTheAlbumsDiffer() = runBlocking {
        val split = db.musicDao().insert(Artist(name = "Split"))
        val quiet = db.musicDao().insert(Album(title = "Quiet", artistId = split, browseId = "q"))
        val loud = db.musicDao().insert(Album(title = "Loud", artistId = split, browseId = "l"))
        val single = db.musicDao().insert(Album(title = "Single", artistId = split, browseId = "s"))
        songs(split, quiet, "q", 3, energy = 1, variation = 1, density = 2)
        songs(split, loud, "l", 3, energy = 5, variation = 4, density = 5)
        songs(split, single, "s", 1, energy = 3, variation = 3, density = 3)
        artist("Steady", energy = 3, variation = 3, density = 3)

        val data = StructureBuilder(db.structureDao()).load()

        val labels = data.targets.map { it.kind to it.label }.sortedBy { it.second }
        assertEquals(
            listOf(Target.Kind.ALBUM to "Loud (Split)", Target.Kind.ALBUM to "Quiet (Split)", Target.Kind.ARTIST to "Steady"),
            labels,
        )
        assertEquals(1, data.uncoveredSongs)
        assertEquals(5.0, data.targets.first { it.name == "Loud" }.scales.energy, 1e-9)
        assertEquals(listOf("doom metal"), data.targets.first { it.name == "Steady" }.genres)
    }

    @Test
    fun aRuleNeedsAllItsRangesAndOneOfItsGenresOrMoods() {
        val target = Target(Target.Kind.ARTIST, 1, "A", "A", 3, Scales(2.0, 3.0, 3.0, 1.5, 4.5), listOf("doom metal"), listOf("calm"))
        fun rule(scale: String, low: Double, high: Double, genres: Set<String> = emptySet(), moods: Set<String> = emptySet()) =
            Rule(mapOf(scale to low..high), genres, moods)

        assertTrue(rule("variation", 1.0, 2.0).matches(target))
        assertFalse(rule("variation", 2.0, 5.0).matches(target))
        assertTrue(rule("density", 4.0, 5.0, genres = setOf("doom metal", "drone")).matches(target))
        assertFalse(rule("density", 4.0, 5.0, genres = setOf("drone")).matches(target))
        assertFalse(rule("density", 4.0, 5.0, moods = setOf("epic")).matches(target))
        assertEquals("variation ≤ 2.0 · genres: doom metal", rule("variation", 1.0, 2.0, genres = setOf("doom metal")).describe())
    }

    @Test
    fun appliesTheRulesInOrderAndKeepsWhatFitsNowhereInTheInbox() = runBlocking {
        artist("Flat", energy = 2, variation = 1, density = 5)
        artist("Fast", energy = 5, variation = 4, density = 3, mood = "aggressive")
        artist("Odd", energy = 3, variation = 3, density = 1, mood = "dreamy")
        val (model, calls) = model(
            answer(
                collection(
                    "Focus",
                    category("Steady", scales(Triple("variation", 1.0, 2.0), Triple("density", 4.0, 5.0))),
                    category("Calm", scales(Triple("energy", 1.0, 3.5)), moods = """["calm","dreamy","made up"]"""),
                    category("Nothing at all"),
                    category("Only a genre", genres = """["doom metal"]"""),
                ),
                collection("Run", category("Fast", scales(Triple("energy", 4.5, 5.0)))),
            ),
        )

        val proposed = proposer(model).propose()

        // "Nothing at all" and "Only a genre" have no score range, so they are dropped before anything is matched.
        val focus = proposed.proposal.collections.first { it.name == "Focus" }
        assertEquals(listOf("Steady", "Calm"), focus.categories.map { it.name })
        assertEquals(listOf("Flat"), focus.categories[0].entries.map { it.target.label })
        assertEquals(listOf("Odd"), focus.categories[1].entries.map { it.target.label })
        assertEquals(listOf("Fast"), proposed.proposal.collections.first { it.name == "Run" }.categories.single().entries.map { it.target.label })
        assertEquals(emptyList<String>(), proposed.proposal.inbox.map { it.label })
        assertEquals(1, calls())
        assertEquals(0.01, proposed.cost, 1e-9)
    }

    @Test
    fun asksAgainOnceWhenACategoryIsEmptyAndKeepsTheBetterResult() = runBlocking {
        artist("Flat", energy = 2, variation = 1, density = 5)
        artist("Loud", energy = 5, variation = 4, density = 3)
        val prompts = mutableListOf<String>()
        val first = answer(collection("Focus", category("Steady", scales(Triple("variation", 1.0, 2.0))), category("Ghost", scales(Triple("energy", 1.0, 1.0)))))
        val second = answer(collection("Focus", category("Steady", scales(Triple("variation", 1.0, 2.0))), category("Loud", scales(Triple("energy", 4.0, 5.0)))))
        val (model, calls) = model(first, second) { prompts += it }

        val proposed = proposer(model).propose()

        assertEquals(2, calls())
        assertTrue(prompts[1].contains("Focus / Ghost") && prompts[1].contains("EMPTY"))
        assertEquals(listOf("Steady", "Loud"), proposed.proposal.collections.single().categories.map { it.name })
        assertEquals(0, proposed.proposal.inbox.size)
        assertEquals(0.02, proposed.cost, 1e-9)
    }

    @Test
    fun asksAgainWhenACategoryIsTinyAndThenLeavesItOutWithItsItemsGoingOn() = runBlocking {
        repeat(3) { artist("Flat $it", energy = 2, variation = 1, density = 5) }
        artist("Loud", energy = 5, variation = 4, density = 3)
        repeat(2) { artist("Mid $it", energy = 3, variation = 3, density = 3) }
        val prompts = mutableListOf<String>()
        // "Loud ones" takes one item and "Anything calm" two, under the minimum of three. Without "Loud ones",
        // its item goes on to "Anything calm", which then has three.
        val tiny = answer(
            collection(
                "Focus",
                category("Loud ones", scales(Triple("energy", 4.0, 5.0))),
                category("Steady", scales(Triple("variation", 1.0, 2.0))),
                category("Anything calm", scales(Triple("energy", 1.0, 5.0)), moods = """["calm"]"""),
            ),
        )
        val (model, calls) = model(tiny) { prompts += it }

        val proposed = proposer(model, minCategoryItems = 3).propose()

        assertEquals(2, calls())
        assertTrue(prompts[1].contains("Focus / Loud ones") && prompts[1].contains("TOO SMALL"))
        val focus = proposed.proposal.collections.single()
        // Without "Loud ones", its item is taken by the next category that matches it.
        assertEquals(listOf("Steady", "Anything calm"), focus.categories.map { it.name })
        assertEquals(listOf("Loud", "Mid 0", "Mid 1"), focus.categories[1].entries.map { it.target.label })
        assertTrue(proposed.proposal.notes.single().contains("Loud ones"))
        assertEquals(0, proposed.proposal.inbox.size)
    }

    @Test
    fun asksForAnAmbientCategoryForQuietWork() {
        assertTrue(StructureProposer.SYSTEM.contains("quiet and sparse, which is ambient"))
        assertTrue(StructureProposer.SYSTEM.contains("at least 4 items"))
    }

    @Test
    fun aGenreOnlyCountsWhenEnoughOfTheItemsSongsHaveIt() = runBlocking {
        val artist = db.musicDao().insert(Artist(name = "Mostly doom"))
        val album = db.musicDao().insert(Album(title = "Record", artistId = artist, browseId = "r"))
        songs(artist, album, "doom", 5, energy = 2, variation = 2, density = 4, mood = "calm", genre = "doom metal")
        songs(artist, album, "amb", 1, energy = 2, variation = 2, density = 4, mood = "dreamy", genre = "ambient")

        val target = StructureBuilder(db.structureDao()).load().targets.single()

        assertEquals(listOf("doom metal"), target.genres)
        assertEquals(listOf("calm"), target.moods)
    }

    @Test
    fun asksAgainWhenACategoryTakesMoreThanAThirdOfTheItems() = runBlocking {
        repeat(6) { artist("Band $it", energy = 3, variation = 2, density = 4) }
        val prompts = mutableListOf<String>()
        val huge = answer(collection("Focus", category("Everything", scales(Triple("energy", 1.0, 5.0)))))
        val (model, calls) = model(huge) { prompts += it }

        proposer(model).propose()

        assertEquals(2, calls())
        assertTrue(prompts[1].contains("Focus / Everything") && prompts[1].contains("TOO MANY"))
        assertTrue(prompts[1].contains("Keep a score range in every category"))
    }

    @Test
    fun listsTheTypicalMembersOfACategoryFirst() = runBlocking {
        artist("A last", energy = 2, variation = 2, density = 4)
        artist("Z first", energy = 2, variation = 1, density = 4)
        val (model, _) = model(answer(collection("Focus", category("Steady", scales(Triple("variation", 1.0, 2.0))))))

        val entries = proposer(model).propose().proposal.collections.single().categories.single().entries

        // Both fit the rule, but "Z first" sits well inside it and "A last" on its edge.
        assertEquals(listOf("Z first", "A last"), entries.map { it.target.label })
    }

    @Test
    fun aCategoryThatRepeatsAnotherCollectionIsAskedAboutAndThenLeftOut() = runBlocking {
        repeat(5) { artist("Flat $it", energy = 2, variation = 1, density = 5) }
        repeat(5) { artist("Loud $it", energy = 5, variation = 4, density = 3) }
        val prompts = mutableListOf<String>()
        val twice = answer(
            collection("Work", category("Steady", scales(Triple("variation", 1.0, 2.0)))),
            collection("Rest", category("Even", scales(Triple("variation", 1.0, 2.5))), category("Loud", scales(Triple("energy", 4.0, 5.0)))),
        )
        val (model, calls) = model(twice) { prompts += it }

        val proposed = proposer(model).propose()

        assertEquals(2, calls())
        assertTrue(prompts[1].contains("Rest / Even holds almost the same items as Work / Steady") && prompts[1].contains("DUPLICATE"))
        assertEquals(listOf("Work", "Rest"), proposed.proposal.collections.map { it.name })
        assertEquals(listOf("Loud"), proposed.proposal.collections[1].categories.map { it.name })
        assertTrue(proposed.proposal.notes.single().contains("Rest / Even"))
    }

    /** Six artists each of flat dense, loud varied and middling music. */
    private fun threeKindsOfMusic() {
        repeat(6) { artist("Flat $it", energy = 2, variation = 1, density = 5) }
        repeat(6) { artist("Loud $it", energy = 5, variation = 4, density = 3) }
        repeat(6) { artist("Mid $it", energy = 3, variation = 3, density = 3) }
    }

    private val good = answer(
        collection("Work", category("Steady", scales(Triple("variation", 1.0, 2.0), Triple("density", 4.0, 5.0)))),
        collection(
            "Run",
            category("Fast", scales(Triple("energy", 4.0, 5.0))),
            category("Middle", scales(Triple("energy", 2.5, 3.5))),
        ),
    )

    private val lacking = answer(collection("Work", category("Steady", scales(Triple("variation", 1.0, 2.0), Triple("density", 4.0, 5.0)))))

    @Test
    fun keepsTheBestOfSeveralProposals() = runBlocking {
        threeKindsOfMusic()
        // The first try is poor in both rounds, the later ones are good.
        val (model, calls) = model(lacking, lacking, good)

        val proposed = proposer(model, candidates = 3).propose()

        assertEquals(4, calls())
        assertEquals(0.04, proposed.cost, 1e-9)
        assertEquals(listOf("Steady", "Fast", "Middle"), proposed.proposal.collections.flatMap { c -> c.categories.map { it.name } })
        assertEquals(0, proposed.proposal.inbox.size)
        // The library has no quiet music, so that is the only thing asked for that is missing.
        assertEquals(listOf("a quiet, sparse ambient category"), proposed.missing)
    }

    @Test
    fun anUnusableTryDoesNotSpoilTheOthers() = runBlocking {
        threeKindsOfMusic()
        val (model, _) = model("nonsense", "nonsense", good)

        val proposed = proposer(model, candidates = 3).propose()

        assertEquals(listOf("Work", "Run"), proposed.proposal.collections.map { it.name })
    }

    @Test
    fun recognisesTheThreeThingsTheOwnerAskedFor() = runBlocking {
        threeKindsOfMusic()
        repeat(6) { artist("Amb $it", energy = 1, variation = 1, density = 1, mood = "calm", genre = "ambient") }
        val everything = answer(
            collection(
                "Work",
                category("Steady", scales(Triple("variation", 1.0, 2.0), Triple("density", 4.0, 5.0))),
                category("Quiet", scales(Triple("energy", 1.0, 1.5)), genres = """["ambient"]"""),
            ),
            collection(
                "Run",
                category("Fast", scales(Triple("energy", 4.0, 5.0))),
                category("Middle", scales(Triple("energy", 2.5, 3.5))),
            ),
        )
        val (model, calls) = model(everything)

        val proposed = proposer(model, candidates = 2).propose()

        assertEquals(emptyList<String>(), proposed.missing)
        assertEquals(2, calls())
    }

    @Test
    fun anAnswerItCannotUseIsAnError() {
        artist("Flat", energy = 2, variation = 1, density = 5)
        val (model, _) = model("nonsense", "{}")
        val error = assertThrows(ModelException::class.java) { runBlocking { proposer(model).propose() } }
        assertFalse(error.retry)
    }

    @Test
    fun editsInThePreviewBecomeTheUsersAndLocked() = runBlocking {
        artist("Flat", energy = 2, variation = 1, density = 5)
        artist("Odd", energy = 3, variation = 3, density = 1)
        val (model, _) = model(
            answer(collection("Focus", category("Steady", scales(Triple("variation", 1.0, 2.0))), category("Rest", scales(Triple("density", 1.0, 2.0))))),
        )
        val proposal = proposer(model).propose().proposal

        val edited = proposal.renameCategory(0, 0, "Deep work").moveEntry(0, 1, 0, 0).mergeCategory(0, 1, 0)

        assertEquals(listOf("Deep work"), edited.collections.single().categories.map { it.name })
        assertEquals(listOf("Flat", "Odd"), edited.collections.single().categories.single().entries.map { it.target.label })
        assertTrue(edited.collections.single().categories.single().edited)
        assertFalse(proposal.collections.single().categories.first().edited)
        assertEquals(proposal, proposal.renameCategory(0, 0, "  "))
    }

    @Test
    fun applyingAddsOwnedByTheAiAndUndoingKeepsWhatTheUserTouched() = runBlocking {
        artist("Flat", energy = 2, variation = 1, density = 5)
        artist("Fast", energy = 5, variation = 4, density = 3)
        val (model, _) = model(
            answer(
                collection("Focus", category("Steady", scales(Triple("variation", 1.0, 2.0)))),
                collection("Run", category("Fast", scales(Triple("energy", 4.5, 5.0)))),
            ),
        )
        val proposal = proposer(model).propose().proposal
        val dao = db.structureDao()

        val set = dao.apply(proposal.toPlanned("two collections"), "m", now = 10)

        val collections = dao.collections()
        assertEquals(listOf("Focus", "Run"), collections.map { it.name })
        assertTrue(collections.all { it.origin == Origin.AI && it.changeSetId == set })
        val steady = dao.categories(collections[0].id).single()
        assertEquals("Steady", steady.name)
        assertTrue(steady.ruleJson!!.contains("variation"))
        assertEquals(1, dao.entries(steady.id).size)

        // The same proposal again reuses everything and adds nothing.
        dao.apply(proposal.toPlanned("again"), "m", now = 11)
        assertEquals(2, dao.collections().size)
        assertEquals(1, dao.entries(steady.id).size)

        // The user takes over the Steady category.
        dao.renameCategoryAsUser(steady.id, "Mine")
        dao.undo(set, now = 12)

        assertEquals(listOf("Focus"), dao.collections().map { it.name })
        assertEquals(listOf("Mine"), dao.categories(dao.collections().single().id).map { it.name })
        assertEquals(0, dao.entries(steady.id).size)
    }

    @Test
    fun leftOversGoToAnInboxCollection() = runBlocking {
        artist("Flat", energy = 2, variation = 1, density = 5)
        artist("Odd", energy = 3, variation = 3, density = 1)
        val (model, _) = model(answer(collection("Focus", category("Steady", scales(Triple("variation", 1.0, 2.0))))))
        val proposal = proposer(model).propose().proposal

        db.structureDao().apply(proposal.toPlanned("with inbox"), "m", now = 1)

        val inbox = db.structureDao().collections().single { it.kind == CollectionKind.INBOX }
        assertEquals("Inbox", inbox.name)
        val category = db.structureDao().categories(inbox.id).single()
        assertEquals(1, db.structureDao().entries(category.id).size)
    }
}

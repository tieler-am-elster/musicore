package com.vldrzh.musicore.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vldrzh.musicore.assistant.ChangeSet
import com.vldrzh.musicore.assistant.CollectionChange
import com.vldrzh.musicore.assistant.CollectionState
import com.vldrzh.musicore.assistant.LibraryChangedException
import com.vldrzh.musicore.assistant.TagRow
import com.vldrzh.musicore.metrolist.MetrolistLibrary
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantDaoTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "assistant-test.db"
    private lateinit var db: MusicDatabase
    private lateinit var dao: AssistantDao
    private lateinit var songs: List<Long>
    private var writing = 0L

    @Before
    fun setUp() = runBlocking {
        context.deleteDatabase(name)
        db = MusicDatabase.open(context, name)
        dao = db.assistantDao()
        val mono = MetrolistLibrary.Artist("Mono", "UC1")
        db.importDao().importLibrary(
            MetrolistLibrary(
                songs = listOf(
                    MetrolistLibrary.Song("v1", "Pure as Snow", mono, null, null, null, liked = true),
                    MetrolistLibrary.Song("v2", "Ashes in the Snow", mono, null, null, null, liked = false),
                    MetrolistLibrary.Song("v3", "Halcyon", mono, null, null, null, liked = false),
                ),
                playlists = listOf(MetrolistLibrary.Playlist("p1", "Writing", "PL1", listOf("v3", "v1", "v3"))),
            ),
        )
        songs = listOf("v1", "v2", "v3").map { id -> dao.tracks().single { it.videoId == id }.id }
        writing = dao.playlists().single().id
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    private val before get() = CollectionState("Writing", listOf(songs[2], songs[0], songs[2]))

    private suspend fun state() = Triple(
        dao.playlists().map { dao.collection(it.id) },
        dao.tags(),
        dao.tracks().filter { it.liked }.map { it.id },
    )

    @Test
    fun appliesAndUndoesAndAppliesAgain() = runBlocking {
        val untouched = state()
        val changes = ChangeSet(
            collections = listOf(
                CollectionChange(writing, before, CollectionState("Focus", listOf(songs[1], songs[0]))),
                CollectionChange(null, null, CollectionState("New", listOf(songs[2]))),
            ),
            addedTags = listOf(TagRow(songs[0], TagKind.GENRE, "post-rock", Origin.USER)),
            // The first song has its heart already, so an undo must not take it away.
            saved = listOf(songs[0], songs[1]),
        )
        val done = dao.apply(changes)
        val applied = state()
        assertEquals(listOf(CollectionState("Focus", listOf(songs[1], songs[0])), CollectionState("New", listOf(songs[2]))), applied.first)
        assertEquals(changes.addedTags, applied.second)
        assertEquals(listOf(songs[0], songs[1]), applied.third)
        assertEquals(listOf(songs[1]), done.saved)

        dao.apply(done.inverse())
        assertEquals(untouched, state())

        dao.apply(done.again())
        assertEquals(applied, state())
    }

    @Test
    fun aCollectionThatChangedSinceStopsEverything() = runBlocking {
        dao.rename(writing, "Renamed by hand")
        val untouched = state()
        val changes = ChangeSet(
            // The new collection is written first and has to be taken back.
            collections = listOf(
                CollectionChange(null, null, CollectionState("New", listOf(songs[1]))),
                CollectionChange(writing, before, before.copy(name = "Focus")),
            ),
            saved = listOf(songs[1]),
        )
        val stopped = try {
            dao.apply(changes)
            false
        } catch (_: LibraryChangedException) {
            true
        }
        assertTrue(stopped)
        assertEquals(untouched, state())
    }

    @Test
    fun aTagThatIsThereAlreadyIsNotPartOfTheUndo() = runBlocking {
        val tag = TagRow(songs[0], TagKind.GENRE, "post-rock", Origin.USER)
        dao.apply(ChangeSet(addedTags = listOf(tag)))
        val again = dao.apply(ChangeSet(addedTags = listOf(tag)))
        assertTrue(again.isEmpty)
        assertEquals(listOf(tag), dao.tags())
    }
}

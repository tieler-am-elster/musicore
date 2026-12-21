package com.vldrzh.musicore.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vldrzh.musicore.metrolist.MetrolistLibrary
import com.vldrzh.musicore.ui.TagDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryDaoTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "library-test.db"
    private lateinit var db: MusicDatabase
    private lateinit var dao: LibraryDao

    @Before
    fun setUp() = runBlocking {
        context.deleteDatabase(name)
        db = MusicDatabase.open(context, name)
        dao = db.libraryDao()
        val mono = MetrolistLibrary.Artist("Mono", "UC1")
        val eno = MetrolistLibrary.Artist("Brian Eno", null)
        val wind = MetrolistLibrary.Album("MPRE1", "Hymn to the Immortal Wind", 2009, mono)
        db.importDao().importLibrary(
            MetrolistLibrary(
                songs = listOf(
                    MetrolistLibrary.Song("v1", "Pure as Snow", mono, wind, 3, null, liked = true),
                    MetrolistLibrary.Song("v2", "Ashes in the Snow", mono, wind, 1, null, liked = false),
                    MetrolistLibrary.Song("v3", "1/1", eno, null, null, null, liked = false),
                ),
                playlists = listOf(
                    MetrolistLibrary.Playlist("p1", "Writing", "PL1", listOf("v3", "v1", "v3")),
                    MetrolistLibrary.Playlist("p2", "Empty", null, emptyList()),
                ),
            ),
        )
        Unit
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun groupsCountTheirSongs() = runBlocking {
        assertEquals(listOf("Empty" to 0, "Writing" to 3), dao.playlists().first().map { it.name to it.songs })
        assertEquals(listOf("Mono" to 2, "Brian Eno" to 1), dao.artists().first().map { it.name to it.songs })
        assertEquals(listOf("UC1", null), dao.artists().first().map { it.youtubeId })
    }

    @Test
    fun groupsTakeTheirCoverFromASongWithAnAlbum() = runBlocking {
        // Writing starts with v3, which has no album.
        assertEquals(listOf("Empty" to null, "Writing" to "v1"), dao.playlists().first().map { it.name to it.coverId })
        assertEquals(listOf("Mono" to "v1", "Brian Eno" to "v3"), dao.artists().first().map { it.name to it.coverId })
    }

    @Test
    fun playlistKeepsItsOrderAndRepeats() = runBlocking {
        val id = dao.playlists().first().single { it.name == "Writing" }.id
        assertEquals(listOf("1/1", "Pure as Snow", "1/1"), dao.playlistSongs(id).first().map { it.title })
    }

    @Test
    fun artistSongsFollowTheAlbum() = runBlocking {
        val id = dao.artists().first().first().id
        assertEquals(listOf("Ashes in the Snow", "Pure as Snow"), dao.artistSongs(id).first().map { it.title })
    }

    @Test
    fun editingTagsKeepsTheOriginOfTheOthers() = runBlocking {
        val id = dao.songs().first().first().id
        val before = listOf(SongTag("genre", "ambient", Origin.AI), SongTag("mood", "calm", Origin.AI))
        dao.setTags(id, before)

        dao.setTags(id, TagDraft(before).copy(genreInput = "Drone", moods = emptyList()).toTags(before))
        assertEquals(listOf(SongTag("genre", "ambient", Origin.AI), SongTag("genre", "drone", Origin.USER)), dao.songTags(id))
        assertEquals(emptyList<LibraryGroup>(), dao.tags(TagKind.MOOD).first())

        dao.setTags(id, before)
        assertEquals(before, dao.songTags(id))
        dao.setTags(999, before) // No such song.
        assertEquals(1, dao.tags(TagKind.MOOD).first().single().songs)
    }

    @Test
    fun savingAndRemovingChangesOnlyTheGivenSongs() = runBlocking {
        val saved = dao.savedSongs().first().single()
        assertEquals("Hymn to the Immortal Wind", saved.album)

        val eno = dao.artistSongs(dao.artists().first().last().id).first().single()
        dao.setLiked(listOf(eno.id), true)
        assertEquals(listOf("1/1", "Pure as Snow"), dao.savedSongs().first().map { it.title })

        dao.setLiked(listOf(saved.id), false)
        assertEquals(listOf("1/1"), dao.savedSongs().first().map { it.title })
    }

    @Test
    fun searchFindsSongsByTitleArtistAndAlbum() = runBlocking {
        val songs = dao.songs().first()
        fun found(query: String) = songs.filter { it.matches(query) }.map { it.title }
        assertEquals(listOf("1/1", "Ashes in the Snow", "Pure as Snow"), songs.map { it.title })
        assertEquals(listOf("Ashes in the Snow", "Pure as Snow"), found("SNOW"))
        assertEquals(listOf("Pure as Snow"), found("pure immortal mono"))
        assertEquals(listOf("1/1"), found("eno"))
        assertEquals(emptyList<String>(), found("eno snow"))
    }

    @Test
    fun sortedSongsShowUpUnderTheirTags() = runBlocking {
        val songs = db.sortDao().unsorted().associateBy { it.title }
        val sort = SongSort(listOf("Post-rock"), listOf("Focus", "Calm"), 2, 2, 3, 2, 4, "", true)
        db.sortDao().save(mapOf(songs.getValue("Pure as Snow").id to sort, songs.getValue("1/1").id to sort.copy(genres = listOf("Ambient"))), "test/model")

        assertEquals(setOf("Focus" to 2, "Calm" to 2), dao.tags(TagKind.MOOD).first().map { it.name to it.songs }.toSet())
        val postRock = dao.tags(TagKind.GENRE).first().single { it.name == "Post-rock" }
        assertEquals(listOf("Pure as Snow"), dao.tagSongs(postRock.id).first().map { it.title })
    }
}

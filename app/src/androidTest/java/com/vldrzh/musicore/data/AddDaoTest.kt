package com.vldrzh.musicore.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vldrzh.musicore.ui.SongDraft
import com.vldrzh.musicore.ui.TagDraft
import com.vldrzh.musicore.youtube.FoundSong
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddDaoTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "add-test.db"
    private lateinit var db: MusicDatabase
    private lateinit var dao: AddDao

    private val song = FoundSong("v1", "Pure as Snow", "Mono", "UC1", "Hymn to the Immortal Wind", "MPRE1", 2009, 686_000)

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        db = MusicDatabase.open(context, name)
        dao = db.addDao()
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun addsTheSongWithTheUsersTags() = runBlocking {
        val id = dao.add(song, listOf("post-rock"), listOf("epic", "melancholic"), liked = true)!!
        val saved = db.libraryDao().savedSongs().first().single()
        assertEquals(listOf("Pure as Snow", "Mono", "Hymn to the Immortal Wind"), listOf(saved.title, saved.artist, saved.album))
        assertEquals(listOf("post-rock", "epic", "melancholic"), db.sortDao().tags(id).map { it.name })
        assertEquals(listOf("post-rock" to 1), db.libraryDao().tags(TagKind.GENRE).first().map { it.name to it.songs })
        assertEquals(listOf("post-rock"), dao.genres().first())
        assertEquals(2009, db.sortDao().unsorted().single().year)
    }

    @Test
    fun aKnownSongStaysAsItIs() = runBlocking {
        val id = dao.add(song, listOf("post-rock"), emptyList(), liked = true)!!
        assertNull(dao.add(song.copy(title = "Other"), listOf("jazz"), emptyList(), liked = false))
        assertEquals("Pure as Snow", db.libraryDao().savedSongs().first().single().title)
        assertEquals(listOf("post-rock"), db.sortDao().tags(id).map { it.name })
    }

    @Test
    fun reusesArtistsAndAlbums() = runBlocking {
        dao.add(song.copy(channelId = null, albumId = null), emptyList(), emptyList(), liked = false)
        dao.add(song.copy(videoId = "v2"), emptyList(), emptyList(), liked = false)
        dao.add(song.copy(videoId = "v3", artist = "mono", channelId = null, albumId = null), emptyList(), emptyList(), liked = false)
        assertEquals(listOf(Triple("Mono", 3, "UC1")), db.libraryDao().artists().first().map { Triple(it.name, it.songs, it.youtubeId) })
        assertEquals(1, db.importDao().albums().size)
    }

    @Test
    fun artistsWithTheSameNameButOtherChannelsStayApart() = runBlocking {
        dao.add(song, emptyList(), emptyList(), liked = false)
        dao.add(song.copy(videoId = "v2", channelId = "UC2", album = null, albumId = null), emptyList(), emptyList(), liked = false)
        assertEquals(setOf("UC1", "UC2"), db.libraryDao().artists().first().map { it.youtubeId }.toSet())
    }

    @Test
    fun removingTakesTheTagsAlong() = runBlocking {
        val id = dao.add(song, listOf("post-rock"), listOf("epic"), liked = true)!!
        dao.remove(id)
        assertEquals(emptyList<String>(), dao.videoIds().first())
        assertEquals(emptyList<LibraryGroup>(), db.libraryDao().tags(TagKind.MOOD).first())
        assertEquals(emptyList<LibraryGroup>(), db.libraryDao().artists().first())
    }

    @Test
    fun changedNamesDropTheIdsOfTheOldOnes() {
        assertEquals(song, SongDraft(song).toSong("v1"))
        val album = SongDraft(song).copy(album = "Live").toSong("v1")
        assertEquals(listOf("UC1", null, null), listOf(album.channelId, album.albumId, album.year))
        val artist = SongDraft(song).copy(artist = "Other").toSong("v1")
        assertEquals(listOf(null, null), listOf(artist.channelId, artist.albumId))
        assertNull(SongDraft(song).copy(album = " ").toSong("v1").album)
        val typed = TagDraft(genres = listOf("jazz"), genreInput = " Post-Rock, jazz,").withTypedGenres()
        assertEquals(listOf("jazz", "post-rock") to "", typed.genres to typed.genreInput)
    }
}

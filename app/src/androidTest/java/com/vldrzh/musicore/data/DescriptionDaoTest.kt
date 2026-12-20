package com.vldrzh.musicore.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DescriptionDaoTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "descriptions-test.db"
    private lateinit var db: MusicDatabase
    private lateinit var artist: Subject
    private lateinit var playlist: Subject

    @Before
    fun setUp() = runBlocking {
        context.deleteDatabase(name)
        db = MusicDatabase.open(context, name)
        val artistId = db.musicDao().insert(Artist(name = "Artist"))
        val albumId = db.musicDao().insert(Album(title = "Album", artistId = artistId))
        val trackId = db.musicDao().insert(Track(videoId = "v1", title = "Song", artistId = artistId, albumId = albumId))
        val playlistId = db.importDao().insert(Playlist(name = "List", metrolistId = "m1"))
        db.importDao().insert(listOf(PlaylistTrack(playlistId, 0, trackId)))
        db.libraryDao().setTags(trackId, listOf(SongTag(TagKind.GENRE, "post-rock", Origin.AI), SongTag(TagKind.MOOD, "calm", Origin.AI)))
        artist = Subject(SubjectKind.ARTIST, artistId)
        playlist = Subject(SubjectKind.PLAYLIST, playlistId)
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    private val dao get() = db.descriptionDao()

    @Test
    fun everythingWithSongsIsMissingAtFirst() = runBlocking {
        val missing = dao.missing()
        assertEquals(setOf(SubjectKind.ARTIST, SubjectKind.PLAYLIST, SubjectKind.GENRE, SubjectKind.MOOD), missing.map { it.subject.kind }.toSet())
        val artistItem = missing.single { it.subject == artist }
        assertEquals(listOf("Album", "post-rock"), artistItem.related)
        assertEquals(listOf("Artist"), missing.single { it.subject == playlist }.related)
    }

    @Test
    fun aiTextIsSavedAndShownInTheLibrary() = runBlocking {
        dao.saveAi(mapOf(artist to "A band.", playlist to "A list."))
        val shown = db.libraryDao().artists().first().single()
        assertEquals("A band.", shown.description)
        assertEquals(Origin.AI, shown.descriptionOrigin)
        assertEquals("A list.", db.libraryDao().playlists().first().single().description)
        assertEquals(setOf(SubjectKind.GENRE, SubjectKind.MOOD), dao.missing().map { it.subject.kind }.toSet())
    }

    @Test
    fun aHandEditLocksTheTextAgainstTheAi() = runBlocking {
        dao.saveAi(mapOf(artist to "AI text."))
        dao.saveUser(artist, "  My text.  ")
        dao.saveAi(mapOf(artist to "Newer AI text."))
        val shown = db.libraryDao().artists().first().single()
        assertEquals("My text.", shown.description)
        assertEquals(Origin.USER, shown.descriptionOrigin)
    }

    @Test
    fun lockingAndUnlockingChangesOnlyTheOrigin() = runBlocking {
        dao.saveAi(mapOf(playlist to "AI text."))
        dao.setLocked(playlist, true)
        dao.saveAi(mapOf(playlist to "Ignored."))
        assertEquals("AI text.", db.libraryDao().playlists().first().single().description)
        dao.setLocked(playlist, false)
        dao.saveAi(mapOf(playlist to "Replaced."))
        val shown = db.libraryDao().playlists().first().single()
        assertEquals("Replaced.", shown.description)
        assertEquals(Origin.AI, shown.descriptionOrigin)
    }

    @Test
    fun lockingNothingDoesNothing() = runBlocking {
        dao.setLocked(artist, true)
        assertNull(db.libraryDao().artists().first().single().descriptionOrigin)
    }

    @Test
    fun clearingTheTextOfAUserDescriptionFreesIt() = runBlocking {
        dao.saveUser(artist, "Mine.")
        dao.saveUser(artist, "  ")
        val shown = db.libraryDao().artists().first().single()
        assertNull(shown.description)
        assertNull(shown.descriptionOrigin)
    }

    @Test
    fun genresAndMoodsAreDescribedApart() = runBlocking {
        val tags = dao.missing().filter { it.subject.kind == SubjectKind.GENRE || it.subject.kind == SubjectKind.MOOD }
        val genre = tags.single { it.subject.kind == SubjectKind.GENRE }
        dao.saveAi(mapOf(genre.subject to "Slow builds."))
        assertEquals("Slow builds.", db.libraryDao().tags(TagKind.GENRE).first().single().description)
        assertNull(db.libraryDao().tags(TagKind.MOOD).first().single().description)
        assertEquals("post-rock", dao.describe(genre.subject)?.name)
    }
}

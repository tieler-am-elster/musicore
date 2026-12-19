package com.vldrzh.musicore.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MusicDatabaseTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test.db"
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

    @Test
    fun tracksSurviveReopening() = runBlocking {
        val artist = db.musicDao().insert(Artist(name = "Artist"))
        val album = db.musicDao().insert(Album(title = "Album", artistId = artist, year = 2006))
        val id = db.musicDao().insert(Track(videoId = "v1", title = "Song", artistId = artist, albumId = album, trackNumber = 1))

        db.close()
        db = MusicDatabase.open(context, name)

        val expected = Track(id = id, videoId = "v1", title = "Song", artistId = artist, albumId = album, trackNumber = 1)
        assertEquals(listOf(expected), db.musicDao().tracks().first())
    }

    @Test
    fun deletingAnAlbumKeepsItsTracks() = runBlocking {
        val artist = db.musicDao().insert(Artist(name = "Artist"))
        val album = db.musicDao().insert(Album(title = "Album", artistId = artist))
        db.musicDao().insert(Track(videoId = "v1", title = "Song", artistId = artist, albumId = album))

        db.musicDao().deleteAlbum(album)

        assertEquals(listOf(null), db.musicDao().tracks().first().map { it.albumId })
    }

    @Test
    fun trackNeedsAnExistingArtist() {
        val result = runCatching { runBlocking { db.musicDao().insert(Track(videoId = "v1", title = "Song", artistId = 99)) } }
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("FOREIGN KEY"))
    }

    @Test
    fun sameYouTubeSongCannotBeAddedTwice() = runBlocking {
        val artist = db.musicDao().insert(Artist(name = "Artist"))
        db.musicDao().insert(Track(videoId = "v1", title = "Song", artistId = artist))

        val result = runCatching { db.musicDao().insert(Track(videoId = "v1", title = "Song again", artistId = artist)) }

        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("UNIQUE"))
    }
}

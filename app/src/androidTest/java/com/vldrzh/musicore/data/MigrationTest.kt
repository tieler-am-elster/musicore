package com.vldrzh.musicore.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Builds old version-3 databases by hand, opens them with the current schema and checks the data survives. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "migration-test.db"

    @Before
    fun setUp() { context.deleteDatabase(name) }

    @After
    fun tearDown() { context.deleteDatabase(name) }

    private fun createOldDatabase(extraArtist: String, extraPlaylist: String, extraTag: String, withBlockedTags: Boolean) {
        val db = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null)
        db.execSQL("CREATE TABLE artists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, channelId TEXT$extraArtist)")
        db.execSQL("CREATE UNIQUE INDEX index_artists_channelId ON artists (channelId)")
        db.execSQL("CREATE INDEX index_artists_name ON artists (name)")
        db.execSQL("CREATE TABLE albums (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, artistId INTEGER NOT NULL, year INTEGER, browseId TEXT, FOREIGN KEY(artistId) REFERENCES artists(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX index_albums_artistId ON albums (artistId)")
        db.execSQL("CREATE UNIQUE INDEX index_albums_browseId ON albums (browseId)")
        db.execSQL("CREATE TABLE tracks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, videoId TEXT NOT NULL, title TEXT NOT NULL, artistId INTEGER NOT NULL, albumId INTEGER, trackNumber INTEGER, durationMs INTEGER, liked INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(artistId) REFERENCES artists(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(albumId) REFERENCES albums(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, metrolistId TEXT NOT NULL, youtubeId TEXT$extraPlaylist)")
        db.execSQL("CREATE UNIQUE INDEX index_playlists_metrolistId ON playlists (metrolistId)")
        db.execSQL("CREATE TABLE tags (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, kind TEXT NOT NULL, name TEXT NOT NULL$extraTag)")
        db.execSQL("CREATE UNIQUE INDEX index_tags_kind_name ON tags (kind, name)")
        db.execSQL("CREATE TABLE track_profiles (trackId INTEGER NOT NULL, energy INTEGER NOT NULL, tempo INTEGER NOT NULL, complexity INTEGER NOT NULL, variation INTEGER NOT NULL, density INTEGER NOT NULL, description TEXT NOT NULL, certain INTEGER NOT NULL, origin TEXT NOT NULL, PRIMARY KEY(trackId), FOREIGN KEY(trackId) REFERENCES tracks(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        if (withBlockedTags) db.execSQL("CREATE TABLE blocked_tags (kind TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY(kind, name))")
        db.execSQL("INSERT INTO artists (id, name, channelId) VALUES (1, 'Artist', 'c1')")
        db.execSQL("INSERT INTO playlists (id, name, metrolistId) VALUES (1, 'List', 'm1')")
        db.execSQL("INSERT INTO tags (id, kind, name) VALUES (1, 'genre', 'Jazz')")
        db.version = 3
        db.close()
    }

    private fun openAndCheck() {
        runBlocking {
            val db = MusicDatabase.open(context, name)
            try {
                // Inserting through the DAO opens the database, which runs and validates the migration.
                db.musicDao().insert(Artist(name = "New", description = "d", descriptionOrigin = "ai"))
            } finally {
                db.close()
            }
        }
        val raw = android.database.sqlite.SQLiteDatabase.openDatabase(
            context.getDatabasePath(name).path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY,
        )
        try {
            assertEquals(7, raw.version)
            for ((table, expected) in listOf("artists" to "Artist", "playlists" to "List", "tags" to "Jazz")) {
                raw.rawQuery("SELECT name FROM $table WHERE id = 1", null).use {
                    it.moveToFirst()
                    assertEquals(expected, it.getString(0))
                }
            }
        } finally {
            raw.close()
        }
    }

    @Test
    fun collectionsShapeOfVersion3Upgrades() {
        createOldDatabase("", ", locked INTEGER NOT NULL DEFAULT 0", "", withBlockedTags = true)
        openAndCheck()
    }

    @Test
    fun descriptionsShapeOfVersion3Upgrades() {
        val desc = ", description TEXT, descriptionOrigin TEXT"
        createOldDatabase(desc, desc, desc, withBlockedTags = false)
        openAndCheck()
    }
}

package com.vldrzh.musicore.metrolist

import android.content.Context
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vldrzh.musicore.data.ImportResult
import com.vldrzh.musicore.data.MusicDatabase
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MetrolistImportTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "import-test.db"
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

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
            }
        }
    }.toByteArray()

    /** The columns of Metrolist's song.db (version 72) that the reader uses. */
    private fun backup(vararg extraSql: String): ByteArray {
        val file = File.createTempFile("fixture", ".db", context.cacheDir).also { it.delete() }
        val connection = BundledSQLiteDriver().open(file.path)
        val sql = listOf(
            "CREATE TABLE song (id TEXT PRIMARY KEY, title TEXT, duration INTEGER, albumId TEXT, albumName TEXT, liked INTEGER, inLibrary INTEGER, isLocal INTEGER, isEpisode INTEGER)",
            "CREATE TABLE artist (id TEXT PRIMARY KEY, name TEXT)",
            "CREATE TABLE album (id TEXT PRIMARY KEY, title TEXT, year INTEGER)",
            "CREATE TABLE song_artist_map (songId TEXT, artistId TEXT, position INTEGER)",
            "CREATE TABLE album_artist_map (albumId TEXT, artistId TEXT, \"order\" INTEGER)",
            "CREATE TABLE song_album_map (songId TEXT, albumId TEXT, \"index\" INTEGER)",
            "CREATE TABLE playlist (id TEXT PRIMARY KEY, name TEXT, browseId TEXT, bookmarkedAt INTEGER)",
            "CREATE TABLE playlist_song_map (playlistId TEXT, songId TEXT, position INTEGER)",
            "INSERT INTO artist VALUES ('UCa', 'Band'), ('UCb', 'Guest'), ('LAx', 'No Channel')",
            "INSERT INTO album VALUES ('MPa', 'Record', 2006)",
            "INSERT INTO album_artist_map VALUES ('MPa', 'UCa', 0)",
            """INSERT INTO song VALUES
                ('liked', 'Liked', 312, 'MPa', 'Record', 1, NULL, 0, 0),
                ('saved', 'Saved', -1, NULL, NULL, 0, 5, 0, 0),
                ('listed', 'Listed', 60, 'MPb', 'Name only', 0, NULL, 0, 0),
                ('seen', 'Only seen', 60, NULL, NULL, 0, NULL, 0, 0),
                ('browsed', 'In an unsaved playlist', 60, NULL, NULL, 0, NULL, 0, 0),
                ('file', 'Local file', 60, NULL, NULL, 1, NULL, 1, 0),
                ('podcast', 'Episode', 60, NULL, NULL, 1, NULL, 0, 1)""",
            "INSERT INTO song_artist_map SELECT id, 'UCa', 0 FROM song WHERE id <> 'saved'",
            "INSERT INTO song_artist_map VALUES ('liked', 'UCb', 1), ('saved', 'LAx', 0)",
            "INSERT INTO song_album_map VALUES ('liked', 'MPa', 2)",
            "INSERT INTO playlist VALUES ('LP1', 'Mine', 'PL1', 5), ('LP2', 'Browsed', 'PL2', NULL), ('LP3', 'Empty', NULL, 5)",
            "INSERT INTO playlist_song_map VALUES ('LP1', 'liked', 1), ('LP1', 'listed', 0), ('LP2', 'browsed', 0)",
        )
        (sql + extraSql).forEach { connection.execSQL(it) }
        connection.close()
        return zip("settings.json" to "{}".toByteArray(), "song.db" to file.readBytes()).also { file.delete() }
    }

    private fun import(zip: ByteArray): ImportResult =
        runBlocking { db.importDao().importLibrary(MetrolistBackupReader(context.cacheDir).read(zip.inputStream())) }

    @Test
    fun importsOnlyTheUsersOwnSongs() = runBlocking {
        assertEquals(ImportResult(newTracks = 3, knownTracks = 0, playlists = 1), import(backup()))
        assertEquals(setOf("liked", "saved", "listed"), db.importDao().tracks().map { it.videoId }.toSet())
    }

    @Test
    fun keepsSongDetails() = runBlocking {
        import(backup())
        val tracks = db.importDao().tracks().associateBy { it.videoId }
        val artists = db.importDao().artists().associateBy { it.id }
        val albums = db.importDao().albums().associateBy { it.id }

        val liked = tracks.getValue("liked")
        assertEquals(312_000L, liked.durationMs)
        assertEquals(3, liked.trackNumber)
        assertEquals(true, liked.liked)
        assertEquals("UCa", artists.getValue(liked.artistId).channelId)
        assertEquals(2006, albums.getValue(liked.albumId!!).year)

        val saved = tracks.getValue("saved")
        assertNull(saved.durationMs)
        assertNull(saved.albumId)
        assertNull(artists.getValue(saved.artistId).channelId)
        assertEquals("No Channel", artists.getValue(saved.artistId).name)

        assertEquals("Name only", albums.getValue(tracks.getValue("listed").albumId!!).title)
    }

    @Test
    fun keepsPlaylistOrder() = runBlocking {
        import(backup())
        val playlist = db.importDao().playlists().single()
        assertEquals("Mine", playlist.name)
        assertEquals(listOf("listed", "liked"), db.importDao().playlistTracks(playlist.id).map { it.videoId })
    }

    @Test
    fun newerBackupAddsOnlyWhatIsNew() = runBlocking {
        import(backup())
        val artistsBefore = db.importDao().artists().size

        val newer = backup(
            "UPDATE song SET liked = 1 WHERE id = 'seen'",
            "UPDATE song SET liked = 1 WHERE id = 'listed'",
            "UPDATE playlist SET name = 'Renamed' WHERE id = 'LP1'",
            "INSERT INTO playlist_song_map VALUES ('LP1', 'seen', 2)",
        )

        assertEquals(ImportResult(newTracks = 1, knownTracks = 3, playlists = 1), import(newer))
        assertEquals(artistsBefore, db.importDao().artists().size)
        assertEquals(true, db.importDao().tracks().single { it.videoId == "listed" }.liked)
        val playlist = db.importDao().playlists().single()
        assertEquals("Renamed", playlist.name)
        assertEquals(listOf("listed", "liked", "seen"), db.importDao().playlistTracks(playlist.id).map { it.videoId })
    }

    @Test
    fun rejectsFilesThatAreNotBackups() {
        val notDatabase = zip("song.db" to ByteArray(5000) { 7 })
        for (bad in listOf("not a zip".toByteArray(), zip("a.txt" to byteArrayOf(1)), notDatabase)) {
            assertThrows(InvalidBackupException::class.java) { import(bad) }
        }
        assertEquals(0, runBlocking { db.importDao().tracks().size })
        assertEquals(emptyList<String>(), context.cacheDir.list().orEmpty().filter { it.startsWith("metrolist") })
    }
}

package com.vldrzh.musicore.metrolist

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import java.io.File
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

class InvalidBackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Reads the user's library out of a Metrolist backup zip. Only the zip's song.db is opened. */
class MetrolistBackupReader(private val tempDir: File) {

    fun read(zip: InputStream): MetrolistLibrary {
        val file = File.createTempFile("metrolist", ".db", tempDir)
        try {
            extractDatabase(zip, file)
            val connection = BundledSQLiteDriver().open(file.path, SQLITE_OPEN_READONLY)
            try {
                return MetrolistLibrary(connection.songs(), connection.playlists())
            } finally {
                connection.close()
            }
        } catch (e: SQLiteException) {
            throw InvalidBackupException("This backup's database isn't in a format Musicore can read.", e)
        } finally {
            file.delete()
        }
    }

    private fun extractDatabase(zip: InputStream, target: File) {
        try {
            ZipInputStream(zip).use { entries ->
                while (true) {
                    val entry = entries.nextEntry ?: break
                    if (entry.name == "song.db") {
                        target.outputStream().use { entries.copyTo(it) }
                        return
                    }
                }
            }
        } catch (e: ZipException) {
            throw InvalidBackupException("This zip file is damaged.", e)
        }
        throw InvalidBackupException("This isn't a Metrolist backup: it has no song database inside.")
    }

    private fun SQLiteConnection.songs(): List<MetrolistLibrary.Song> = query(
        """
        SELECT s.id, s.title, s.duration, s.liked, ar.id, ar.name,
               s.albumId, COALESCE(al.title, s.albumName), al.year, sam."index", aa.id, aa.name
        FROM song s
        JOIN artist ar ON ar.id = (
            SELECT artistId FROM song_artist_map WHERE songId = s.id ORDER BY position LIMIT 1)
        LEFT JOIN album al ON al.id = s.albumId
        LEFT JOIN song_album_map sam ON sam.songId = s.id AND sam.albumId = s.albumId
        LEFT JOIN artist aa ON aa.id = (
            SELECT artistId FROM album_artist_map WHERE albumId = s.albumId ORDER BY "order" LIMIT 1)
        WHERE $IN_LIBRARY
        ORDER BY s.rowid
        """,
    ) { row ->
        val artist = row.artist(4)
        val albumId = row.textOrNull(6)
        val albumTitle = row.textOrNull(7)
        MetrolistLibrary.Song(
            videoId = row.getText(0),
            title = row.getText(1),
            artist = artist,
            album = if (albumId == null || albumTitle == null) null else MetrolistLibrary.Album(
                browseId = albumId,
                title = albumTitle,
                year = row.longOrNull(8)?.toInt(),
                artist = if (row.isNull(10)) artist else row.artist(10),
            ),
            trackNumber = row.longOrNull(9)?.let { it.toInt() + 1 },
            // Metrolist stores seconds, and -1 when it doesn't know.
            durationMs = row.getLong(2).takeIf { it > 0 }?.times(1000),
            liked = row.getLong(3) != 0L,
        )
    }

    private fun SQLiteConnection.playlists(): List<MetrolistLibrary.Playlist> {
        val videoIds = query(
            """
            SELECT m.playlistId, m.songId FROM playlist_song_map m JOIN song s ON s.id = m.songId
            WHERE $IN_LIBRARY ORDER BY m.playlistId, m.position
            """,
        ) { it.getText(0) to it.getText(1) }.groupBy({ it.first }, { it.second })

        return query("SELECT id, name, browseId FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY rowid") {
            MetrolistLibrary.Playlist(it.getText(0), it.getText(1), it.textOrNull(2), videoIds[it.getText(0)].orEmpty())
        }.filter { it.videoIds.isNotEmpty() }
    }

    private fun SQLiteStatement.artist(column: Int): MetrolistLibrary.Artist {
        val id = getText(column)
        // "LA" IDs are made up by Metrolist for artists without a YouTube channel.
        return MetrolistLibrary.Artist(name = getText(column + 1), channelId = id.takeUnless { it.startsWith("LA") })
    }

    private fun <T> SQLiteConnection.query(sql: String, map: (SQLiteStatement) -> T): List<T> {
        val statement = prepare(sql)
        try {
            return buildList { while (statement.step()) add(map(statement)) }
        } finally {
            statement.close()
        }
    }

    private fun SQLiteStatement.textOrNull(column: Int) = if (isNull(column)) null else getText(column)

    private fun SQLiteStatement.longOrNull(column: Int) = if (isNull(column)) null else getLong(column)

    private companion object {
        /**
         * Metrolist also keeps songs it merely came across, including those of playlists that were
         * opened but never saved. Only liked, saved and saved-playlist songs are the user's.
         */
        const val IN_LIBRARY = """
            s.isLocal = 0 AND s.isEpisode = 0 AND (s.liked = 1 OR s.inLibrary IS NOT NULL OR s.id IN (
                SELECT pm.songId FROM playlist_song_map pm JOIN playlist p ON p.id = pm.playlistId
                WHERE p.bookmarkedAt IS NOT NULL))
        """
    }
}

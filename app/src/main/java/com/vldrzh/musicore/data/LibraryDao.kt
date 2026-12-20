package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

/** A playlist, artist, mood or genre, as the library shows it. */
data class LibraryGroup(
    val id: Long,
    val name: String,
    val songs: Int,
    /** YouTube Music playlist or channel ID, if it has one. */
    val youtubeId: String?,
    /** The video ID of the song whose cover stands for the group: one with an album if there is any, as the others have video stills. */
    val coverId: String?,
    /** What the AI or the user wrote about it; null if nobody has. */
    val description: String? = null,
    /** [Origin] of [description]. */
    val descriptionOrigin: String? = null,
)

data class LibrarySong(
    val id: Long,
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val liked: Boolean,
) {
    /** True when every word of [query] is in the title, artist or album. */
    fun matches(query: String): Boolean = query.split(' ').all { word ->
        title.contains(word, ignoreCase = true) || artist.contains(word, ignoreCase = true) || album?.contains(word, ignoreCase = true) == true
    }
}

/** A genre or mood of one song. */
data class SongTag(val kind: String, val name: String, val origin: String)

@Dao
interface LibraryDao {
    @Query(
        """SELECT p.id, p.name, COUNT(pt.trackId) AS songs, p.youtubeId,
        (SELECT t.videoId FROM playlist_tracks c JOIN tracks t ON t.id = c.trackId WHERE c.playlistId = p.id
        ORDER BY t.albumId IS NULL, c.position LIMIT 1) AS coverId, p.description, p.descriptionOrigin FROM playlists p
        LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id GROUP BY p.id ORDER BY p.name COLLATE NOCASE""",
    )
    fun playlists(): Flow<List<LibraryGroup>>

    /** Artists with at least one song, the most collected first. */
    @Query(
        """SELECT a.id, a.name, COUNT(*) AS songs, a.channelId AS youtubeId,
        (SELECT c.videoId FROM tracks c WHERE c.artistId = a.id ORDER BY c.albumId IS NULL, c.liked DESC, c.id LIMIT 1) AS coverId, a.description, a.descriptionOrigin
        FROM artists a
        JOIN tracks t ON t.artistId = a.id GROUP BY a.id ORDER BY songs DESC, a.name COLLATE NOCASE""",
    )
    fun artists(): Flow<List<LibraryGroup>>

    @Query(
        """SELECT t.id, t.videoId, t.title, ar.name AS artist, al.title AS album, t.liked FROM playlist_tracks pt
        JOIN tracks t ON t.id = pt.trackId JOIN artists ar ON ar.id = t.artistId LEFT JOIN albums al ON al.id = t.albumId
        WHERE pt.playlistId = :id ORDER BY pt.position""",
    )
    fun playlistSongs(id: Long): Flow<List<LibrarySong>>

    @Query(
        """SELECT t.id, t.videoId, t.title, ar.name AS artist, al.title AS album, t.liked FROM tracks t
        JOIN artists ar ON ar.id = t.artistId LEFT JOIN albums al ON al.id = t.albumId
        WHERE t.artistId = :id ORDER BY al.year, al.title COLLATE NOCASE, t.trackNumber, t.title COLLATE NOCASE""",
    )
    fun artistSongs(id: Long): Flow<List<LibrarySong>>

    /** The whole library. Search filters it in Kotlin, because SQLite ignores case only for English letters. */
    @Query(
        """SELECT t.id, t.videoId, t.title, ar.name AS artist, al.title AS album, t.liked FROM tracks t
        JOIN artists ar ON ar.id = t.artistId LEFT JOIN albums al ON al.id = t.albumId ORDER BY t.title COLLATE NOCASE""",
    )
    fun songs(): Flow<List<LibrarySong>>

    @Query(
        """SELECT t.id, t.videoId, t.title, ar.name AS artist, al.title AS album, t.liked FROM tracks t
        JOIN artists ar ON ar.id = t.artistId LEFT JOIN albums al ON al.id = t.albumId
        WHERE t.liked ORDER BY t.title COLLATE NOCASE""",
    )
    fun savedSongs(): Flow<List<LibrarySong>>

    /** Moods or genres, as [TagKind] names them, the most used first. */
    @Query(
        """SELECT g.id, g.name, COUNT(*) AS songs, NULL AS youtubeId,
        (SELECT t.videoId FROM track_tags c JOIN tracks t ON t.id = c.trackId WHERE c.tagId = g.id
        ORDER BY t.albumId IS NULL, t.liked DESC, t.id LIMIT 1) AS coverId, g.description, g.descriptionOrigin FROM tags g
        JOIN track_tags tt ON tt.tagId = g.id WHERE g.kind = :kind GROUP BY g.id ORDER BY songs DESC, g.name COLLATE NOCASE""",
    )
    fun tags(kind: String): Flow<List<LibraryGroup>>

    @Query(
        """SELECT t.id, t.videoId, t.title, ar.name AS artist, al.title AS album, t.liked FROM track_tags tt
        JOIN tracks t ON t.id = tt.trackId JOIN artists ar ON ar.id = t.artistId LEFT JOIN albums al ON al.id = t.albumId
        WHERE tt.tagId = :id ORDER BY ar.name COLLATE NOCASE, al.title COLLATE NOCASE, t.trackNumber, t.title COLLATE NOCASE""",
    )
    fun tagSongs(id: Long): Flow<List<LibrarySong>>

    @Query(
        """SELECT g.kind, g.name, tt.origin FROM track_tags tt JOIN tags g ON g.id = tt.tagId
        WHERE tt.trackId = :trackId ORDER BY tt.rowid""",
    )
    suspend fun songTags(trackId: Long): List<SongTag>

    /** Replaces the song's tags. */
    @Transaction
    suspend fun setTags(trackId: Long, tags: List<SongTag>) {
        clearTags(trackId)
        for (tag in tags) {
            insertTag(tag.kind, tag.name)
            insertSongTag(trackId, tag.kind, tag.name, tag.origin)
        }
    }

    @Query("DELETE FROM track_tags WHERE trackId = :trackId")
    suspend fun clearTags(trackId: Long)

    @Query("INSERT OR IGNORE INTO tags(kind, name) VALUES(:kind, :name)")
    suspend fun insertTag(kind: String, name: String)

    /** Does nothing if the song is gone by now, such as after undoing that it was added. */
    @Query(
        """INSERT INTO track_tags(trackId, tagId, origin)
        SELECT t.id, g.id, :origin FROM tracks t, tags g WHERE t.id = :trackId AND g.kind = :kind AND g.name = :name""",
    )
    suspend fun insertSongTag(trackId: Long, kind: String, name: String, origin: String)

    @Query("UPDATE tracks SET liked = :liked WHERE id IN (:ids)")
    suspend fun setLiked(ids: List<Long>, liked: Boolean)
}

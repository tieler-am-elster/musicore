package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

/** A playlist or an artist, as the library shows it. */
data class LibraryGroup(
    val id: Long,
    val name: String,
    val songs: Int,
    /** YouTube Music playlist or channel ID, if it has one. */
    val youtubeId: String?,
)

data class LibrarySong(
    val id: Long,
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val liked: Boolean,
)

@Dao
interface LibraryDao {
    @Query(
        """SELECT p.id, p.name, COUNT(pt.trackId) AS songs, p.youtubeId FROM playlists p
        LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id GROUP BY p.id ORDER BY p.name COLLATE NOCASE""",
    )
    fun playlists(): Flow<List<LibraryGroup>>

    /** Artists with at least one song, the most collected first. */
    @Query(
        """SELECT a.id, a.name, COUNT(*) AS songs, a.channelId AS youtubeId FROM artists a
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

    @Query(
        """SELECT t.id, t.videoId, t.title, ar.name AS artist, al.title AS album, t.liked FROM tracks t
        JOIN artists ar ON ar.id = t.artistId LEFT JOIN albums al ON al.id = t.albumId
        WHERE t.liked ORDER BY t.title COLLATE NOCASE""",
    )
    fun savedSongs(): Flow<List<LibrarySong>>

    @Query("UPDATE tracks SET liked = :liked WHERE id IN (:ids)")
    suspend fun setLiked(ids: List<Long>, liked: Boolean)
}

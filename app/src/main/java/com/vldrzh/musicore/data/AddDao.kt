package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import com.vldrzh.musicore.youtube.FoundAlbum
import com.vldrzh.musicore.youtube.FoundSong
import kotlinx.coroutines.flow.Flow

/** Identifies an album by its title and artist, ignoring case. */
fun albumKey(title: String, artist: String): String = "${title.trim().lowercase()}\u001f${artist.trim().lowercase()}"

@Dao
interface AddDao {
    /**
     * Adds a song the user picked, with the user's own tags, and returns its ID. Returns null and
     * changes nothing when the library already has the song.
     */
    @Transaction
    suspend fun add(song: FoundSong, genres: List<String>, moods: List<String>, liked: Boolean): Long? {
        if (trackId(song.videoId) != null) return null
        val artist = findOrAddArtist(song.artist, song.channelId)
        val album = song.album?.let { title ->
            song.albumId?.let { albumByBrowseId(it) }
                ?: albumByTitle(title, artist)
                ?: insert(Album(title = title, artistId = artist, year = song.year, browseId = song.albumId))
        }
        val track = insert(
            Track(videoId = song.videoId, title = song.title, artistId = artist, albumId = album, trackNumber = song.trackNumber, durationMs = song.durationMs, liked = liked),
        )
        for ((kind, names) in listOf(TagKind.GENRE to genres, TagKind.MOOD to moods)) {
            for (name in names) {
                insert(Tag(kind = kind, name = name))
                insert(TrackTag(track, tagId(kind, name), Origin.USER))
            }
        }
        return track
    }

    /** Adds the songs of an album the library lacks, in order, and returns their IDs; those already in the library stay as they are. */
    @Transaction
    suspend fun addAlbum(album: FoundAlbum, liked: Boolean): List<Long> =
        album.songs.mapNotNull { add(it, emptyList(), emptyList(), liked) }

    /**
     * Matches by channel, then by name. A name without a channel matches an artist with any channel,
     * but artists with two different channels are never joined.
     */
    @Transaction
    suspend fun findOrAddArtist(name: String, channelId: String?): Long {
        if (channelId == null) return artistByName(name) ?: insert(Artist(name = name))
        artistByChannel(channelId)?.let { return it }
        artistWithoutChannel(name)?.let { id ->
            setChannel(id, channelId)
            return id
        }
        return insert(Artist(name = name, channelId = channelId))
    }

    @Query("SELECT videoId FROM tracks")
    fun videoIds(): Flow<List<String>>

    /** The albums in the library as title and artist with a control character between; pass them through [albumKey]'s form to compare. */
    @Query("SELECT DISTINCT al.title || char(31) || ar.name FROM albums al JOIN artists ar ON ar.id = al.artistId JOIN tracks t ON t.albumId = al.id")
    fun albumKeys(): Flow<List<String>>

    /** Genres in use, the most used first. */
    @Query(
        """SELECT g.name FROM tags g JOIN track_tags tt ON tt.tagId = g.id WHERE g.kind = 'genre'
        GROUP BY g.id ORDER BY COUNT(*) DESC, g.name""",
    )
    fun genres(): Flow<List<String>>

    /** Takes back [add]. The song's tags go with it; an artist or album without songs isn't shown anywhere. */
    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun remove(id: Long)

    @Query("SELECT id FROM tracks WHERE videoId = :videoId")
    suspend fun trackId(videoId: String): Long?

    @Query("SELECT id FROM artists WHERE channelId = :channelId")
    suspend fun artistByChannel(channelId: String): Long?

    @Query("SELECT id FROM artists WHERE name = :name COLLATE NOCASE ORDER BY channelId IS NULL, id LIMIT 1")
    suspend fun artistByName(name: String): Long?

    @Query("SELECT id FROM artists WHERE name = :name COLLATE NOCASE AND channelId IS NULL ORDER BY id LIMIT 1")
    suspend fun artistWithoutChannel(name: String): Long?

    @Query("UPDATE artists SET channelId = :channelId WHERE id = :id")
    suspend fun setChannel(id: Long, channelId: String)

    @Query("SELECT id FROM albums WHERE browseId = :browseId")
    suspend fun albumByBrowseId(browseId: String): Long?

    @Query("SELECT id FROM albums WHERE title = :title COLLATE NOCASE AND artistId = :artistId ORDER BY id LIMIT 1")
    suspend fun albumByTitle(title: String, artistId: Long): Long?

    @Query("SELECT id FROM tags WHERE kind = :kind AND name = :name")
    suspend fun tagId(kind: String, name: String): Long

    @Insert
    suspend fun insert(artist: Artist): Long

    @Insert
    suspend fun insert(album: Album): Long

    @Insert
    suspend fun insert(track: Track): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: Tag)

    @Insert
    suspend fun insert(tag: TrackTag)
}

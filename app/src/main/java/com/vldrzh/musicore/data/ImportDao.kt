package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import com.vldrzh.musicore.metrolist.MetrolistLibrary

data class ImportResult(val newTracks: Int, val knownTracks: Int, val playlists: Int)

@Dao
interface ImportDao {
    /**
     * Adds what the library doesn't have yet, all or nothing. Known tracks keep their details and
     * take the backup's liked state; known playlists take the backup's name and songs.
     */
    @Transaction
    suspend fun importLibrary(library: MetrolistLibrary, likesAreComplete: Boolean = true): ImportResult {
        val artists = artists()
        val artistsByChannel = artists.filter { it.channelId != null }.associateTo(HashMap<String?, Long>()) { it.channelId to it.id }
        val artistsByName = artists.filter { it.channelId == null }.associateTo(HashMap<String?, Long>()) { it.name to it.id }
        val albums = albums().associateTo(HashMap<String?, Long>()) { it.browseId to it.id }
        val tracks = tracks().associateTo(HashMap<String, Long>()) { it.videoId to it.id }
        val known = tracks.size

        suspend fun artistId(artist: MetrolistLibrary.Artist): Long {
            val ids = if (artist.channelId != null) artistsByChannel else artistsByName
            return ids.getOrPut(artist.channelId ?: artist.name) {
                insert(Artist(name = artist.name, channelId = artist.channelId))
            }
        }

        var updated = 0
        for (song in library.songs) {
            val existing = tracks[song.videoId]
            if (existing != null) {
                // A source that only knows some likes (Takeout) must not un-like songs.
                if (song.liked || likesAreComplete) setLiked(existing, song.liked)
                updated++
                continue
            }
            val albumId = song.album?.let { album ->
                albums.getOrPut(album.browseId) {
                    insert(Album(title = album.title, artistId = artistId(album.artist), year = album.year, browseId = album.browseId))
                }
            }
            tracks[song.videoId] = insert(
                Track(
                    videoId = song.videoId,
                    title = song.title,
                    artistId = artistId(song.artist),
                    albumId = albumId,
                    trackNumber = song.trackNumber,
                    durationMs = song.durationMs,
                    liked = song.liked,
                ),
            )
        }

        var playlistCount = 0
        for (playlist in library.playlists) {
            if (playlist.videoIds.isEmpty()) continue
            playlistCount++
            val id = playlistId(playlist.id)?.also {
                renamePlaylist(it, playlist.name)
                clearPlaylist(it)
            } ?: insert(Playlist(name = playlist.name, metrolistId = playlist.id, youtubeId = playlist.youtubeId))
            insert(playlist.videoIds.mapIndexed { position, videoId -> PlaylistTrack(id, position, tracks.getValue(videoId)) })
        }
        return ImportResult(newTracks = tracks.size - known, knownTracks = updated, playlists = playlistCount)
    }

    @Query("SELECT * FROM artists")
    suspend fun artists(): List<Artist>

    @Query("SELECT * FROM albums")
    suspend fun albums(): List<Album>

    @Query("SELECT * FROM tracks")
    suspend fun tracks(): List<Track>

    @Query("SELECT * FROM playlists ORDER BY id")
    suspend fun playlists(): List<Playlist>

    @Query("SELECT t.* FROM playlist_tracks p JOIN tracks t ON t.id = p.trackId WHERE p.playlistId = :id ORDER BY p.position")
    suspend fun playlistTracks(id: Long): List<Track>

    @Query("SELECT id FROM playlists WHERE metrolistId = :metrolistId")
    suspend fun playlistId(metrolistId: String): Long?

    @Query("UPDATE tracks SET liked = :liked WHERE id = :id")
    suspend fun setLiked(id: Long, liked: Boolean)

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun renamePlaylist(id: Long, name: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :id")
    suspend fun clearPlaylist(id: Long)

    @Insert
    suspend fun insert(artist: Artist): Long

    @Insert
    suspend fun insert(album: Album): Long

    @Insert
    suspend fun insert(track: Track): Long

    @Insert
    suspend fun insert(playlist: Playlist): Long

    @Insert
    suspend fun insert(tracks: List<PlaylistTrack>)
}

package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import com.vldrzh.musicore.assistant.ChangeSet
import com.vldrzh.musicore.assistant.CollectionState
import com.vldrzh.musicore.assistant.Library
import com.vldrzh.musicore.assistant.LibraryChangedException
import com.vldrzh.musicore.assistant.TagRow
import com.vldrzh.musicore.youtube.FoundSong
import java.util.UUID

/** Starts the ID of collections made in Musicore, so that an import never takes one for Metrolist's. */
private const val OWN_PLAYLIST = "musicore:"

/** What the assistant reads, and the one place where its changes are written. */
@Dao
interface AssistantDao {
    @Transaction
    suspend fun library(): Library = Library(tracks(), artists(), albums(), playlists(), playlistTracks(), tags(), profiles(), blockedTags().map { it.kind to it.name }.toSet())

    /**
     * Writes [changes], all or nothing, and returns what was really done, which is what an undo has to take
     * back. Throws [LibraryChangedException] when a collection isn't as it was when the change was worked out.
     */
    @Transaction
    suspend fun apply(changes: ChangeSet): ChangeSet {
        val songs = trackIds().toHashSet()
        val collections = changes.collections.map { change ->
            val before = change.before
            val after = change.after
            if (before != null && collection(change.id) != before) throw LibraryChangedException()
            if (after != null && after.songs.any { it !in songs }) throw LibraryChangedException()
            if (after == null) {
                delete(change.id!!)
                return@map change
            }
            val id = if (before == null) {
                insert(Playlist(name = after.name, metrolistId = OWN_PLAYLIST + UUID.randomUUID()))
            } else {
                change.id!!.also { rename(it, after.name); clear(it) }
            }
            insert(after.songs.mapIndexed { position, song -> PlaylistTrack(id, position, song) })
            change.copy(id = id)
        }
        val removed = changes.removedTags.filter { removeTag(it.trackId, it.kind, it.name, it.origin) > 0 }
        val added = changes.addedTags.filter { tag ->
            // The user may have added the same tag since. Then it stays theirs, and an undo leaves it alone.
            val free = tag.trackId in songs && countTags(tag.trackId, tag.kind, tag.name) == 0
            if (free) {
                addTagName(tag.kind, tag.name)
                addTag(tag.trackId, tag.kind, tag.name, tag.origin)
            }
            free
        }
        val saved = changes.saved.filter { setLiked(it, true) > 0 }
        val unsaved = changes.unsaved.filter { setLiked(it, false) > 0 }
        val scores = changes.scores.filter { change ->
            // Only where the song still has the score the change was worked out from.
            val profile = profile(change.trackId)
            val current = profile?.let(change.scale.of)
            if (profile != null && current == change.before) {
                replace(change.scale.set(profile, change.after))
                true
            } else {
                false
            }
        }
        val songChanges = changes.songs.mapNotNull { change ->
            if (change.added) {
                add(change.song, emptyList(), emptyList(), liked = false)?.let { change.copy(trackId = it) }
            } else {
                val id = change.trackId ?: trackIdOf(change.song.videoId)
                if (id != null && removeTrack(id) > 0) change.copy(trackId = id) else null
            }
        }
        return ChangeSet(collections, added, removed, saved, unsaved, scores, songChanges)
    }

    /** Adds a song as [AddDao.add] does, in the same transaction as the rest of a change. */
    private suspend fun add(song: FoundSong, genres: List<String>, moods: List<String>, liked: Boolean): Long? {
        if (trackIdOf(song.videoId) != null) return null
        val artist = artistByChannel(song.channelId) ?: artistByName(song.artist, song.channelId == null)
            ?: insert(Artist(name = song.artist, channelId = song.channelId))
        val album = song.album?.let { title ->
            song.albumId?.let { albumByBrowseId(it) } ?: albumByTitle(title, artist)
                ?: insert(Album(title = title, artistId = artist, year = song.year, browseId = song.albumId))
        }
        return insert(Track(videoId = song.videoId, title = song.title, artistId = artist, albumId = album, trackNumber = song.trackNumber, durationMs = song.durationMs, liked = liked))
    }

    suspend fun collection(id: Long?): CollectionState? {
        val name = id?.let { playlistName(it) } ?: return null
        return CollectionState(name, songIds(id))
    }

    @Query("SELECT * FROM tracks ORDER BY id")
    suspend fun tracks(): List<Track>

    @Query("SELECT * FROM artists")
    suspend fun artists(): List<Artist>

    @Query("SELECT * FROM albums")
    suspend fun albums(): List<Album>

    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE")
    suspend fun playlists(): List<Playlist>

    @Query("SELECT * FROM playlist_tracks")
    suspend fun playlistTracks(): List<PlaylistTrack>

    @Query("SELECT tt.trackId, g.kind, g.name, tt.origin FROM track_tags tt JOIN tags g ON g.id = tt.tagId ORDER BY tt.rowid")
    suspend fun tags(): List<TagRow>

    @Query("SELECT * FROM track_profiles")
    suspend fun profiles(): List<TrackProfile>

    @Query("SELECT * FROM track_profiles WHERE trackId = :id")
    suspend fun profile(id: Long): TrackProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replace(profile: TrackProfile)

    @Query("SELECT id FROM tracks WHERE videoId = :videoId")
    suspend fun trackIdOf(videoId: String): Long?

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun removeTrack(id: Long): Int

    @Query("SELECT id FROM artists WHERE channelId = :channelId")
    suspend fun artistByChannel(channelId: String?): Long?

    @Query("SELECT id FROM artists WHERE name = :name COLLATE NOCASE AND (channelId IS NULL OR :anyChannel) ORDER BY channelId IS NULL, id LIMIT 1")
    suspend fun artistByName(name: String, anyChannel: Boolean): Long?

    @Query("SELECT id FROM albums WHERE browseId = :browseId")
    suspend fun albumByBrowseId(browseId: String): Long?

    @Query("SELECT id FROM albums WHERE title = :title COLLATE NOCASE AND artistId = :artistId ORDER BY id LIMIT 1")
    suspend fun albumByTitle(title: String, artistId: Long): Long?

    @Insert
    suspend fun insert(artist: Artist): Long

    @Insert
    suspend fun insert(album: Album): Long

    @Insert
    suspend fun insert(track: Track): Long

    @Query("SELECT * FROM blocked_tags")
    suspend fun blockedTags(): List<BlockedTag>

    @Query("INSERT OR IGNORE INTO blocked_tags(kind, name) VALUES(:kind, :name)")
    suspend fun block(kind: String, name: String)

    @Query("DELETE FROM blocked_tags WHERE kind = :kind AND name = :name")
    suspend fun unblock(kind: String, name: String)

    @Query("UPDATE playlists SET locked = :locked WHERE id IN (:ids)")
    suspend fun setLocked(ids: List<Long>, locked: Boolean)

    @Query("SELECT id FROM tracks")
    suspend fun trackIds(): List<Long>

    @Query("SELECT name FROM playlists WHERE id = :id")
    suspend fun playlistName(id: Long): String?

    @Query("SELECT trackId FROM playlist_tracks WHERE playlistId = :id ORDER BY position")
    suspend fun songIds(id: Long): List<Long>

    @Insert
    suspend fun insert(playlist: Playlist): Long

    @Insert
    suspend fun insert(songs: List<PlaylistTrack>)

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :id")
    suspend fun clear(id: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM track_tags tt JOIN tags g ON g.id = tt.tagId WHERE tt.trackId = :song AND g.kind = :kind AND g.name = :name")
    suspend fun countTags(song: Long, kind: String, name: String): Int

    @Query("INSERT OR IGNORE INTO tags(kind, name) VALUES(:kind, :name)")
    suspend fun addTagName(kind: String, name: String)

    @Query("INSERT INTO track_tags(trackId, tagId, origin) SELECT :song, id, :origin FROM tags WHERE kind = :kind AND name = :name")
    suspend fun addTag(song: Long, kind: String, name: String, origin: String)

    @Query("DELETE FROM track_tags WHERE trackId = :song AND origin = :origin AND tagId IN (SELECT id FROM tags WHERE kind = :kind AND name = :name)")
    suspend fun removeTag(song: Long, kind: String, name: String, origin: String): Int

    @Query("UPDATE tracks SET liked = :liked WHERE id = :id AND liked != :liked")
    suspend fun setLiked(id: Long, liked: Boolean): Int
}

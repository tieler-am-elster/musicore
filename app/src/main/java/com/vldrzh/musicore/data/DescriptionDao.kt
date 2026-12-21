package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction

/** The kinds of things a description can be about. A genre and a mood share a table but read differently. */
enum class SubjectKind(val label: String) {
    PLAYLIST("collection"),
    ALBUM("album"),
    ARTIST("artist"),
    GENRE("genre"),
    MOOD("mood"),
    TRACK("song"),
}

data class Subject(val kind: SubjectKind, val id: Long)

/** A thing that has no description yet, with what the library shows about it. */
data class ToDescribe(val subject: Subject, val name: String, val related: List<String>)

/** Who wrote [text]. Anything the user wrote or locked is [Origin.USER]. */
data class Description(val text: String, val origin: String)

/** Where the descriptions are read and written, so that the writing logic can be tested without a database. */
interface DescriptionStore {
    /** Everything with no description, whose text the AI may write. */
    suspend fun missing(): List<ToDescribe>

    /** Saves AI-written texts. A text for something the user locked meanwhile is dropped. */
    suspend fun saveAi(texts: Map<Subject, String>)

    /** What [subject] shows about it in the library, for the model to go on. */
    suspend fun describe(subject: Subject): ToDescribe?
}

private const val RELATED = 6

@Dao
interface DescriptionDao : DescriptionStore {
    @Query(
        """SELECT p.id, p.name FROM playlists p WHERE (p.description IS NULL OR p.description = '')
        AND EXISTS (SELECT 1 FROM playlist_tracks pt WHERE pt.playlistId = p.id) ORDER BY p.name COLLATE NOCASE""",
    )
    suspend fun playlistsWithout(): List<NamedId>

    @Query(
        """SELECT a.id, a.name FROM artists a WHERE (a.description IS NULL OR a.description = '')
        AND EXISTS (SELECT 1 FROM tracks t WHERE t.artistId = a.id) ORDER BY a.name COLLATE NOCASE""",
    )
    suspend fun artistsWithout(): List<NamedId>

    @Query(
        """SELECT al.id, al.title || ' · ' || ar.name AS name FROM albums al JOIN artists ar ON ar.id = al.artistId
        WHERE (al.description IS NULL OR al.description = '') AND EXISTS (SELECT 1 FROM tracks t WHERE t.albumId = al.id)
        ORDER BY al.title COLLATE NOCASE""",
    )
    suspend fun albumsWithout(): List<NamedId>

    @Query("SELECT title || ' · ' || (SELECT name FROM artists WHERE id = artistId) FROM albums WHERE id = :id")
    suspend fun albumName(id: Long): String?

    @Query("SELECT title FROM tracks WHERE albumId = :id ORDER BY trackNumber IS NULL, trackNumber, id LIMIT :limit")
    suspend fun albumSongs(id: Long, limit: Int): List<String>

    @Query(
        """SELECT g.name FROM tracks t JOIN track_tags tt ON tt.trackId = t.id JOIN tags g ON g.id = tt.tagId
        WHERE t.albumId = :id AND g.kind = 'genre' GROUP BY g.id ORDER BY COUNT(*) DESC, g.name LIMIT :limit""",
    )
    suspend fun albumGenres(id: Long, limit: Int): List<String>

    @Query("UPDATE albums SET description = :text, descriptionOrigin = :origin WHERE id = :id AND (:force OR descriptionOrigin IS NOT 'user')")
    suspend fun setAlbum(id: Long, text: String?, origin: String?, force: Boolean): Int

    @Query("UPDATE albums SET descriptionOrigin = :origin WHERE id = :id AND description IS NOT NULL")
    suspend fun originAlbum(id: Long, origin: String): Int

    @Query(
        """SELECT g.id, g.name FROM tags g WHERE g.kind = :kind AND (g.description IS NULL OR g.description = '')
        AND EXISTS (SELECT 1 FROM track_tags tt WHERE tt.tagId = g.id) ORDER BY g.name COLLATE NOCASE""",
    )
    suspend fun tagsWithout(kind: String): List<NamedId>

    @Query("SELECT name FROM playlists WHERE id = :id")
    suspend fun playlistName(id: Long): String?

    @Query("SELECT name FROM artists WHERE id = :id")
    suspend fun artistName(id: Long): String?

    @Query("SELECT name FROM tags WHERE id = :id AND kind = :kind")
    suspend fun tagName(id: Long, kind: String): String?

    @Query("SELECT description AS text, descriptionOrigin AS origin FROM tracks WHERE id = :id AND description IS NOT NULL")
    fun trackDescription(id: Long): kotlinx.coroutines.flow.Flow<Description?>

    @Query("SELECT t.title || ' by ' || ar.name FROM tracks t JOIN artists ar ON ar.id = t.artistId WHERE t.id = :id")
    suspend fun trackName(id: Long): String?

    /** The song's album, then its genres and moods. */
    @Query(
        """SELECT al.title FROM tracks t JOIN albums al ON al.id = t.albumId WHERE t.id = :id
        UNION ALL SELECT g.name FROM track_tags tt JOIN tags g ON g.id = tt.tagId WHERE tt.trackId = :id""",
    )
    suspend fun trackRelated(id: Long): List<String>

    @Query("UPDATE tracks SET description = :text, descriptionOrigin = :origin WHERE id = :id AND (:force OR descriptionOrigin IS NOT 'user')")
    suspend fun setTrack(id: Long, text: String?, origin: String?, force: Boolean): Int

    @Query("UPDATE tracks SET descriptionOrigin = :origin WHERE id = :id AND description IS NOT NULL")
    suspend fun originTrack(id: Long, origin: String): Int

    /** The artists with most songs in the playlist. */
    @Query(
        """SELECT ar.name FROM playlist_tracks pt JOIN tracks t ON t.id = pt.trackId JOIN artists ar ON ar.id = t.artistId
        WHERE pt.playlistId = :id GROUP BY ar.id ORDER BY COUNT(*) DESC, ar.name LIMIT :limit""",
    )
    suspend fun playlistArtists(id: Long, limit: Int): List<String>

    /** The artist's albums, then the genres of their songs. */
    @Query(
        """SELECT DISTINCT al.title FROM tracks t JOIN albums al ON al.id = t.albumId
        WHERE t.artistId = :id ORDER BY al.year IS NULL, al.year, al.title LIMIT :limit""",
    )
    suspend fun artistAlbums(id: Long, limit: Int): List<String>

    @Query(
        """SELECT g.name FROM tracks t JOIN track_tags tt ON tt.trackId = t.id JOIN tags g ON g.id = tt.tagId
        WHERE t.artistId = :id AND g.kind = 'genre' GROUP BY g.id ORDER BY COUNT(*) DESC, g.name LIMIT :limit""",
    )
    suspend fun artistGenres(id: Long, limit: Int): List<String>

    @Query(
        """SELECT ar.name FROM track_tags tt JOIN tracks t ON t.id = tt.trackId JOIN artists ar ON ar.id = t.artistId
        WHERE tt.tagId = :id GROUP BY ar.id ORDER BY COUNT(*) DESC, ar.name LIMIT :limit""",
    )
    suspend fun tagArtists(id: Long, limit: Int): List<String>

    @Query("UPDATE playlists SET description = :text, descriptionOrigin = :origin WHERE id = :id AND (:force OR descriptionOrigin IS NOT 'user')")
    suspend fun setPlaylist(id: Long, text: String?, origin: String?, force: Boolean): Int

    @Query("UPDATE artists SET description = :text, descriptionOrigin = :origin WHERE id = :id AND (:force OR descriptionOrigin IS NOT 'user')")
    suspend fun setArtist(id: Long, text: String?, origin: String?, force: Boolean): Int

    @Query("UPDATE tags SET description = :text, descriptionOrigin = :origin WHERE id = :id AND (:force OR descriptionOrigin IS NOT 'user')")
    suspend fun setTag(id: Long, text: String?, origin: String?, force: Boolean): Int

    @Query("UPDATE playlists SET descriptionOrigin = :origin WHERE id = :id AND description IS NOT NULL")
    suspend fun originPlaylist(id: Long, origin: String): Int

    @Query("UPDATE artists SET descriptionOrigin = :origin WHERE id = :id AND description IS NOT NULL")
    suspend fun originArtist(id: Long, origin: String): Int

    @Query("UPDATE tags SET descriptionOrigin = :origin WHERE id = :id AND description IS NOT NULL")
    suspend fun originTag(id: Long, origin: String): Int

    override suspend fun missing(): List<ToDescribe> = buildList {
        for (item in playlistsWithout()) add(ToDescribe(Subject(SubjectKind.PLAYLIST, item.id), item.name, playlistArtists(item.id, RELATED)))
        for (item in albumsWithout()) add(ToDescribe(Subject(SubjectKind.ALBUM, item.id), item.name, albumRelated(item.id)))
        for (item in artistsWithout()) add(ToDescribe(Subject(SubjectKind.ARTIST, item.id), item.name, artistRelated(item.id)))
        for (kind in listOf(SubjectKind.GENRE, SubjectKind.MOOD)) {
            for (item in tagsWithout(kind.name.lowercase())) add(ToDescribe(Subject(kind, item.id), item.name, tagArtists(item.id, RELATED)))
        }
    }

    override suspend fun describe(subject: Subject): ToDescribe? {
        val id = subject.id
        return when (subject.kind) {
            SubjectKind.PLAYLIST -> playlistName(id)?.let { ToDescribe(subject, it, playlistArtists(id, RELATED)) }
            SubjectKind.ALBUM -> albumName(id)?.let { ToDescribe(subject, it, albumRelated(id)) }
            SubjectKind.ARTIST -> artistName(id)?.let { ToDescribe(subject, it, artistRelated(id)) }
            SubjectKind.GENRE, SubjectKind.MOOD -> tagName(id, subject.kind.name.lowercase())?.let { ToDescribe(subject, it, tagArtists(id, RELATED)) }
            SubjectKind.TRACK -> trackName(id)?.let { ToDescribe(subject, it, trackRelated(id)) }
        }
    }

    suspend fun albumRelated(id: Long) = albumSongs(id, RELATED) + albumGenres(id, 3)

    suspend fun artistRelated(id: Long) = artistAlbums(id, RELATED) + artistGenres(id, 3)

    @Transaction
    override suspend fun saveAi(texts: Map<Subject, String>) {
        for ((subject, text) in texts) write(subject, text, Origin.AI, force = false)
    }

    /** Saves [text] as the user's own, which locks it against the AI. An empty text removes the description. */
    @Transaction
    suspend fun saveUser(subject: Subject, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) write(subject, null, null, force = true) else write(subject, clean, Origin.USER, force = true)
    }

    /** Locks the text against the AI, or unlocks it. Does nothing when there is no text. */
    @Transaction
    suspend fun setLocked(subject: Subject, locked: Boolean) {
        val origin = if (locked) Origin.USER else Origin.AI
        when (subject.kind) {
            SubjectKind.PLAYLIST -> originPlaylist(subject.id, origin)
            SubjectKind.ALBUM -> originAlbum(subject.id, origin)
            SubjectKind.ARTIST -> originArtist(subject.id, origin)
            SubjectKind.GENRE, SubjectKind.MOOD -> originTag(subject.id, origin)
            SubjectKind.TRACK -> originTrack(subject.id, origin)
        }
    }

    suspend fun write(subject: Subject, text: String?, origin: String?, force: Boolean) {
        when (subject.kind) {
            SubjectKind.PLAYLIST -> setPlaylist(subject.id, text, origin, force)
            SubjectKind.ALBUM -> setAlbum(subject.id, text, origin, force)
            SubjectKind.ARTIST -> setArtist(subject.id, text, origin, force)
            SubjectKind.GENRE, SubjectKind.MOOD -> setTag(subject.id, text, origin, force)
            SubjectKind.TRACK -> setTrack(subject.id, text, origin, force)
        }
    }
}

data class NamedId(val id: Long, val name: String)

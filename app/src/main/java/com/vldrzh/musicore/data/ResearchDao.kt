package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

/** An artist with songs the model was unsure about, and how many. */
data class ArtistToResearch(val id: Long, val name: String, val unsure: Int)

data class AlbumToResearch(val id: Long, val title: String, val artist: String, val unsure: Int)

data class ResearchedItem(
    val name: String,
    val confidence: String,
    val dynamicsConfidence: String,
    val summary: String,
    val dynamics: String,
    val sources: String,
)

@Dao
interface ResearchDao {
    /** The artists with the most unsure songs that have no profile from [method] or later yet. */
    @Query(
        """SELECT a.id, a.name, COUNT(*) AS unsure FROM artists a
        JOIN tracks t ON t.artistId = a.id JOIN track_profiles p ON p.trackId = t.id
        WHERE p.certain = 0 AND p.origin = 'ai'
          AND a.id NOT IN (SELECT artistId FROM artist_profiles WHERE method >= :method)
        GROUP BY a.id ORDER BY unsure DESC, a.name COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun toResearch(limit: Int, method: Int): List<ArtistToResearch>

    @Query(
        """SELECT al.id, al.title, ar.name AS artist, COUNT(*) AS unsure FROM albums al
        JOIN artists ar ON ar.id = al.artistId
        JOIN tracks t ON t.albumId = al.id JOIN track_profiles p ON p.trackId = t.id
        WHERE p.certain = 0 AND p.origin = 'ai'
          AND al.id NOT IN (SELECT albumId FROM album_profiles WHERE method >= :method)
        GROUP BY al.id ORDER BY unsure DESC, al.title COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun albumsToResearch(limit: Int, method: Int): List<AlbumToResearch>

    /** A few of the artist's unsure songs, which help tell artists of the same name apart. */
    @Query(
        """SELECT t.title FROM tracks t JOIN track_profiles p ON p.trackId = t.id
        WHERE t.artistId = :artistId AND p.certain = 0 ORDER BY t.id LIMIT :limit""",
    )
    suspend fun unsureTitles(artistId: Long, limit: Int): List<String>

    @Query(
        """SELECT t.title FROM tracks t JOIN track_profiles p ON p.trackId = t.id
        WHERE t.albumId = :albumId AND p.certain = 0 ORDER BY t.trackNumber, t.id LIMIT :limit""",
    )
    suspend fun albumUnsureTitles(albumId: Long, limit: Int): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(profile: ArtistProfile)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(profile: AlbumProfile)

    @Query("SELECT * FROM artist_profiles WHERE artistId = :artistId")
    suspend fun profile(artistId: Long): ArtistProfile?

    @Query("SELECT * FROM album_profiles WHERE albumId = :albumId")
    suspend fun albumProfile(albumId: Long): AlbumProfile?

    @Query("SELECT COUNT(*) FROM artist_profiles")
    fun profileCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM album_profiles")
    fun albumProfileCount(): Flow<Int>

    @Query(
        """SELECT a.name, p.confidence, p.dynamicsConfidence, p.summary, p.dynamics, p.sources FROM artist_profiles p
        JOIN artists a ON a.id = p.artistId ORDER BY p.researchedAt DESC, a.name COLLATE NOCASE""",
    )
    fun researched(): Flow<List<ResearchedItem>>

    @Query(
        """SELECT al.title || ' (' || ar.name || ')' AS name, p.confidence, p.dynamicsConfidence, p.summary, p.dynamics, p.sources
        FROM album_profiles p JOIN albums al ON al.id = p.albumId JOIN artists ar ON ar.id = al.artistId
        ORDER BY p.researchedAt DESC, al.title COLLATE NOCASE""",
    )
    fun researchedAlbums(): Flow<List<ResearchedItem>>
}

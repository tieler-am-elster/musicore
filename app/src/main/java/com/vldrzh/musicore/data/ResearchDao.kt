package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

/** An artist with songs the model was unsure about, and how many. */
data class ArtistToResearch(val id: Long, val name: String, val unsure: Int)

data class ResearchedArtist(
    val name: String,
    val confidence: String,
    val summary: String,
    val dynamics: String,
    val sources: String,
)

@Dao
interface ResearchDao {
    /** The artists with the most unsure songs that haven't been researched yet. */
    @Query(
        """SELECT a.id, a.name, COUNT(*) AS unsure FROM artists a
        JOIN tracks t ON t.artistId = a.id JOIN track_profiles p ON p.trackId = t.id
        WHERE p.certain = 0 AND p.origin = 'ai' AND a.id NOT IN (SELECT artistId FROM artist_profiles)
        GROUP BY a.id ORDER BY unsure DESC, a.name COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun toResearch(limit: Int): List<ArtistToResearch>

    /** A few of the artist's unsure songs, which help tell artists of the same name apart. */
    @Query(
        """SELECT t.title FROM tracks t JOIN track_profiles p ON p.trackId = t.id
        WHERE t.artistId = :artistId AND p.certain = 0 ORDER BY t.id LIMIT :limit""",
    )
    suspend fun unsureTitles(artistId: Long, limit: Int): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(profile: ArtistProfile)

    @Query("SELECT * FROM artist_profiles WHERE artistId = :artistId")
    suspend fun profile(artistId: Long): ArtistProfile?

    @Query("SELECT COUNT(*) FROM artist_profiles")
    fun profileCount(): Flow<Int>

    @Query(
        """SELECT a.name, p.confidence, p.summary, p.dynamics, p.sources FROM artist_profiles p
        JOIN artists a ON a.id = p.artistId ORDER BY p.researchedAt DESC, a.name COLLATE NOCASE""",
    )
    fun researched(): Flow<List<ResearchedArtist>>
}

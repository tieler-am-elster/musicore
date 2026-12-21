package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

data class SongInfo(val id: Long, val title: String, val artist: String, val album: String?, val year: Int?)

/** A song the model was unsure about, with what the web research found about its artist and album. */
data class SongToRescore(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val year: Int?,
    val artistSummary: String?,
    val artistDynamics: String?,
    val artistStyle: String?,
    val artistDynamicsConfidence: String?,
    val albumSummary: String?,
    val albumDynamics: String?,
    val albumStyle: String?,
    val albumDynamicsConfidence: String?,
) {
    fun info() = SongInfo(id, title, artist, album, year)

    /** The research notes that say something, one line each. */
    fun notes(): List<String> = listOfNotNull(
        note("Artist $artist", artistSummary, artistDynamics, artistStyle, artistDynamicsConfidence),
        album?.let { note("Album $it by $artist", albumSummary, albumDynamics, albumStyle, albumDynamicsConfidence) },
    )

    private fun note(label: String, summary: String?, dynamics: String?, style: String?, dynamicsConfidence: String?): String? {
        if (summary.isNullOrBlank() || style == null || style == Confidence.NONE) return null
        val moves = if (dynamics.isNullOrBlank() || dynamicsConfidence == Confidence.NONE) "" else " How it moves ($dynamicsConfidence confidence): $dynamics"
        return "$label: $summary$moves"
    }
}

data class SongSort(
    val genres: List<String>,
    val moods: List<String>,
    val energy: Int,
    val tempo: Int,
    val complexity: Int,
    val variation: Int,
    val density: Int,
    val description: String,
    val certain: Boolean,
)

data class SortedSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val tags: String?,
    val energy: Int,
    val tempo: Int,
    val complexity: Int,
    val variation: Int,
    val density: Int,
    val certain: Boolean,
)

@Dao
interface SortDao {
    @Query(
        """SELECT t.id, t.title, ar.name AS artist, al.title AS album, al.year FROM tracks t
        JOIN artists ar ON ar.id = t.artistId LEFT JOIN albums al ON al.id = t.albumId
        WHERE t.id NOT IN (SELECT trackId FROM track_profiles)
        ORDER BY ar.name COLLATE NOCASE, al.title, t.trackNumber, t.id""",
    )
    suspend fun unsorted(): List<SongInfo>

    /** The songs the model guessed at and that haven't been scored a second time, those with research notes first. */
    @Query(
        """SELECT t.id, t.title, ar.name AS artist, al.title AS album, al.year,
        ap.summary AS artistSummary, ap.dynamics AS artistDynamics, ap.confidence AS artistStyle,
        ap.dynamicsConfidence AS artistDynamicsConfidence,
        lp.summary AS albumSummary, lp.dynamics AS albumDynamics, lp.confidence AS albumStyle,
        lp.dynamicsConfidence AS albumDynamicsConfidence
        FROM tracks t JOIN track_profiles p ON p.trackId = t.id JOIN artists ar ON ar.id = t.artistId
        LEFT JOIN albums al ON al.id = t.albumId
        LEFT JOIN artist_profiles ap ON ap.artistId = t.artistId
        LEFT JOIN album_profiles lp ON lp.albumId = t.albumId
        WHERE p.certain = 0 AND p.origin = 'ai' AND p.pass < 2
        ORDER BY (ap.artistId IS NULL AND lp.albumId IS NULL), ar.name COLLATE NOCASE, al.title, t.trackNumber, t.id""",
    )
    suspend fun toRescore(): List<SongToRescore>

    @Query("SELECT COUNT(*) FROM track_profiles WHERE certain = 0 AND origin = 'ai' AND pass < 2")
    fun unsureCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM track_profiles")
    fun sortedCount(): Flow<Int>

    @Query(
        """SELECT g.name FROM tags g JOIN track_tags tt ON tt.tagId = g.id WHERE g.kind = 'genre'
        GROUP BY g.id ORDER BY COUNT(*) DESC LIMIT :limit""",
    )
    suspend fun commonGenres(limit: Int): List<String>

    @Query(
        """SELECT t.videoId, t.title, ar.name AS artist,
        (SELECT GROUP_CONCAT(g.name, ', ') FROM track_tags tt JOIN tags g ON g.id = tt.tagId WHERE tt.trackId = t.id) AS tags,
        p.energy, p.tempo, p.complexity, p.variation, p.density, p.certain
        FROM track_profiles p JOIN tracks t ON t.id = p.trackId JOIN artists ar ON ar.id = t.artistId
        ORDER BY p.rowid DESC LIMIT :limit""",
    )
    fun examples(limit: Int): Flow<List<SortedSong>>

    /** Saves a batch from the model. Anything already there, above all the user's own, stays. */
    @Transaction
    suspend fun save(sorts: Map<Long, SongSort>, model: String) {
        for ((trackId, sort) in sorts) {
            insert(
                TrackProfile(
                    trackId = trackId,
                    energy = sort.energy,
                    tempo = sort.tempo,
                    complexity = sort.complexity,
                    variation = sort.variation,
                    density = sort.density,
                    description = sort.description,
                    certain = sort.certain,
                    origin = Origin.AI,
                    pass = 1,
                    model = model,
                ),
            )
            saveTags(trackId, sort)
        }
    }

    /**
     * Saves a second scoring over the model's own first one. Songs the user edited, and songs
     * already scored a second time, stay as they are.
     */
    @Transaction
    suspend fun rescore(sorts: Map<Long, SongSort>, model: String) {
        for ((trackId, sort) in sorts) {
            val changed = replaceAiScores(
                trackId, sort.energy, sort.tempo, sort.complexity, sort.variation, sort.density, sort.description, sort.certain, model,
            )
            if (changed == 0) continue
            clearAiTags(trackId)
            saveTags(trackId, sort)
        }
    }

    private suspend fun saveTags(trackId: Long, sort: SongSort) {
        val tags = sort.genres.map { TagKind.GENRE to it } + sort.moods.map { TagKind.MOOD to it }
        for ((kind, name) in tags) {
            if (isBlocked(kind, name) > 0) continue // The user deleted it.
            insert(Tag(kind = kind, name = name))
            insert(TrackTag(trackId, tagId(kind, name), Origin.AI))
        }
    }

    @Query(
        """UPDATE track_profiles SET energy = :energy, tempo = :tempo, complexity = :complexity, variation = :variation,
        density = :density, description = :description, certain = :certain, pass = 2, model = :model
        WHERE trackId = :trackId AND origin = 'ai' AND pass < 2""",
    )
    suspend fun replaceAiScores(
        trackId: Long,
        energy: Int,
        tempo: Int,
        complexity: Int,
        variation: Int,
        density: Int,
        description: String,
        certain: Boolean,
        model: String,
    ): Int

    @Query("DELETE FROM track_tags WHERE trackId = :trackId AND origin = 'ai'")
    suspend fun clearAiTags(trackId: Long)

    @Query("SELECT COUNT(*) FROM blocked_tags WHERE kind = :kind AND name = :name")
    suspend fun isBlocked(kind: String, name: String): Int

    @Query("SELECT id FROM tags WHERE kind = :kind AND name = :name")
    suspend fun tagId(kind: String, name: String): Long

    @Query("SELECT * FROM track_profiles WHERE trackId = :trackId")
    suspend fun profile(trackId: Long): TrackProfile?

    @Query("SELECT g.* FROM tags g JOIN track_tags tt ON tt.tagId = g.id WHERE tt.trackId = :trackId ORDER BY g.kind, tt.rowid")
    suspend fun tags(trackId: Long): List<Tag>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(profile: TrackProfile)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: Tag)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(trackTag: TrackTag)
}

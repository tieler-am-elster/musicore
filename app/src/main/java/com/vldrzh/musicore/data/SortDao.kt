package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

data class SongInfo(val id: Long, val title: String, val artist: String, val album: String?, val year: Int?)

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
    suspend fun save(sorts: Map<Long, SongSort>) {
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
                ),
            )
            val tags = sort.genres.map { TagKind.GENRE to it } + sort.moods.map { TagKind.MOOD to it }
            for ((kind, name) in tags) {
                if (isBlocked(kind, name) > 0) continue // The user deleted it.
                insert(Tag(kind = kind, name = name))
                insert(TrackTag(trackId, tagId(kind, name), Origin.AI))
            }
        }
    }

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

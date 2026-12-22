package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicDao {
    @Insert
    suspend fun insert(artist: Artist): Long

    @Insert
    suspend fun insert(album: Album): Long

    @Insert
    suspend fun insert(track: Track): Long

    @Query("DELETE FROM albums WHERE id = :id")
    suspend fun deleteAlbum(id: Long)

    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE")
    fun tracks(): Flow<List<Track>>

    @Query("SELECT COUNT(*) FROM tracks")
    fun trackCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun trackCountOnce(): Int

    @Query("SELECT COUNT(*) FROM playlists")
    fun playlistCount(): Flow<Int>
}

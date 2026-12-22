package com.vldrzh.musicore.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(tableName = "artists", indices = [Index("name"), Index("channelId", unique = true)])
data class Artist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** YouTube Music channel ID; null when YouTube Music gives only a name. */
    val channelId: String? = null,
    /** Text about the artist; see [Origin] for who wrote it. Null until someone does. */
    val description: String? = null,
    val descriptionOrigin: String? = null,
)

@Entity(
    tableName = "albums",
    foreignKeys = [
        ForeignKey(entity = Artist::class, parentColumns = ["id"], childColumns = ["artistId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("artistId"), Index("browseId", unique = true)],
)
data class Album(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val artistId: Long,
    val year: Int? = null,
    /** YouTube Music album ID. */
    val browseId: String? = null,
    val description: String? = null,
    val descriptionOrigin: String? = null,
)

@Entity(
    tableName = "tracks",
    foreignKeys = [
        ForeignKey(entity = Artist::class, parentColumns = ["id"], childColumns = ["artistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Album::class, parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("artistId"), Index("albumId"), Index("videoId", unique = true)],
)
data class Track(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** YouTube Music song ID. Every track has one: the library holds no local files. */
    val videoId: String,
    val title: String,
    val artistId: Long,
    /** Null for a track that belongs to no album. */
    val albumId: Long? = null,
    val trackNumber: Int? = null,
    val durationMs: Long? = null,
    val liked: Boolean = false,
    val description: String? = null,
    val descriptionOrigin: String? = null,
)

@Entity(tableName = "playlists", indices = [Index("metrolistId", unique = true)])
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Metrolist's own playlist ID, which stays the same from one backup to the next. */
    val metrolistId: String,
    /** YouTube Music playlist ID; null for playlists that exist only in Metrolist. */
    val youtubeId: String? = null,
    /** Set once the user has edited the collection by hand. The assistant then leaves it alone. */
    @ColumnInfo(defaultValue = "0") val locked: Boolean = false,
    val description: String? = null,
    val descriptionOrigin: String? = null,
    /** The collection this one sits inside, or null for a top-level collection. */
    val parentId: Long? = null,
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "position"],
    foreignKeys = [
        ForeignKey(entity = Playlist::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Track::class, parentColumns = ["id"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("trackId")],
)
data class PlaylistTrack(
    val playlistId: Long,
    val position: Int,
    val trackId: Long,
)

package com.vldrzh.musicore.data

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(tableName = "artists", indices = [Index("name")])
data class Artist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

@Entity(
    tableName = "albums",
    foreignKeys = [
        ForeignKey(entity = Artist::class, parentColumns = ["id"], childColumns = ["artistId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("artistId")],
)
data class Album(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val artistId: Long,
    val year: Int? = null,
)

@Entity(
    tableName = "tracks",
    foreignKeys = [
        ForeignKey(entity = Artist::class, parentColumns = ["id"], childColumns = ["artistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Album::class, parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("artistId"), Index("albumId")],
)
data class Track(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val artistId: Long,
    /** Null for a track that belongs to no album. */
    val albumId: Long? = null,
    val trackNumber: Int? = null,
    val durationMs: Long? = null,
)

package com.vldrzh.musicore.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.PrimaryKey

/** What web research found about an artist's sound, and how sure it is. */
@Entity(
    tableName = "artist_profiles",
    foreignKeys = [
        ForeignKey(entity = Artist::class, parentColumns = ["id"], childColumns = ["artistId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class ArtistProfile(
    @PrimaryKey val artistId: Long,
    val summary: String,
    /** How the songs usually move: flat, building, spiky, sparse or dense. */
    val dynamics: String,
    /** How well the sources describe the style, one of [Confidence]. */
    val confidence: String,
    /** How well the sources describe how the songs move, one of [Confidence]. */
    @ColumnInfo(defaultValue = "none") val dynamicsConfidence: String = Confidence.NONE,
    /** Web pages the answer rests on, one address per line. */
    val sources: String,
    val model: String,
    val researchedAt: Long,
    /** Which version of the research the profile came from; profiles of an older one are redone. */
    @ColumnInfo(defaultValue = "1") val method: Int = 1,
)

/** The same for one album. */
@Entity(
    tableName = "album_profiles",
    foreignKeys = [
        ForeignKey(entity = Album::class, parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class AlbumProfile(
    @PrimaryKey val albumId: Long,
    val summary: String,
    val dynamics: String,
    val confidence: String,
    val dynamicsConfidence: String,
    val sources: String,
    val model: String,
    val researchedAt: Long,
    val method: Int,
)

object Confidence {
    const val HIGH = "high"
    const val MEDIUM = "medium"
    const val LOW = "low"
    const val NONE = "none"
    val ALL = listOf(HIGH, MEDIUM, LOW, NONE)
}
